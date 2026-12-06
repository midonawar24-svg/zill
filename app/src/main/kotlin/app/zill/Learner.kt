package app.zill

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/** مصدر أسئلة من النت: اقتراحات البحث (اللي الناس بتسأل عنه فعلا) من Google وDuckDuckGo */
object WebQ {
    private val openers = listOf(
        "ازاي", "ليه", "ايه هو", "ايه هي", "امتى", "فين", "مين", "كام", "هل", "يعني ايه",
        "ايه الفرق بين", "ازاي اعمل", "ايه سبب", "ايه فايدة", "طريقة", "ايه اسباب"
    )
    private val topics = listOf(
        "الصحة", "النوم", "الاكل", "الطبخ", "الفلوس", "الشغل", "المذاكرة", "الكورة", "السفر", "الموبايل",
        "الكمبيوتر", "الانترنت", "البرمجة", "الذكاء الاصطناعي", "الطقس", "التاريخ", "الجغرافيا", "العلوم", "الفضاء",
        "السيارات", "البيت", "الصلاة", "رمضان", "الحمل", "الاطفال", "اللغة الانجليزي", "الضرايب", "البنك", "الكهربا", "الميه"
    )
    private val letters = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي"

    private fun http(u: String): String? = try {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) Zill")
        if (c.responseCode in 200..299) c.inputStream.bufferedReader(Charsets.UTF_8).readText() else null
    } catch (e: Exception) { null }

    private fun sugg(prefix: String): List<String> {
        val e = URLEncoder.encode(prefix, "UTF-8")
        val out = ArrayList<String>()
        for (u in listOf(
            "https://suggestqueries.google.com/complete/search?client=firefox&hl=ar&q=$e",
            "https://duckduckgo.com/ac/?type=list&q=$e"
        )) {
            val r = http(u) ?: continue
            try {
                val arr = JSONArray(r).getJSONArray(1)
                for (i in 0 until arr.length()) out.add(arr.getString(i).trim())
            } catch (e2: Exception) {}
        }
        return out
    }

    private fun arabicOk(s: String): Boolean {
        val l = s.count { it.isLetter() }
        return l > 0 && s.count { it in '\u0600'..'\u06FF' }.toDouble() / l >= 0.7 && s.length in 8..100
    }

    /** بيرجّع أسئلة جديدة (مش عارفها ظل). المؤشر بيتحفظ عشان كل مرة تجيب حاجات جديدة */
    fun fetch(ctx: Context, want: Int, stop: () -> Boolean): List<String> {
        val prefs = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val k = Know.of(ctx)
        var cur = prefs.getInt("webq_cursor", 0)
        val out = LinkedHashSet<String>()
        var guard = 0
        while (out.size < want && !stop() && guard++ < 40) {
            val op = openers[cur % openers.size]
            val tp = topics[(cur / openers.size) % topics.size]
            val lt = letters[(cur / (openers.size * topics.size)) % letters.length]
            cur++
            val prefix = when (guard % 3) { 0 -> "$op $tp"; 1 -> "$op $lt"; else -> "$op $tp $lt" }
            for (s in sugg(prefix)) {
                if (!arabicOk(s)) continue
                val b = k.best(s)
                if (b != null && b.second >= 0.8) continue
                out.add(s)
            }
        }
        prefs.edit().putInt("webq_cursor", cur).apply()
        return out.toList()
    }
}

/**
 * التعلّم في الخلفية. الأسئلة بتيجي من 3 مصادر: (1) اللي ظل فشل فيه قبل كده، (2) أسئلة الناس من النت،
 * (3) أسئلة بيألّفها مزوّد ذكاء ويجاوب عليها مزوّد تاني. كل مزوّد ليه عامل (thread) خاص بيه
 * وبياخد من الطابور دفعات أسئلة، فالشغل بيتقسم بينهم تلقائي وكل واحد بيحترم حدّه.
 */
object Learner {
    @Volatile var running = false
    @Volatile var stopFlag = false
    @Volatile var status = ""
    val stats = Teacher.Stats()
    val log = ArrayList<String>()

    private val topicsGen = listOf(
        "معلومات عامة", "الصحة واليوميات", "الشغل والفلوس", "الأكل والبيت", "التكنولوجيا والموبايل", "العلوم والطبيعة",
        "الدين والأدعية", "الكورة والرياضة", "السفر والمواصلات", "المذاكرة والتعليم", "الفضفضة والمشاعر", "هزار وألغاز"
    )

    fun say(s: String) = l(s)

    @Synchronized private fun l(s: String) {
        log.add(s); while (log.size > 300) log.removeAt(0)
        status = s
    }

    fun lines(): String = synchronized(this) { log.takeLast(60).joinToString("\n") }

    private const val BATCH_SYS = "أنت معلم لمساعد صوتي مصري اسمه ظل. هتاخد أسئلة مرقّمة. جاوب كل سؤال بالعامية المصرية في جملة أو اتنين (لحد 220 حرف)، " +
        "من غير رموز أو قوائم أو إيموجي. لو مش متأكد من معلومة قول إنك مش متأكد ومتألفش. " +
        "رجّع JSON array بس بالشكل: [{\"i\":1,\"a\":\"الرد\"}] بنفس الأرقام."

    private fun cut(s: String, o: Char, c: Char): String? {
        val a = s.indexOf(o); val b = s.lastIndexOf(c)
        return if (a >= 0 && b > a) s.substring(a, b + 1) else null
    }

    private fun clean(s: String) = s.replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim().trim('"').take(260)

    /** @param target أقصى عدد إجابات في الجلسة، @param batch عدد الأسئلة في الطلب الواحد، @param gapMs راحة بين الطلبات لكل مزوّد */
    fun run(ctx: Context, target: Int, batch: Int = 5, gapMs: Long = 4000L) {
        if (running) return
        running = true
        val app = ctx.applicationContext
        val k = Know.of(app)
        val prefs = app.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val st = Teacher.Stats()
        val ps = Council.providers(app)
        try {
            if (ps.isEmpty()) { l("ℹ التعلّم في الخلفية من غير شاشة محتاج مزوّد أونلاين. للتعلّم من غير مفتاح استخدم «وسيط جيميناي ⇄ شات جي بي تي» من تبويب التعلّم"); return }
            if (!Council.hasNet(app)) { l("⚠ النت فاصل. هسيب التعلّم لحد ما يرجع"); return }
            l("▶ بدأ التعلّم في الخلفية بـ ${ps.size} مزوّد: ${ps.joinToString("، ") { it.name }}")
            val queue = ConcurrentLinkedQueue<String>()
            val done = AtomicInteger(0)
            val refillLock = Any()
            var genIdx = prefs.getInt("gen_topic", 0)

            fun refill() = synchronized(refillLock) {
                if (queue.size >= batch * ps.size) return@synchronized
                // 1) فجوات
                for (g in k.openGaps(20)) queue.add(g.first)
                // 2) أسئلة من النت
                val web = try { WebQ.fetch(app, 40) { stopFlag } } catch (e: Exception) { emptyList() }
                queue.addAll(web); if (web.isNotEmpty()) l("🌐 جبت ${web.size} سؤال من النت")
                // 3) مزوّد بيألّف أسئلة لمزوّد تاني
                if (queue.size < batch * ps.size && ps.isNotEmpty()) {
                    val p = ps[genIdx % ps.size]
                    val topic = topicsGen[genIdx % topicsGen.size]
                    genIdx++; prefs.edit().putInt("gen_topic", genIdx).apply()
                    try {
                        val r = Council.call(app, p, "أنت بتساعد في تدريب مساعد صوتي مصري.",
                            "اكتب 10 أسئلة مختلفة بيسألها مستخدم مصري لمساعد صوتي في موضوع: $topic. بالعامية المصرية، قصيرة. رجّع JSON array من strings بس.", 0.9, 700)
                        val a = JSONArray(cut(r, '[', ']') ?: "[]")
                        var n = 0
                        for (i in 0 until a.length()) { val s = a.optString(i).trim(); if (s.length in 5..120) { queue.add(s); n++ } }
                        if (n > 0) l("🧠 ${p.name} ألّف $n سؤال في «$topic»")
                    } catch (e: Exception) { l("⚠ ${e.message}") }
                }
            }

            fun worker(p: Council.P) {
                var fails = 0
                while (!stopFlag && done.get() < target) {
                    if (queue.size < batch) refill()
                    val qs = ArrayList<String>()
                    while (qs.size < batch) { qs.add(queue.poll() ?: break) }
                    if (qs.isEmpty()) { l("مفيش أسئلة جديدة دلوقتي"); break }
                    // سؤال ظل عارفه خلاص ما يتبعتش
                    val todo = qs.filter { q -> k.best(q)?.second?.let { it < 0.85 } ?: true }
                    if (todo.isEmpty()) continue
                    st.asked += todo.size
                    try {
                        val prompt = todo.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n")
                        val r = Council.call(app, p, BATCH_SYS, prompt, 0.4, 900, 60000)
                        val arr = JSONArray(cut(r, '[', ']') ?: throw RuntimeException("رد مش JSON"))
                        var got = 0
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val idx = o.optInt("i", 0) - 1
                            val a = clean(o.optString("a", ""))
                            if (idx in todo.indices && a.length >= 3) {
                                val q = todo[idx]
                                if (Council.storable(q)) k.addLearned(q, a, "council")
                                got++
                            }
                        }
                        st.taught += got; done.addAndGet(got); fails = 0
                        l("🎓 ${p.name}: اتعلّم $got من ${todo.size} (الإجمالي ${done.get()}/$target)")
                    } catch (f: Council.Fail) {
                        st.failed += todo.size
                        todo.forEach { queue.add(it) }            // ارجعهم للطابور وحد تاني ياخدهم
                        l("⚠ ${f.message}")
                        if (f.kind == Council.Kind.NO_NET) { l("⏸ النت فاصل، وقفت الجلسة"); stopFlag = true; return }
                        if (f.kind == Council.Kind.AUTH) return
                        fails++
                        if (fails >= 5) { l("⛔ وقفت ${p.name} بعد 5 فشل ورا بعض"); return }
                        Thread.sleep(if (f.kind == Council.Kind.RATE) 65_000L else 8_000L)
                    } catch (e: Exception) {
                        st.failed += todo.size; fails++
                        l("⚠ ${p.name}: ${e.message}")
                        if (fails >= 5) return
                    }
                    Thread.sleep(gapMs)
                }
            }

            val ts = ps.map { p -> Thread { try { worker(p) } catch (e: Throwable) { l("⚠ ${p.name}: ${e.message}") } }.also { it.start() } }
            ts.forEach { it.join() }
            l("✅ خلصت: سأل ${st.asked}، اتعلّم ${st.taught}، فشل ${st.failed}")
        } finally {
            k.saveSession(prefs, st)
            running = false
        }
    }
}

/**
 * أمثلة "نفّذ": جمل مصرية بيقولها المستخدم + الأمر المطلوب بصيغة CMD: (نفس صيغة Brain). بتتخزن في ملف لوحدها
 * (مش في ذاكرة الإجابات، عشان ظل ما يقولش "CMD:" بصوت عالي). وبتتضاف لملف التدريب عند التصدير.
 */
object CmdGen {
    private fun file(ctx: Context) = java.io.File(ctx.filesDir, "cmd_examples.jsonl")
    fun count(ctx: Context): Int = try { file(ctx).readLines().size } catch (e: Exception) { 0 }
    @Volatile var running = false

    // الأمر + أمثلة بتحدد الشكل المقبول (نفس أمثلة تعليمات Brain)
    private val kinds = listOf(
        "منبه" to "CMD: اظبط المنبه الساعة 6 الصبح",
        "تايمر" to "CMD: تايمر 10 دقايق",
        "فتح تطبيق" to "CMD: افتح واتساب",
        "اتصال بجهة اتصال" to "CMD: اتصل بماما",
        "بحث في جوجل" to "CMD: دور على اسعار الدهب",
        "الكشاف" to "CMD: شغل الكشاف",
        "الطريق لمكان" to "CMD: وديني الهرم",
        "إرسال رسالة واتساب" to "CMD: ابعت لاختي على واتساب وقول لها انا جاي",
        "الرد على آخر رسالة" to "CMD: رد عليه وقول لها انا جاي",
        "قراءة آخر رسالة" to "CMD: اخر رسالة",
        "تسجيل ملاحظة" to "CMD: سجل ملاحظة اشتري لبن",
        "قايمة التسوق" to "CMD: ضيف لبن لقايمة التسوق",
        "حساب" to "CMD: احسب 15 في 7",
        "الاغنية الجاية" to "CMD: الاغنية الجاية",
        "ميعاد في التقويم" to "CMD: ضيف ميعاد دكتور بكره الساعة 5",
        "عدم الإزعاج" to "CMD: متزعجنيش ساعة",
        "تحديد جهة مهمة" to "CMD: اعتبر ماما مهمة"
    )
    private val verbs = listOf("اظبط", "تايمر", "افتح", "اتصل", "دور", "شغل", "وديني", "ابعت", "رد", "اخر", "سجل", "ضيف", "احسب", "الاغنية", "متزعجنيش", "اعتبر", "اقفل", "وقف")

    private fun valid(cmd: String): Boolean {
        val c = cmd.trim()
        if (!c.startsWith("CMD:") || c.length !in 8..90 || c.contains("\n")) return false
        val body = c.removePrefix("CMD:").trim()
        return verbs.any { body.startsWith(it) } && body.count { it in '\u0600'..'\u06FF' || it.isDigit() } >= 3
    }

    fun run(ctx: Context, perKind: Int) {
        if (running) return
        running = true
        val app = ctx.applicationContext
        try {
            val ps = Council.providers(app)
            if (ps.isEmpty()) { Learner.say("ℹ مفيش مزوّد أونلاين. استخدم «وسيط جيميناي ⇄ شات جي بي تي» من تبويب التعلّم"); return }
            val seen = HashSet<String>(); val f = file(app)
            if (f.exists()) f.readLines().forEach { try { seen.add(JSONObject(it).getString("u")) } catch (e: Exception) {} }
            var added = 0; var pi = 0
            for ((kind, ex) in kinds) {
                if (Learner.stopFlag) break
                var tries = 0; var got = 0
                while (got < perKind && tries++ < 4 && !Learner.stopFlag) {
                    val p = ps[pi++ % ps.size]
                    try {
                        val r = Council.call(app, p, "أنت بتجهّز بيانات تدريب لمساعد صوتي مصري.",
                            "اكتب 15 جملة مختلفة بيقولها مستخدم مصري لمساعد صوتي عشان يطلب: $kind. بالعامية المصرية بصياغات متنوعة (رسمي، مستعجل، كلام عادي، فيه تفاصيل مختلفة). " +
                            "ولكل جملة اكتب الأمر المطلوب بنفس شكل المثال ده بالظبط: $ex . رجّع JSON array بس من objects بالشكل [{\"u\":\"الجملة\",\"cmd\":\"CMD: ...\"}]", 0.9, 1200, 60000)
                        val a = JSONArray(r.substring(r.indexOf('['), r.lastIndexOf(']') + 1))
                        for (i in 0 until a.length()) {
                            val o = a.getJSONObject(i); val u = o.optString("u").trim(); val c = o.optString("cmd").trim()
                            if (u.length in 4..120 && valid(c) && seen.add(u)) {
                                f.appendText(JSONObject().put("u", u).put("cmd", c).toString() + "\n", Charsets.UTF_8); got++; added++
                            }
                        }
                    } catch (e: Council.Fail) {
                        Learner.say("⚠ ${e.message}"); if (e.kind == Council.Kind.NO_NET) return
                        Thread.sleep(if (e.kind == Council.Kind.RATE) 30_000L else 5_000L)
                    } catch (e: Exception) { Learner.say("⚠ ${e.message}") }
                    Thread.sleep(2500)
                }
                Learner.say("⚙ $kind: +$got (الإجمالي $added)")
            }
            Learner.say("✅ أمثلة الأوامر: اتضاف $added، الإجمالي دلوقتي ${count(app)}")
        } finally { running = false }
    }

    /** بيكتب أمثلة الأوامر بصيغة التدريب */
    fun export(ctx: Context, system: String, out: java.io.Writer): Int {
        var n = 0
        try {
            for (line in file(ctx).readLines()) {
                val o = JSONObject(line)
                val m = JSONArray().put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", o.getString("u")))
                    .put(JSONObject().put("role", "assistant").put("content", o.getString("cmd")))
                out.write(JSONObject().put("messages", m).toString()); out.write("\n"); n++
            }
        } catch (e: Exception) {}
        return n
    }
}

/** خدمة أمامية (إشعار صغير) عشان الجلسة تكمّل والشاشة مقفولة أو وانت شغال على حاجة تانية */
class LearnService : Service() {
    private var wl: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "STOP") { Learner.stopFlag = true; return START_NOT_STICKY }
        val n = i?.getIntExtra("n", 200) ?: 200
        val mode = i?.getStringExtra("mode") ?: "learn"
        startFg()
        if (Learner.running || CmdGen.running || CloudTrainer.running) return START_NOT_STICKY
        Learner.stopFlag = false
        wl = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zill:learn").apply { acquire(5 * 60 * 60 * 1000L) }
        Thread {
            try {
                when (mode) {
                    "cmd" -> CmdGen.run(this, n)
                    "train" -> CloudTrainer.run(this)
                    "auto" -> {   // يتعلّم ← يولّد أوامر ← يدرّب ← يركّب
                        Learner.run(this, n)
                        if (!Learner.stopFlag) CmdGen.run(this, 12)
                        if (!Learner.stopFlag) CloudTrainer.run(this)
                    }
                    else -> Learner.run(this, n)
                }
            } finally {
                try { wl?.release() } catch (e: Exception) {}
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("learn", "تعلّم ظل", NotificationManager.IMPORTANCE_LOW))
        val stop = android.app.PendingIntent.getService(this, 1, Intent(this, LearnService::class.java).setAction("STOP"),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val nt = Notification.Builder(this, "learn")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("ظل بيتعلّم في الخلفية")
            .setContentText("بيتعلّم ويدرّب نفسه")
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "إيقاف", stop).build())
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(77, nt, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(77, nt)
    }

    override fun onDestroy() { Learner.stopFlag = true; try { wl?.release() } catch (e: Exception) {}; super.onDestroy() }

    companion object {
        fun start(ctx: Context, n: Int, mode: String = "learn") {
            val i = Intent(ctx, LearnService::class.java).putExtra("n", n).putExtra("mode", mode)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }
        fun stop(ctx: Context) { Learner.stopFlag = true }
    }
}
