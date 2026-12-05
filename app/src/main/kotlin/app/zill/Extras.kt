package app.zill

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.Uri
import android.provider.CalendarContract
import android.view.KeyEvent
import java.util.Calendar
import kotlin.random.Random

/** أدوات مشتركة: القوايم (المهمين/المكتومين) وتنضيف كلام الرد */
object Extras {
    private val lead = setOf(
        "اه", "ايوه", "ايوا", "طبعا", "ماشي", "اوكي", "تمام", "يلا", "رد", "ردي", "عليه", "عليها", "عليهم",
        "وقول", "قول", "قوله", "قولها", "وقوله", "وقولها", "بقوله", "بقولها", "له", "لها", "ليه", "ليها", "لهم", "ليهم",
        "غير", "غيري", "عدل", "عدلي", "بدل", "بدلي", "الرساله", "رساله", "ضيف", "زود", "كمل"
    )

    /** بيشيل كلمات البداية (اه/رد/وقول/غير...) ويرجع نص الرسالة نفسه */
    fun stripLead(s: String): String {
        val raw = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        var i = 0
        while (i < raw.size && Ar.norm(raw[i]) in lead) i++
        return raw.drop(i).joinToString(" ").trim()
    }

    private fun sp(c: Context): SharedPreferences = c.getSharedPreferences("zill", Context.MODE_PRIVATE)

    private fun names(p: SharedPreferences, k: String): MutableSet<String> =
        HashSet(p.getStringSet(k, emptySet()) ?: emptySet<String>())

    fun listed(c: Context, k: String, sender: String): Boolean {
        val sn = Ar.norm(sender)
        val sk = Phon.skel(sender)
        return names(sp(c), k).any { e ->
            e.isNotBlank() && ((sn.length >= 2 && (sn.contains(e) || e.contains(sn))) ||
                (Phon.skel(e).length >= 2 && Phon.skel(e) == sk))
        }
    }

    fun add(c: Context, k: String, name: String) {
        val s = names(sp(c), k)
        s.add(Ar.norm(name))
        sp(c).edit().putStringSet(k, s).apply()
    }

    fun remove(c: Context, k: String, name: String): Boolean {
        val nn = Ar.norm(name)
        val s = names(sp(c), k)
        val before = s.size
        s.removeAll { it == nn || (nn.length >= 2 && (it.contains(nn) || nn.contains(it))) }
        sp(c).edit().putStringSet(k, s).apply()
        return s.size < before
    }

    fun isVip(c: Context, sender: String) = listed(c, "vip", sender)
    fun isMuted(c: Context, sender: String) = listed(c, "muted", sender)
}

private class Calc(val s: String) {
    var i = 0
    fun run(): Double {
        val v = expr()
        ws()
        if (i < s.length) throw IllegalArgumentException("x")
        return v
    }
    private fun ws() { while (i < s.length && s[i] == ' ') i++ }
    private fun expr(): Double {
        var v = term()
        while (true) {
            ws()
            if (i < s.length && (s[i] == '+' || s[i] == '-')) {
                val o = s[i++]
                val r = term()
                v = if (o == '+') v + r else v - r
            } else return v
        }
    }
    private fun term(): Double {
        var v = fac()
        while (true) {
            ws()
            if (i < s.length && (s[i] == '*' || s[i] == '/')) {
                val o = s[i++]
                val r = fac()
                v = if (o == '*') v * r else v / r
            } else return v
        }
    }
    private fun fac(): Double {
        ws()
        if (i < s.length && s[i] == '-') { i++; return -fac() }
        if (i < s.length && s[i] == '(') {
            i++
            val v = expr()
            ws()
            if (i < s.length && s[i] == ')') i++
            return v
        }
        val st = i
        while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
        if (st == i) throw IllegalArgumentException("x")
        return s.substring(st, i).toDouble()
    }
}

/** قدرات إضافية: رسايل (رد/آخر رسالة/مهم/كتم/عدم إزعاج)، حاسبة، ملاحظات وقوايم، ميديا، قرعة، طقس، إيميل، تقويم */
class ExtraCommands(private val a: Context, private val cmds: Commands) {
    private fun sp() = a.getSharedPreferences("zill", Context.MODE_PRIVATE)
    private fun has(n: String, vararg w: String) = w.any { n.contains(it) }
    private fun go(i: Intent) { a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun tryRun(raw: String, n: String): Res? =
        tryMessaging(raw, n) ?: tryCalc(n) ?: tryLists(raw, n) ?: tryMedia(n) ?: tryMisc(raw, n)

    // ================= الرسايل =================
    private fun isImp(t: String) = t.removePrefix("ال").startsWith("مهم")

    private fun tryMessaging(raw: String, n: String): Res? {
        val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val w = rt.map { Ar.norm(it) }
        if (w.isEmpty()) return null
        val last = Bus.lastMsg

        if (last != null && w.size >= 2 && (w[0] == "رد" || w[0] == "ردي") && w[1] in setOf("عليه", "عليها", "عليهم")) {
            val body = Extras.stripLead(rt.drop(2).joinToString(" "))
            return Bus.service?.replyRes(body) ?: Res("الخدمة مش شغالة")
        }
        if (last != null && w.contains("اتصل") && w.any { it in setOf("بيه", "بيها", "بيهم") })
            return cmds.callByName(Ar.norm(last.sender))

        if (has(n, "اخر رساله", "اخر رسايل", "اخر رسائل", "مين بعتلي", "مين بعت", "اخر حد بعت")) {
            val rec = Bus.recent
            if (rec.isEmpty()) return Res("مفيش رسايل وصلتني لسه")
            if (!has(n, "رسايل", "رسائل")) {
                val m = rec[0]
                return Bus.service?.offerRes(m, "${m.sender} بعتلك على ${m.app}: ${m.text}") ?: Res("${m.sender}: ${m.text}")
            }
            val k = minOf(3, rec.size)
            return Res("آخر $k رسايل. " + rec.take(k).joinToString(". ") { "${it.sender} بيقول: ${it.text}" })
        }

        val addVs = setOf("اعتبر", "خلي", "خلى", "حط", "ضيف", "سجل", "اجعل")
        val delVs = setOf("شيل", "الغي", "امسح")
        val mi = w.indexOfFirst { isImp(it) }
        if (mi >= 0) {
            val av = w.indexOfFirst { it in addVs }
            if (av >= 0 && av < mi) {
                val name = (av + 1 until mi).filter { w[it] !in setOf("رسايل", "رسائل", "ال", "بتاعت", "بتاعة") }
                    .joinToString(" ") { rt[it] }.trim()
                if (name.isBlank()) return Res("مين اللي تعتبره مهم؟")
                Extras.add(a, "vip", name)
                return Res("تمام، $name بقى مهم، وهقولك على رسايله علطول")
            }
            val dv = w.indexOfFirst { it in delVs }
            if (dv >= 0 && dv < mi) {
                val name = (dv + 1 until mi).filter { w[it] !in setOf("من", "اهميه", "رسايل", "رسائل", "ال") }
                    .joinToString(" ") { rt[it] }.trim()
                if (name.isNotBlank()) {
                    val ok = Extras.remove(a, "vip", name)
                    return Res(if (ok) "تمام، شيلت $name من المهمين" else "$name مش في المهمين")
                }
            }
        }

        if (has(n, "رجع الاشعارات", "رجع الرسايل", "ارجع الاشعارات", "ارجع الرسايل", "الغي عدم الازعاج")) {
            sp().edit().putLong("dnd_until", 0L).apply()
            return Res("تمام، رجعت الإشعارات")
        }
        if (has(n, "متزعجنيش", "ما تزعجنيش", "متقولليش", "ما تقولليش", "بلاش اشعارات", "وقف الاشعارات", "وقف الرسايل")) {
            val sec = Ar.duration(n) ?: 3600
            sp().edit().putLong("dnd_until", System.currentTimeMillis() + sec * 1000L).apply()
            return Res("تمام، مش هزعجك لمدة " + Ar.durationSpoken(sec))
        }

        val rs = w.indexOfFirst { it == "رسايل" || it == "رسائل" }
        if (rs >= 0) {
            val name = w.indices.filter { it > rs && w[it] !in setOf("بتاعت", "بتاعة", "بتوع", "بتاع", "من", "ال") }
                .joinToString(" ") { rt[it] }.trim()
            if (name.isNotBlank()) {
                if (w.any { it in setOf("اكتم", "اسكت", "كتم", "متقولش", "متقراش", "وقف") }) {
                    Extras.add(a, "muted", name)
                    return Res("تمام، مش هقولك على رسايل $name")
                }
                if (w.any { it in setOf("رجع", "ارجع", "فك", "رجعلي") }) {
                    Extras.remove(a, "muted", name)
                    return Res("تمام، رجعت رسايل $name")
                }
            }
        }
        return null
    }

    // ================= الحاسبة =================
    private fun fmt(v: Double): String {
        if (v == Math.floor(v) && Math.abs(v) < 1e12) return v.toLong().toString()
        return String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
    }

    private fun tryCalc(n: String): Res? {
        val trig = n.startsWith("احسب") || n.startsWith("كام") || n.startsWith("حاصل") || n.contains("يساوي") ||
            n.startsWith("قد ايه") || n.startsWith("ناتج") || n.startsWith("ايه ناتج")
        if (!trig) return null
        val pct = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:%|في الميه|بالميه|في المايه|بالمايه)\\s*(?:من)?\\s*(\\d+(?:\\.\\d+)?)").find(n)
        if (pct != null)
            return Res("الناتج " + fmt(pct.groupValues[1].toDouble() * pct.groupValues[2].toDouble() / 100.0))
        val t = Ar.tokens(n)
        val sb = StringBuilder()
        var nums = 0
        var ops = 0
        var i = 0
        while (i < t.size) {
            val nm = Ar.num(t, i)
            if (nm != null) { sb.append(nm.first).append(' '); nums++; i += nm.second; continue }
            val w = t[i]
            val op: String? = when (w) {
                "زائد", "زايد", "+", "جمع", "plus" -> "+"
                "ناقص", "-", "طرح", "minus" -> "-"
                "ضرب", "في", "x", "×", "*", "مضروب" -> "*"
                "علي", "قسمه", "قسم", "مقسوم", "÷", "/" -> "/"
                else -> null
            }
            if (op != null) {
                sb.append(op).append(' '); ops++
                if (w in setOf("قسمه", "قسم", "مقسوم", "مضروب") && i + 1 < t.size && t[i + 1] in setOf("علي", "في")) i++
            } else if (w.matches(Regex("\\d+\\.\\d+"))) {
                sb.append(w).append(' '); nums++
            }
            i++
        }
        if (nums < 2 || ops < 1) return null
        val v = try { Calc(sb.toString().trim()).run() } catch (e: Exception) { return null }
        if (v.isNaN() || v.isInfinite()) return Res("مش ممكن، القسمة على صفر")
        return Res("الناتج " + fmt(v))
    }

    // ================= الملاحظات وقايمة التسوق =================
    private fun getList(k: String): MutableList<String> =
        (sp().getString(k, "") ?: "").split("\u0001").filter { it.isNotBlank() }.toMutableList()

    private fun putList(k: String, l: List<String>) {
        sp().edit().putString(k, l.joinToString("\u0001")).apply()
    }

    private fun shopish(x: String) =
        setOf("قايمه", "قائمه", "لسته", "ليسته").any { x.endsWith(it) } || x.contains("تسوق") || x.contains("مشتريات")

    private fun noteish(x: String) = x.startsWith("ملاحظ") || x == "نوته" || x == "النوته"

    private fun tryLists(raw: String, n: String): Res? {
        val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val nt = rt.map { Ar.norm(it) }
        val noteIdx = nt.indexOfFirst { noteish(it) }
        val shopIdx = nt.indexOfFirst { shopish(it) }
        if (noteIdx < 0 && shopIdx < 0) return null
        val note = noteIdx >= 0 && (shopIdx < 0 || noteIdx < shopIdx)
        val key = if (note) "notes" else "shop"
        val title = if (note) "الملاحظات" else "قايمة التسوق"
        val kw = if (note) noteIdx else shopIdx
        val addVs = setOf("سجل", "اكتب", "ضيف", "حط", "زود", "اضف", "سجلي", "اكتبلي", "ضيفلي")
        val delVs = setOf("شيل", "امسح", "احذف", "الغي", "فضي")
        val list = getList(key)
        val av = nt.indexOfFirst { it in addVs }
        val dv = nt.indexOfFirst { it in delVs }

        if (dv >= 0) {
            val mi = nt.indexOf("من")
            if (mi < 0) { putList(key, emptyList()); return Res("مسحت $title") }
            val item = Ar.norm((dv + 1 until mi).joinToString(" ") { rt[it] })
            if (item.isBlank()) return Res("أشيل ايه؟")
            val keep = list.filter { !Ar.norm(it).contains(item) }
            putList(key, keep)
            return Res(if (keep.size < list.size) "شيلت $item من $title" else "$item مش موجود في $title")
        }
        if (av >= 0) {
            val text: String
            if (note) {
                text = Extras.stripLead(rt.drop(kw + 1).joinToString(" "))
            } else {
                var e = shopIdx
                while (e > av + 1 && nt[e - 1] in setOf("في", "ل", "علي", "الي", "فى")) e--
                text = if (shopIdx > av) (av + 1 until e).joinToString(" ") { rt[it] }
                       else rt.drop(shopIdx + 1).joinToString(" ")
            }
            if (text.isBlank()) {
                val r = Res("اكتب ايه؟")
                r.followUp = { b ->
                    val x = b.trim()
                    if (x.isEmpty()) null else { putList(key, getList(key) + x); Res("تمام، ضفتها في $title") }
                }
                return r
            }
            putList(key, list + text)
            return Res("تمام، ضفت $text في $title")
        }
        val readV = nt.any { it.startsWith("اقر") || it in setOf("وريني", "عندي", "فيها", "اعرض", "ايه", "اسمعني") }
        if (!readV) return null
        if (list.isEmpty()) return Res("$title فاضية")
        return Res("$title: " + list.take(10).mapIndexed { i, s -> "${i + 1}، $s" }.joinToString(". "))
    }

    // ================= تحكم في الميديا =================
    private fun key(code: Int) {
        val am = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun tryMedia(n: String): Res? {
        val media = has(n, "اغنيه", "اغاني", "مزيكا", "موسيقي", "الفيديو", "المقطع")
        val t = n.split(" ")
        if ((media && has(n, "الجايه", "التاليه", "الي بعدها", "اللي بعدها", "غيرها", "تخطي")) || n == "التالي" || n == "تخطي")
            return Res("تمام") { key(KeyEvent.KEYCODE_MEDIA_NEXT) }
        if (media && has(n, "اللي فاتت", "الي فاتت", "السابقه", "اللي قبلها", "الي قبلها"))
            return Res("تمام") { key(KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        if (media && has(n, "وقف", "اوقف", "بوز", "باوز"))
            return Res("تمام") { key(KeyEvent.KEYCODE_MEDIA_PAUSE) }
        if (media && has(n, "كمل", "شغل", "استمر") && t.size <= 4)
            return Res("تمام") { key(KeyEvent.KEYCODE_MEDIA_PLAY) }
        return null
    }

    // ================= متفرقات =================
    private fun tryMisc(raw: String, n: String): Res? {
        if (has(n, "قرعه", "صوره ولا كتابه", "طره ولا كتابه", "صوره او كتابه", "اطرح عمله", "ارمي عمله", "اقلب عمله"))
            return Res(if (Random.nextBoolean()) "طلعت صورة" else "طلعت كتابة")
        if (has(n, "نرد", "زهر") && has(n, "اطرح", "ارمي", "هات", "العب", "رمي"))
            return Res("طلع " + Random.nextInt(1, 7))
        val rn = Regex("بين (\\d+) و ?(\\d+)").find(n)
        if (rn != null && has(n, "رقم", "اختار", "عشوائي")) {
            val x = rn.groupValues[1].toInt()
            val y = rn.groupValues[2].toInt()
            val lo = minOf(x, y)
            val hi = maxOf(x, y)
            return Res("الرقم " + Random.nextInt(lo, hi + 1))
        }

        if (has(n, "الجو", "الطقس", "درجه الحراره", "درجات الحراره") && !has(n, "ساعه") &&
            has(n, "عامل", "ايه", "كام", "اخبار", "هيبقي", "حاله", "توقعات", "مطر"))
            return Res("بدورلك على الطقس") {
                go(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, "الطقس النهاردة"))
            }

        if (has(n, "ايميل", "بريد", "جيميل", "email", "mail") && has(n, "ابعت", "ارسل", "اكتب", "ابعث", "جهز", "اعمل")) {
            val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val seps = setOf("وقول", "قول", "وقله", "وقوله", "بيقول", "يقول", "وقولها", "وقولهم")
            val si = rt.indexOfFirst { Ar.norm(it) in seps }
            val body = if (si >= 0) rt.drop(si + 1).joinToString(" ").trim() else ""
            val subj = body.split(" ").take(5).joinToString(" ")
            return Res("فتحتلك رسالة إيميل جاهزة، اكتب العنوان وابعتها") {
                go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
                    .putExtra(Intent.EXTRA_SUBJECT, subj).putExtra(Intent.EXTRA_TEXT, body))
            }
        }

        if (has(n, "ميعاد", "موعد", "اجتماع", "حدث") && has(n, "ضيف", "سجل", "حط", "اعمل", "اضف", "اظبط", "احجز")) {
            val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val nt = rt.map { Ar.norm(it) }
            val ki = nt.indexOfFirst { x -> setOf("ميعاد", "موعد", "اجتماع", "حدث").any { x.endsWith(it) } }
            if (ki < 0) return null
            val stops = setOf("بكره", "النهارده", "بعد", "الساعه", "يوم", "الليله")
            val tail = rt.drop(ki + 1)
            val cut = tail.indexOfFirst { Ar.norm(it) in stops }
            val title = (if (cut >= 0) tail.take(cut) else tail).joinToString(" ").trim().ifEmpty { rt[ki] }
            val clk = Ar.clock(n)
            val cal = Calendar.getInstance()
            if (n.contains("بعد بكره")) cal.add(Calendar.DAY_OF_YEAR, 2)
            else if (n.contains("بكره")) cal.add(Calendar.DAY_OF_YEAR, 1)
            if (clk != null) {
                cal.set(Calendar.HOUR_OF_DAY, clk.first)
                cal.set(Calendar.MINUTE, clk.second)
                cal.set(Calendar.SECOND, 0)
            }
            val start = cal.timeInMillis
            return Res("فتحتلك الميعاد في التقويم: $title، اضغط حفظ") {
                val i = Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, title)
                if (clk != null || n.contains("بكره")) {
                    i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                    i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000L)
                }
                go(i)
            }
        }
        return null
    }
}
