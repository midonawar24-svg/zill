package app.zill

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.os.Build
import android.os.SystemClock
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import java.util.Calendar

/** لو رد الذكاء فيه "CMD: ..." بيرجع الأمر عشان نمرره لنظام الأوامر */
fun extractCmd(ans: String): String? {
    val i = ans.indexOf("CMD:", ignoreCase = true)
    if (i < 0) return null
    return ans.substring(i + 4).trim().ifEmpty { null }
}

/** say = اللي هيتقال بالصوت، after = حاجة تتنفذ بعد ما الكلام يخلص (زي فتح تطبيق). */
class Res(val say: String, val after: (() -> Unit)? = null) {
    /** لو true لازم نسأل المستخدم "تمام؟" قبل ما ننفذ after */
    var confirm = false
    /** اللي يتقال بعد التنفيذ */
    var doneSay = "تمام"
    /** لو موجودة: ده سؤال مفتوح، والرد الجاي من المستخدم بيروح للـ lambda دي */
    var followUp: ((String) -> Res?)? = null
    /** لتعديل الرسالة قبل الإرسال: بيبني نفس النتيجة برسالة جديدة */
    var rebuild: ((String) -> Res?)? = null
    var body = ""
}

object Ar {
    private val nums = mapOf(
        "واحد" to 1, "واحده" to 1, "اتنين" to 2, "اثنين" to 2, "اتنيين" to 2,
        "تلاته" to 3, "ثلاثه" to 3, "تلات" to 3, "اربعه" to 4, "اربع" to 4,
        "خمسه" to 5, "خمس" to 5, "سته" to 6, "ست" to 6, "سبعه" to 7, "سبع" to 7,
        "تمانيه" to 8, "ثمانيه" to 8, "تمان" to 8, "تسعه" to 9, "تسع" to 9,
        "عشره" to 10, "عشر" to 10, "حداشر" to 11, "احداشر" to 11,
        "اتناشر" to 12, "اثناشر" to 12, "اطناشر" to 12,
        "عشرين" to 20, "تلاتين" to 30, "ثلاثين" to 30, "اربعين" to 40,
        "خمسين" to 50, "ستين" to 60
    )
    private val fractions = setOf("نص", "نصف", "ربع", "تلت", "ثلث")
    private val known: Set<String> = nums.keys + fractions

    fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s) {
            when {
                ch in '\u064B'..'\u065F' || ch == '\u0640' -> {}
                ch == 'أ' || ch == 'إ' || ch == 'آ' -> sb.append('ا')
                ch == 'ة' -> sb.append('ه')
                ch == 'ى' -> sb.append('ي')
                ch in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
                ch in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
                ch == '،' || ch == '؟' || ch == ',' || ch == '!' || ch == '?' -> sb.append(' ')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun tokens(n: String): List<String> {
        val out = ArrayList<String>()
        for (t in n.split(" ")) {
            if (t.isEmpty()) continue
            if (t.length > 1 && t[0] == 'و' && t !in known) {
                val r = t.substring(1)
                if (r in known || r.all { it.isDigit() }) { out.add("و"); out.add(r); continue }
            }
            out.add(t)
        }
        return out
    }

    /** يرجع (القيمة، عدد التوكنز المستهلكة) */
    fun num(t: List<String>, i: Int): Pair<Int, Int>? {
        if (i < 0 || i >= t.size) return null
        val a = t[i]
        val v: Int = (if (a.isNotEmpty() && a.all { it.isDigit() }) a.toIntOrNull() else nums[a]) ?: return null
        if (v in 1..9 && i + 2 < t.size && t[i + 1] == "و") {
            val w = nums[t[i + 2]]
            if (w != null && w >= 20 && w % 10 == 0) return Pair(v + w, 3)
        }
        return Pair(v, 1)
    }

    private fun fracOf(w: String?): Double? = when (w) {
        "نص", "نصف" -> 0.5
        "ربع" -> 0.25
        "تلت", "ثلث" -> 1.0 / 3.0
        else -> null
    }

    fun clock(n: String): Pair<Int, Int>? {
        Regex("(\\d{1,2})[:٫.](\\d{2})").find(n)?.let {
            return finish(it.groupValues[1].toInt(), it.groupValues[2].toInt(), n)
        }
        val t = tokens(n)
        var hourIdx = -1
        var hv = 0
        var hc = 0
        val k = t.indexOfFirst { it == "الساعه" || it == "ساعه" }
        if (k >= 0) {
            val r = num(t, k + 1)
            if (r != null) { hourIdx = k + 1; hv = r.first; hc = r.second }
        }
        if (hourIdx < 0) {
            for (i in t.indices) {
                val r = num(t, i)
                if (r != null) { hourIdx = i; hv = r.first; hc = r.second; break }
            }
        }
        if (hourIdx < 0 || hv > 24) return null
        var h = hv
        var m = 0
        val j = hourIdx + hc
        if (j < t.size) {
            if (t[j] == "و" && j + 1 < t.size) {
                val f = fracOf(t[j + 1])
                m = if (f != null) (f * 60).toInt() else (num(t, j + 1)?.first ?: 0)
            } else if (t[j] == "الا" && j + 1 < t.size) {
                val f = fracOf(t[j + 1])
                val minus = if (f != null) (f * 60).toInt() else (num(t, j + 1)?.first ?: 0)
                if (minus in 1..59) {
                    h = if (hv <= 1) 12 + hv - 1 else hv - 1
                    if (hv == 0) h = 23
                    m = 60 - minus
                }
            }
        }
        if (m !in 0..59) return null
        return finish(h, m, n)
    }

    private val pmWords = setOf("مساء", "مساءا", "المسا", "مسا", "بالليل", "ليلا", "الليل", "بليل", "العصر", "عصرا", "المغرب", "العشا", "عشاء", "pm")
    private val amWords = setOf("صباحا", "الصبح", "صبحا", "بالصبح", "الفجر", "فجرا", "بدري", "am")
    private val noonWords = setOf("الضهر", "ضهرا", "الظهر", "ظهرا")

    private fun finish(h: Int, m: Int, n: String): Pair<Int, Int>? {
        if (h !in 0..24 || m !in 0..59) return null
        val t = n.split(" ").toSet()
        val pm = t.any { it in pmWords } || n.contains("بعد الضهر") || n.contains("بعد الظهر")
        val am = t.any { it in amWords }
        val noon = t.any { it in noonWords }
        var hh = if (h == 24) 0 else h
        if (h > 12 || h == 0) return Pair(hh, m)
        when {
            pm -> if (hh < 12) hh += 12
            am -> if (hh == 12) hh = 0
            noon -> if (hh in 1..5) hh += 12
            else -> {
                val now = Calendar.getInstance()
                val cur = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
                val a = (hh % 12) * 60 + m
                val b = a + 720
                hh = if (a > cur) hh % 12 else if (b > cur) hh % 12 + 12 else hh % 12
            }
        }
        return Pair(hh, m)
    }

    private fun unit(s: String): Int? = when {
        s.startsWith("ساع") && s != "ساعتين" -> 3600
        s.startsWith("دقيق") || s.startsWith("دقاي") || s.startsWith("دقائ") -> 60
        s.startsWith("ثاني") || s.startsWith("ثوان") || s.startsWith("ثواني") -> 1
        else -> null
    }

    /** مدة بالثواني: "5 دقايق"، "ساعتين"، "ربع ساعة"، "ساعة ونص" */
    fun duration(n: String): Int? {
        val t = tokens(n)
        var total = 0.0
        var i = 0
        fun fracAfter(p: Int, u: Int): Int {
            if (t.getOrNull(p + 1) == "و") {
                val f = fracOf(t.getOrNull(p + 2))
                if (f != null) { total += f * u; return 3 }
            }
            return 1
        }
        while (i < t.size) {
            val w = t[i]
            val nx = t.getOrNull(i + 1)
            if (w == "ساعتين") { total += 7200.0; i++; continue }
            if (w == "دقيقتين") { total += 120.0; i++; continue }
            val f = fracOf(w)
            if (f != null && nx != null && unit(nx) != null) {
                total += f * unit(nx)!!
                i += 2; continue
            }
            val r = num(t, i)
            if (r != null) {
                val ux = t.getOrNull(i + r.second)?.let { unit(it) }
                if (ux != null) {
                    total += r.first * ux
                    i += r.second + fracAfter(i + r.second, ux)
                    continue
                }
            }
            val u = unit(w)
            if (u != null) {
                total += u
                i += fracAfter(i, u)
                continue
            }
            i++
        }
        return if (total > 0) total.toInt() else null
    }

    fun spoken(h: Int, m: Int): String {
        val h12 = if (h % 12 == 0) 12 else h % 12
        val part = when (h) {
            in 0..3 -> "بالليل"
            in 4..11 -> "الصبح"
            in 12..16 -> "الضهر"
            in 17..20 -> "المسا"
            else -> "بالليل"
        }
        val mm = when (m) {
            0 -> ""
            30 -> " ونص"
            15 -> " وربع"
            else -> " و$m دقيقة"
        }
        return "$h12$mm $part"
    }

    fun durationSpoken(sec: Int): String {
        val h = sec / 3600
        val m = (sec % 3600) / 60
        val s = sec % 60
        val parts = ArrayList<String>()
        if (h > 0) parts.add(if (h == 1) "ساعة" else if (h == 2) "ساعتين" else "$h ساعات")
        if (m > 0) parts.add(if (m == 1) "دقيقة" else if (m == 2) "دقيقتين" else "$m دقيقة")
        if (s > 0) parts.add("$s ثانية")
        return parts.joinToString(" و")
    }
}

class Commands(private val a: Context, private val nameProvider: () -> String) {

    private val days = arrayOf("", "الأحد", "الاتنين", "التلات", "الأربع", "الخميس", "الجمعة", "السبت")
    private val months = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    private val appAliases = mapOf(
        "واتساب" to "whatsapp", "واتس" to "whatsapp", "يوتيوب" to "youtube", "كروم" to "chrome",
        "جوجل" to "google", "خرايط" to "maps", "الخرايط" to "maps", "ماب" to "maps", "خريطه" to "maps",
        "فيسبوك" to "facebook", "فيس بوك" to "facebook", "انستجرام" to "instagram", "انستا" to "instagram",
        "تيك توك" to "tiktok", "تليجرام" to "telegram", "تيليجرام" to "telegram", "سناب" to "snapchat",
        "جيميل" to "gmail", "حاسبه" to "calc", "الحاسبه" to "calc", "نتفلكس" to "netflix",
        "سبوتيفاي" to "spotify", "انغامي" to "anghami", "صور" to "photos", "معرض" to "gallery",
        "رسايل" to "messag", "الرسايل" to "messag", "تليفون" to "phone", "ساعه" to "clock",
        "ملفات" to "files", "الملفات" to "files", "ميسنجر" to "messenger", "تويتر" to "twitter",
        "وتس" to "whatsapp", "وتساب" to "whatsapp", "واتس اب" to "whatsapp", "وتس اب" to "whatsapp",
        "ماسنجر" to "messenger", "فيس" to "facebook", "سناب شات" to "snapchat", "بلاي ستور" to "play store",
        "جوجل بلاي" to "play store", "ايميل" to "mail", "تلجرام" to "telegram"
    )

    var chatOff = false

    private val knownPkgs = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "youtube" to listOf("com.google.android.youtube"),
        "chrome" to listOf("com.android.chrome"),
        "facebook" to listOf("com.facebook.katana"),
        "messenger" to listOf("com.facebook.orca"),
        "instagram" to listOf("com.instagram.android"),
        "telegram" to listOf("org.telegram.messenger"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "snapchat" to listOf("com.snapchat.android"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "spotify" to listOf("com.spotify.music"),
        "play store" to listOf("com.android.vending"),
        "twitter" to listOf("com.twitter.android")
    )

    private val extras by lazy { ExtraCommands(a, this) }
    fun callByName(n: String): Res = call(n)
    fun sendFlow(name: String, chan: String, msg: String): Res? = finishSend(name, chan, msg)

    fun run(alts: List<String>): Res = runOrNull(alts)
        ?: Res("ما فهمتش الأمر ده يا ${nameProvider()}. جرب تقول مثلا: اظبط المنبه الساعة سبعة ونص، أو افتح واتساب، أو اتصل بماما.")

    fun runOrNull(alts: List<String>): Res? {
        for (raw in alts) {
            val r = try { tryCommand(raw) } catch (e: Exception) {
                Res("حصلت مشكلة وأنا بنفذ الأمر: ${e.javaClass.simpleName}")
            }
            if (r != null) return r
        }
        return null
    }

    private fun has(n: String, vararg w: String) = w.any { n.contains(it) }

    private fun tryCommand(raw: String): Res? {
        val n = Ar.norm(raw)
        if (n.isEmpty()) return null
        val name = nameProvider()

        extras.tryRun(raw, n)?.let { return it }
        trySend(raw)?.let { return it }

        // ---------- المنبه ----------
        if (has(n, "منبه", "صحيني", "ايقظني", "فوقني")) {
            if (has(n, "الغي", "امسح", "احذف", "شيل", "طفي", "وقف", "المنبهات")) {
                return Res("فتحتلك المنبهات، شيل اللي عايزه منها") {
                    a.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            val hasTime = Ar.clock(n) != null || (n.contains("بعد") && Ar.duration(n) != null)
            if (!hasTime && has(n, "افتح", "شغل", "وريني", "روح", "اعرض", "المنبهات")) {
                return Res("بفتحلك المنبه") {
                    a.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            var h: Int
            var m: Int
            val dur = if (n.contains("بعد")) Ar.duration(n) else null
            if (dur != null) {
                val c = Calendar.getInstance().apply { add(Calendar.SECOND, dur) }
                h = c.get(Calendar.HOUR_OF_DAY); m = c.get(Calendar.MINUTE)
            } else {
                val c = Ar.clock(n) ?: return Res("تحب أظبطه على الساعة كام؟ قول مثلا: اظبط المنبه الساعة سبعة ونص الصبح")
                h = c.first; m = c.second
            }
            val i = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, m)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "ظل")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            a.startActivity(i)
            return Res("تمام يا $name، ظبطت المنبه الساعة ${Ar.spoken(h, m)}")
        }

        // ---------- التايمر / التذكير ----------
        if (has(n, "تايمر", "مؤقت", "عداد", "ذكرني", "نبهني")) {
            val s = Ar.duration(n) ?: return Res("لمدة قد إيه؟ قول مثلا: تايمر عشر دقايق")
            val i = Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, s)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "ظل")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            a.startActivity(i)
            return Res("تمام، هنبهك بعد ${Ar.durationSpoken(s)}")
        }

        // ---------- الوقت والتاريخ ----------
        if (has(n, "الساعه كام", "كام الساعه", "الوقت") ) {
            val c = Calendar.getInstance()
            return Res("الساعة دلوقتي ${Ar.spoken(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))}")
        }
        if (has(n, "التاريخ", "النهارده ايه", "النهارده كام", "اليوم ايه", "النهارده يوم")) {
            val c = Calendar.getInstance()
            return Res("النهارده ${days[c.get(Calendar.DAY_OF_WEEK)]} ${c.get(Calendar.DAY_OF_MONTH)} ${months[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}")
        }

        // ---------- البطارية ----------
        if (has(n, "بطاريه", "الشحن", "شحن التليفون")) {
            val bm = a.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val st = a.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            return Res("البطارية $pct في المية" + if (charging) " وبتشحن" else "")
        }

        // ---------- الكشاف ----------
        if (has(n, "كشاف", "فلاش") || (has(n, "نور") && has(n, "شغل", "افتح", "ولع", "طفي", "اقفل"))) {
            val off = has(n, "طفي", "اطفي", "اقفل", "وقف", "اقفلي")
            val cm = a.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Res("مفيش فلاش في التليفون ده")
            cm.setTorchMode(id, !off)
            return Res(if (off) "طفيت الكشاف" else "ولعت الكشاف")
        }

        // ---------- الصوت ----------
        if (has(n, "الصوت", "الفوليوم", "صوت التليفون")) {
            val am = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val step = maxOf(1, max / 5)
            when {
                has(n, "اكتم", "صامت") -> { am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI); return Res("كتمت الصوت") }
                has(n, "ارفع", "زود", "علي", "عالي", "اعلي") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, minOf(max, cur + step), AudioManager.FLAG_SHOW_UI)
                    return Res("رفعت الصوت")
                }
                has(n, "وطي", "اخفض", "قلل", "وطه") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, maxOf(0, cur - step), AudioManager.FLAG_SHOW_UI)
                    return Res("وطيت الصوت")
                }
            }
        }

        // ---------- اتصال ----------
        val callVerbs = setOf("اتصل", "كلم", "كلملي", "رن", "اتصلي")
        val toks = n.split(" ")
        val ci = toks.indexOfFirst { it in callVerbs }
        if (ci >= 0 && ci + 1 < toks.size) {
            var rest = toks.drop(ci + 1).filter { it !in setOf("علي", "ب", "لي", "رقم", "يا") }.joinToString(" ")
            if (rest.isNotBlank()) return call(rest)
        }

        // ---------- ملاحة ----------
        val navIdx = listOf("وديني", "وصلني", "اتجاهات", "طريق")
        for (v in navIdx) {
            if (n.contains(v)) {
                val place = n.substringAfter(v).trim().removePrefix("ل").removePrefix("الي").removePrefix("علي").trim()
                if (place.isNotBlank()) return Res("تمام، بفتحلك الطريق لـ $place") {
                    a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }

        // ---------- بحث ----------
        for (v in listOf("دور علي", "دورلي علي", "ابحث عن", "سيرش عن", "اسأل جوجل")) {
            if (n.contains(v)) {
                val q = n.substringAfter(v).trim()
                if (q.isNotBlank()) return Res("بدور على $q") {
                    a.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }

        // ---------- إعدادات ----------
        if (has(n, "واي فاي", "وايفاي")) return Res("بفتحلك إعدادات الواي فاي") { a.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (has(n, "بلوتوث")) return Res("بفتحلك إعدادات البلوتوث") { a.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (has(n, "كاميرا") && has(n, "افتح", "شغل")) return Res("بفتح الكاميرا") { a.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (has(n, "اعدادات") && has(n, "افتح", "شغل", "وريني")) return Res("بفتح الإعدادات") { a.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

        // ---------- فتح تطبيق ----------
        for (v in listOf("افتح", "شغل", "روح علي", "وريني")) {
            val tk = n.split(" ")
            val vi = tk.indexOf(v)
            if (vi >= 0 && vi + 1 < tk.size) {
                val arg = tk.drop(vi + 1).filter { it !in setOf("تطبيق", "برنامج", "لي", "يا") }.joinToString(" ")
                if (arg.isNotBlank()) return openApp(arg)
            }
        }

        // ---------- كلام عادي ----------
        if (chatOff) return null
        if (has(n, "رد علي", "سامعني", "انت سامعني")) return Res("أيوه سامعك يا $name، قول عايز إيه")
        if (has(n, "اسمك", "انت مين")) return Res("أنا ظل، مساعدك الصوتي")
        if (has(n, "اسمي ايه")) return Res("اسمك $name")
        if (has(n, "ازيك", "عامل ايه", "اخبارك", "عامله ايه")) return Res("الحمد لله تمام يا $name، وانت عامل ايه؟")
        if (has(n, "صباح الخير")) return Res("صباح النور يا $name")
        if (has(n, "مساء الخير")) return Res("مساء النور يا $name")
        if (has(n, "سلام عليكم")) return Res("وعليكم السلام يا $name")
        if (has(n, "شكرا", "تسلم")) return Res("العفو يا $name")
        if (has(n, "تقدر تعمل ايه", "تعمل ايه", "مساعده", "ساعدني")) {
            return Res("أقدر أظبط المنبه والتايمر، أتصل بحد، أفتح تطبيق، أدور على جوجل، أقولك الساعة والبطارية، وأشغل الكشاف.")
        }
        return null
    }

    // ===== إرسال رسالة بالصوت: "ابعت لاختي على واتساب وقول لها انا جاي" =====
    private val sendVerbs = setOf("ابعت", "ابعتي", "ارسل", "ارسلي", "ابعث", "ابعثي")
    private val sendSeps = setOf(
        "وقول", "وقوله", "وقولها", "قول", "قوله", "قولها", "تقول", "تقوله", "تقولها", "وتقول", "وتقوله", "وتقولها",
        "بتقول", "اقول", "اقوله", "اقولها", "يقول", "فيها", "وقولهم", "قولهم", "تقولهم", "وقولي"
    )
    private val sendNoise = setOf(
        "رساله", "رسايل", "نصيه", "علي", "عن", "طريق", "ب", "بال", "لي", "اب", "ال", "عبر", "من", "خلال",
        "برنامج", "تطبيق", "و", "sms", "اس", "ام"
    )

    private val sendPron = setOf("لها", "ليها", "له", "ليه", "لهم", "ليهم", "لي")
    private val chanTail = setOf("اب", "اس", "ام")

    private fun chanOf(t: String): String {
        val x = t.removePrefix("ال")
        return when {
            x.startsWith("واتس") || x.startsWith("وتس") -> "wa"
            x.startsWith("ماسنجر") || x.startsWith("ميسنجر") || x.startsWith("مسنجر") -> "ms"
            x == "sms" || x == "نصيه" || x == "نصي" -> "sms"
            else -> ""
        }
    }

    private fun aliasKey(s: String) = Ar.norm(s).removePrefix("ل").removePrefix("ال")

    private fun aliasOf(nn: String): String? {
        val raw = a.getSharedPreferences("zill", Context.MODE_PRIVATE).getString("contact_alias", "") ?: ""
        val k = aliasKey(nn)
        for (e in raw.split("\u0002")) {
            val kv = e.split("\u0001")
            if (kv.size == 2 && kv[0] == k) return kv[1]
        }
        return null
    }

    private fun saveAlias(name: String, contact: String) {
        val p = a.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val k = aliasKey(name)
        val keep = (p.getString("contact_alias", "") ?: "").split("\u0002").filter { it.isNotBlank() && !it.startsWith(k + "\u0001") }
        p.edit().putString("contact_alias", (keep + (k + "\u0001" + contact)).joinToString("\u0002")).apply()
    }

    private fun resolveContact(nn: String): Pair<String, String>? {
        aliasOf(nn)?.let { al -> findContact(al)?.let { return it } }
        return listOf(nn, nn.removePrefix("ل"), nn.removePrefix("الي")).distinct().filter { it.isNotBlank() }
            .firstNotNullOfOrNull { findContact(it) }
    }

    private fun trySend(raw: String): Res? {
        val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val nt = rt.map { Ar.norm(it) }
        val vi = nt.indexOfFirst { it in sendVerbs }
        if (vi < 0) return null
        var s = vi + 1
        while (s < nt.size && nt[s] in setOf("رساله", "رسايل", "نصيه")) s++
        var chan = if (nt.subList(vi + 1, s).contains("نصيه")) "sms" else ""
        val si = (s until nt.size).firstOrNull { nt[it] in sendSeps }
        val ci = (s until nt.size).firstOrNull { chanOf(nt[it]).isNotEmpty() }
        val nameEnd: Int
        var msgStart: Int
        if (ci != null && (si == null || ci < si)) {
            chan = chanOf(nt[ci])
            var e = ci
            while (e > s && nt[e - 1] in sendNoise) e--
            nameEnd = e
            msgStart = ci + 1
            while (msgStart < nt.size && nt[msgStart] in chanTail) msgStart++
        } else if (si != null) {
            nameEnd = si
            msgStart = si + 1
        } else {
            var found = -1
            if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                for (k in 1..minOf(3, nt.size - s)) {
                    if (resolveContact(Ar.norm(rt.subList(s, s + k).joinToString(" "))) != null) { found = s + k; break }
                }
            }
            nameEnd = if (found > 0) found else minOf(s + 1, nt.size)
            msgStart = nameEnd
        }
        val name = (s until nameEnd).filter { nt[it] !in sendNoise && chanOf(nt[it]).isEmpty() }
            .joinToString(" ") { rt[it] }
        val mt = rt.drop(msgStart)
        val mn = nt.drop(msgStart)
        var j = 0
        while (j < mn.size && (mn[j] in sendSeps || mn[j] in sendPron)) j++
        var e = mn.size
        if (e > j && chanOf(mn[e - 1]).isNotEmpty()) {
            chan = chanOf(mn[e - 1]); e--
            while (e > j && (mn[e - 1] in sendNoise || mn[e - 1] in chanTail)) e--
        }
        val msg = if (j < e) mt.subList(j, e).joinToString(" ").trim() else ""
        return finishSend(name, chan, msg)
    }

    private fun finishSend(name0: String, chan: String, msg: String): Res? {
        val name = name0.trim()
        if (name.isBlank()) {
            val r = Res("تبعت لمين؟")
            r.followUp = { n -> finishSend(n, chan, msg) }
            return r
        }
        if (chan == "ms") return Res("ماسنجر مش بيقبل إرسال لشخص بالاسم من برا التطبيق. قول: ابعت لـ $name على واتساب أو رسالة نصية")
        if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            return Res("محتاج صلاحية جهات الاتصال عشان أعرف رقم $name. فعّلها من إعدادات التطبيق.")
        val c = resolveContact(Ar.norm(name)) ?: run {
            val r = Res("ما لقيتش \"$name\" في جهات الاتصال. اسمها ايه عندك في جهات الاتصال؟ هحفظها وما اسألكش تاني")
            r.followUp = { b ->
                val c2 = resolveContact(Ar.norm(b))
                if (c2 == null) Res("برضه ما لقيتش \"${b.trim()}\" في جهات الاتصال")
                else {
                    saveAlias(name, c2.first)
                    if (msg.isBlank()) {
                        val r2 = Res("حفظت إن $name هي ${c2.first}. أقولها إيه؟")
                        r2.followUp = { m2 -> confirmSend(c2, chan, m2.trim()) }
                        r2
                    } else confirmSend(c2, chan, msg)
                }
            }
            return r
        }
        if (msg.isBlank()) {
            val r = Res("أقول لـ ${c.first} إيه؟")
            r.followUp = { b -> confirmSend(c, chan, b.trim()) }
            return r
        }
        return confirmSend(c, chan, msg)
    }

    private fun confirmSend(c: Pair<String, String>, chan: String, msg: String): Res? {
        if (msg.isBlank()) return Res("ما سمعتش الرسالة. قول: ابعت لـ ${c.first} وقول لها ...")
        val waOk = a.packageManager.getLaunchIntentForPackage("com.whatsapp") != null ||
            a.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b") != null
        val ch = if (chan.isNotEmpty() && chan != "ms") chan else if (waOk) "wa" else "sms"
        val chName = if (ch == "wa") "واتساب" else "رسالة نصية"
        val r: Res
        if (ch == "sms") {
            if (a.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED)
                return Res("محتاج صلاحية الرسايل النصية. فعّلها من إعدادات التطبيق.")
            r = Res("هبعت لـ ${c.first} رسالة نصية بتقول: $msg. أبعت؟") { sendSms(c.second, msg) }
        } else {
            if (!waOk) return Res("واتساب مش متسطّب على التليفون")
            r = Res("هبعت لـ ${c.first} على واتساب: $msg. أبعت؟") { sendWhatsapp(c.second, msg) }
        }
        r.confirm = true
        r.body = msg
        r.rebuild = { nb -> confirmSend(c, chan, nb) }
        r.doneSay = if (ch == "wa" && !autoSendOn()) "تمام، فتحت المحادثة والرسالة جاهزة، اضغط إرسال" else "تمام، بعتّها لـ ${c.first} على $chName"
        return r
    }

    private fun sendSms(number: String, msg: String) {
        @Suppress("DEPRECATION")
        val sm: SmsManager = if (Build.VERSION.SDK_INT >= 31) a.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        sm.sendMultipartTextMessage(number, null, sm.divideMessage(msg), null, null)
    }

    private fun sendWhatsapp(number: String, msg: String) {
        val pm = a.packageManager
        val pkg = if (pm.getLaunchIntentForPackage("com.whatsapp") != null) "com.whatsapp" else "com.whatsapp.w4b"
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=${waNumber(number)}&text=${Uri.encode(msg)}"))
            .setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (autoSendOn()) Bus.sendUntil = SystemClock.elapsedRealtime() + 25_000L
        a.startActivity(i)
    }

    private fun waNumber(no: String): String {
        val d = no.filter { it.isDigit() || it == '+' }
        if (d.startsWith("+")) return d.drop(1)
        if (d.startsWith("00")) return d.drop(2)
        if (d.startsWith("0")) return countryCode() + d.drop(1)
        return d
    }

    private fun countryCode(): String {
        val tm = a.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val iso = ((tm?.simCountryIso ?: "").ifEmpty { tm?.networkCountryIso ?: "" }).lowercase()
        return mapOf(
            "eg" to "20", "sa" to "966", "ae" to "971", "kw" to "965", "qa" to "974", "bh" to "973",
            "om" to "968", "jo" to "962", "lb" to "961", "ly" to "218", "dz" to "213", "ma" to "212",
            "tn" to "216", "sd" to "249", "iq" to "964", "ps" to "970", "sy" to "963", "ye" to "967"
        )[iso] ?: "20"
    }

    private fun autoSendOn(): Boolean {
        val s = Settings.Secure.getString(a.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(a.packageName + "/")
    }

    // ===== اتصال =====
    private fun call(target: String): Res {
        val digits = target.replace(" ", "")
        val number: String
        val label: String
        if (digits.all { it.isDigit() || it == '+' } && digits.length >= 3) {
            number = digits; label = digits
        } else {
            if (a.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
                return Res("محتاج صلاحية جهات الاتصال عشان أدور على الاسم. فعّلها من إعدادات التطبيق.")
            val c = findContact(target) ?: return Res("ما لقيتش \"$target\" في جهات الاتصال")
            number = c.second; label = c.first
        }
        return Res("بتصل بـ $label") {
            val granted = a.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val i = Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
            a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun findContact(q0: String): Pair<String, String>? {
        val cands = mutableListOf(q0)
        if (q0.startsWith("ب") && q0.length > 2) cands.add(q0.substring(1))
        if (q0.startsWith("ال")) cands.add(q0.substring(2))
        val all = ArrayList<Pair<String, String>>()
        a.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { cur ->
            while (cur.moveToNext()) {
                val nm = cur.getString(0) ?: continue
                val no = cur.getString(1) ?: continue
                all.add(Pair(nm, no))
            }
        }
        for (q in cands) {
            all.firstOrNull { Ar.norm(it.first) == q }?.let { return it }
        }
        for (q in cands) {
            all.firstOrNull { Ar.norm(it.first).contains(q) }?.let { return it }
        }
        for (q in cands) {
            val qt = q.split(" ").filter { it.length > 1 }
            if (qt.isEmpty()) continue
            all.firstOrNull { c -> val nn = Ar.norm(c.first); qt.all { nn.contains(it) } }?.let { return it }
        }
        for (q in cands) {
            val sk = Phon.skel(q)
            var bc: Int? = null
            var bp: Pair<String, String>? = null
            for (c in all) {
                val x = Phon.cost(sk, c.first) ?: continue
                if (x > 1) continue   // تطابق قريب بس، مش "جزء من اسم تاني"
                if (bc == null || x < bc) { bc = x; bp = c }
            }
            if (bp != null) return bp
        }
        return null
    }

    // ===== فتح تطبيق =====
    private fun openApp(arg0: String): Res {
        val arg = arg0.removePrefix("ال")
        val pm = a.packageManager
        val list = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        val key = appAliases.entries.firstOrNull { arg.contains(it.key.removePrefix("ال")) }?.value
        if (key != null) {
            for (p in knownPkgs[key] ?: emptyList()) {
                val li = pm.getLaunchIntentForPackage(p) ?: continue
                return Res("بفتح $arg0") { a.startActivity(li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        var best: String? = null
        var bestLabel = ""
        for (ri in list) {
            val label = ri.loadLabel(pm).toString()
            val l = label.lowercase()
            val ok = (key != null && l.contains(key)) || Ar.norm(label).contains(arg) || l.contains(arg)
            if (ok && (best == null || label.length < bestLabel.length)) {
                best = ri.activityInfo.packageName; bestLabel = label
            }
        }
        if (best == null) {
            val sk = Phon.skel(arg)
            var bc: Int? = null
            for (ri in list) {
                val label = ri.loadLabel(pm).toString()
                val x = Phon.cost(sk, label) ?: continue
                if (bc == null || x < bc) { bc = x; best = ri.activityInfo.packageName; bestLabel = label }
            }
        }
        val pkg: String = best ?: run {
            val sk = Phon.skel(arg)
            val near = list.map { it.loadLabel(pm).toString() }.distinct()
                .sortedBy { Phon.lev(sk, Phon.skel(it)) }.take(3)
            return Res("ما لقيتش تطبيق اسمه $arg0. شايف ${list.size} تطبيق، وأقرب حاجة: ${near.joinToString(" أو ")}")
        }
        val launch = pm.getLaunchIntentForPackage(pkg) ?: return Res("ما قدرتش أفتح $bestLabel")
        return Res("بفتح $bestLabel") { a.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
