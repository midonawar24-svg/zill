package app.zill

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * جلسة تعلّم: ظل بيتكلم مع "معلم" (نموذج قوي أونلاين زي Gemini بنفس مفتاحك):
 * 1) المعلم بيعلّمه ردود الحاجات اللي سأل عنها قبل كده وما عرفش يرد
 * 2) المعلم بيألّف أسئلة جديدة، وظل بيجاوب بمعرفته الحالية، والمعلم بيقيّم الرد
 *    وبيكتب الرد الأحسن لو التقييم أقل من 4. كل ده بيتخزن في الذاكرة.
 * ملحوظة: ده تخزين ردود واسترجاعها (مش تدريب للنموذج). راجع شروط استخدام مزوّد الـ API بتاعك.
 */
object Teacher {
    class Stats {
        var asked = 0; var known = 0; var improved = 0; var taught = 0; var failed = 0
        var graded = 0; var scoreSum = 0
    }

    class RateLimit : RuntimeException("حد الاستخدام المجاني خلص، جرب بعد شوية")

    private val topics = listOf(
        "تحيات وسلام وأحوال", "فضفضة ومشاعر (زهق، فرح، قلق)", "الأكل والطبخ", "الكورة والرياضة", "الشغل والمذاكرة",
        "الفلوس والتوفير", "الصحة والنوم", "العيلة والأصحاب", "السفر والمواصلات", "الموبايل والتكنولوجيا",
        "الأفلام والمسلسلات والأغاني", "الدين والأدعية", "الطقس والفصول", "نصايح يومية", "أسئلة معلومات عامة بسيطة",
        "هزار ونكت وألغاز"
    )

    private const val SYS_TEACH =
        "أنت معلم لمساعد صوتي مصري اسمه ظل. اكتب الرد المثالي اللي ظل لازم يقوله: عامية مصرية طبيعية زي شاب مصري ودود، " +
        "جملة أو اتنين (لحد 220 حرف)، من غير رموز أو قوائم أو إيموجي، والأرقام بالحروف. لو هتنادي المستخدم قول يا {n}. " +
        "لو السؤال محتاج معلومة مش متأكد منها قول إنك مش متأكد ومتألفش. اكتب الرد بس من غير أي مقدمة."

    fun call(cfg: Triple<String, String, String>, system: String, user: String, temp: Double, maxTok: Int): String {
        val (url, key, model) = cfg
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", system))
        msgs.put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject().put("model", model).put("messages", msgs).put("max_tokens", maxTok).put("temperature", temp)
        for (attempt in 0..1) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 40000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("Authorization", "Bearer $key")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val resp = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            if (code == 429) { if (attempt == 0) { Thread.sleep(20_000); continue } else throw RateLimit() }
            if (code !in 200..299) throw RuntimeException("HTTP $code ${resp.take(120)}")
            return JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        }
        throw RateLimit()
    }

    private fun cut(s: String, open: Char, close: Char): String? {
        val a = s.indexOf(open)
        val b = s.lastIndexOf(close)
        return if (a >= 0 && b > a) s.substring(a, b + 1) else null
    }

    private fun clean(s: String): String = LearnGuard.clean(s)

    private const val ASK = "جاوب بالعامية المصرية في جملة أو اتنين كاملين، من غير ما تسأل سؤال تاني ومن غير ما تقول إنك ذكاء اصطناعي ومن غير روابط أو رموز. السؤال: "

    private fun genQuestions(cfg: Triple<String, String, String>, topic: String, n: Int): List<String> {
        val r = call(
            cfg, "أنت بتساعد في تدريب مساعد صوتي مصري.",
            "اكتب $n جمل مختلفة بيقولها مستخدم مصري لمساعد صوتي في موضوع: $topic. " +
                "بالعامية المصرية الطبيعية، جمل قصيرة، منها أسئلة ومنها فضفضة ومنها كلام عادي، " +
                "ومش أوامر تنفيذ زي المنبه والاتصال. رجّع JSON array من strings بس.",
            0.9, 600
        )
        val j = cut(r, '[', ']') ?: return emptyList()
        val a = JSONArray(j)
        val out = ArrayList<String>()
        for (i in 0 until a.length()) {
            val s = a.optString(i).trim()
            if (s.length in 3..120) out.add(s)
        }
        return out
    }

    private fun teach(cfg: Triple<String, String, String>, q: String): String =
        clean(call(cfg, SYS_TEACH, "المستخدم قال: $q", 0.7, 220))

    /** (التقييم، الرد الأحسن أو null) */
    private fun grade(cfg: Triple<String, String, String>, q: String, a: String): Pair<Int, String?> {
        val r = call(
            cfg, SYS_TEACH,
            "المستخدم قال: $q\nرد ظل الحالي: $a\n" +
                "قيّم الرد من 1 لـ 5 (5 = طبيعي ومظبوط وبالمصري ومفيد). لو التقييم أقل من 4 اكتب الرد الأحسن. " +
                "رجّع JSON بس بالشكل: {\"score\": رقم, \"better\": \"الرد الأحسن أو فاضي\"}",
            0.3, 300
        )
        val j = cut(r, '{', '}') ?: return Pair(0, null)
        val o = JSONObject(j)
        val sc = o.optInt("score", 0)
        val b = clean(o.optString("better", ""))
        return Pair(sc, if (b.isEmpty()) null else b)
    }

    fun session(
        ctx: Context, cfg: Triple<String, String, String>, n: Int,
        probe: (String) -> String?, log: (String) -> Unit, stop: () -> Boolean
    ): Stats {
        val k = Know.of(ctx)
        val prefs = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val st = Stats()
        val pauseMs = 3500L
        fun fmt(s: String) = s.replace("يا {n}", "يا صاحبي").replace("{n}", "صاحبي")
        try {
            // 1) الحاجات اللي سأل عنها وفشل
            for (g in k.openGaps(maxOf(1, n / 2))) {
                if (stop()) break
                st.asked++
                log("❓ (سُئل ${g.second} مرة وما عرفش) ${g.first}")
                try {
                    val a = teach(cfg, g.first)
                    if (a.isNotEmpty()) { k.addLearned(g.first, a, "teacher"); st.taught++; log("🎓 المعلم: ${fmt(a)}") }
                } catch (e: RateLimit) { throw e } catch (e: Exception) { st.failed++; log("⚠ ${e.message}") }
                Thread.sleep(pauseMs)
            }
            // 2) أسئلة جديدة من المعلم
            var ti = prefs.getInt("teach_topic", 0)
            var guard = 0
            while (st.asked < n && !stop() && guard++ < 12) {
                val topic = topics[ti % topics.size]
                ti++
                prefs.edit().putInt("teach_topic", ti).apply()
                log("📚 موضوع: $topic")
                val qs = try { genQuestions(cfg, topic, minOf(5, n - st.asked)) } catch (e: RateLimit) { throw e } catch (e: Exception) {
                    st.failed++; log("⚠ ${e.message}"); emptyList()
                }
                Thread.sleep(pauseMs)
                for (q in qs) {
                    if (stop() || st.asked >= n) break
                    st.asked++
                    log("❓ $q")
                    try {
                        val mine = probe(q)
                        if (mine == null) {
                            log("🤖 ظل: (معرفش أرد)")
                            val a = teach(cfg, q)
                            if (a.isNotEmpty()) { k.addLearned(q, a, "teacher"); st.taught++; log("🎓 المعلم: ${fmt(a)}") }
                        } else {
                            log("🤖 ظل: ${fmt(mine)}")
                            val (sc, better) = grade(cfg, q, fmt(mine))
                            if (sc > 0) { st.graded++; st.scoreSum += sc }
                            if (sc >= 4) { st.known++; log("✅ تقييم $sc/5") }
                            else if (better != null) { k.addLearned(q, better, "teacher"); st.improved++; log("📝 تقييم $sc/5 — الأحسن: ${fmt(better)}") }
                            else { st.failed++; log("⚠ ما قدرتش أقيّم") }
                        }
                    } catch (e: RateLimit) { throw e } catch (e: Exception) { st.failed++; log("⚠ ${e.message}") }
                    Thread.sleep(pauseMs)
                }
            }
        } catch (e: RateLimit) {
            log("⛔ ${e.message}")
        }
        k.saveSession(prefs, st)
        return st
    }

    private val seeds = listOf(
        "ازيك يا ظل النهارده", "انا زهقان اوي", "عايز حاجة تفرفشني", "ايه رأيك اتغدى ايه النهارده", "انا مضغوط في الشغل",
        "عندي امتحان بكرة وخايف", "مش عارف انام", "قولي نصيحة للصبح", "ايه احسن طريقة اوفر بيها فلوس", "انا تعبان وعايز ارتاح",
        "فرحان اوي النهارده", "زعلان من صاحبي", "ايه اخبار الجو", "عايز اتعلم حاجة جديدة", "قولي معلومة غريبة",
        "ازاي اذاكر كويس", "انا قلقان من بكرة", "تفتكر الاهلي هيكسب", "عايز اروح مشوار بس كسلان", "قولي نكتة حلوة",
        "ايه احسن اكلة مصرية", "انا مليت من الموبايل", "عايز اشجع نفسي", "ازاي اصحى بدري", "قولي حاجة تهديني",
        "انا حاسس اني لوحدي", "ايه احسن رياضة في البيت", "بحب القهوة اوي", "عايز اغير روتيني", "ازاي اتعامل مع واحد بيضايقني",
        "قولي مثل مصري ومعناه", "فاضيلي ساعة اعمل فيها ايه", "عندي صداع", "نفسي اسافر", "انا جعان اوي",
        "ازاي ابدأ اوفر", "انا بحب القراية", "تعبت من الزحمة", "عايز اهدى", "قولي لغز",
        "ايه اللي يخليني ابقى مبسوط", "انا مش مركز", "ازاي اتكلم قدام ناس", "ايه احسن وقت للمذاكرة", "حاسس بملل في الشغل",
        "ازاي ابقى اجتماعي اكتر", "ايه رأيك في السهر", "انا بحب اتفرج على افلام", "عايز نصيحة قبل المقابلة", "انا فخور بنفسي النهارده"
    )

    /** نسخة تعلّم بتكلّم تطبيق جيميناي المتسطّب (من غير مفتاح API). سؤال واحد لكل حاجة ظل مش عارفها. */
    fun sessionApp(
        ctx: Context, n: Int, probe: (String) -> String?, log: (String) -> Unit, stop: () -> Boolean
    ): Stats {
        val k = Know.of(ctx)
        val prefs = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val st = Stats()
        fun fmt(s: String) = s.replace("يا {n}", "يا صاحبي").replace("{n}", "صاحبي")
        val todo = ArrayList<String>()
        for (g in k.openGaps(maxOf(1, n / 2))) todo.add(g.first)
        for (q in seeds.shuffled()) {
            if (todo.size >= n) break
            if (q !in todo && probe(q) == null) todo.add(q)
        }
        if (todo.isEmpty()) log("ظل عارف الأسئلة اللي عندي كلها. جرب بعد ما تتكلم معاه شوية")
        var fails = 0
        for (q in todo.take(n)) {
            if (stop() || fails >= 3) break
            st.asked++
            log("❓ $q")
            try {
                val a = clean(GemBridge.ask(ctx,
                    ASK + q))
                if (a.length < 3) throw RuntimeException("الرد فاضي")
                if (k.addLearned(q, a, "gemini-app")) { st.taught++; log("🎓 جيميناي: ${fmt(a)}") }
                else log("🚫 ما حفظتش: ${k.lastRejected}")
                fails = 0
            } catch (e: Exception) {
                st.failed++; fails++
                log("⚠ ${e.message}")
                val d = GemBridge.dump
                if (d.isNotBlank()) log("🔍 اللي شفته في شاشة جيميناي (ابعتهولي لو محتاج تعديل):\n$d")
            }
            Thread.sleep(2000)
        }
        if (fails >= 3) log("⛔ وقفت بعد 3 محاولات فاشلة ورا بعض")
        k.saveSession(prefs, st)
        return st
    }

    // ===== تعلّم مستمر من غير مفاتيح: الأسئلة من اقتراحات بحث جوجل، والإجابات من تطبيق جيميناي =====
    private val starters = listOf("ازاي", "ليه", "يعني ايه", "ايه هو", "ايه الفرق بين", "طريقة", "افضل", "هل", "امتى", "فين", "ايه اسباب", "نصايح")
    private val baseWords = mutableListOf(
        "اكل", "طبخ", "كورة", "شغل", "مذاكرة", "فلوس", "نوم", "صحة", "سفر", "موبايل", "افلام", "طقس", "رياضة", "قهوة",
        "صحاب", "عيلة", "توتر", "وقت", "تنظيم", "تاريخ", "علوم", "فضاء", "حيوانات", "سيارات", "برمجة", "لغات", "صحة نفسية",
        "تغذية", "فيتامينات", "مصر", "القاهرة", "رمضان", "حج", "زواج", "بيت", "ديكور", "نباتات", "تصوير", "موسيقى", "كتب"
    )

    /** اقتراحات الإكمال التلقائي في جوجل (من غير مفتاح) */
    private fun suggest(q: String): List<String> {
        val c = URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=ar&q=" +
            java.net.URLEncoder.encode(q, "UTF-8")).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        try {
            val t = c.inputStream.bufferedReader(Charsets.UTF_8).readText()
            val arr = JSONArray(t).getJSONArray(1)
            return (0 until arr.length()).map { arr.getString(it).trim() }
        } finally { c.disconnect() }
    }

    /**
     * الوسيط: ظل بيكلّم جيميناي وشات جي بي تي (اللي متسطّبين) بالتبادل ويتعلّم من الاتنين.
     * مرة يطلب من واحد منهم يألّف أسئلة ويبعتها للتاني يجاوب عليها، ومرة الأسئلة من اقتراحات جوجل.
     * لو واحد منهم قال إن الفترة المجانية خلصت بيتقفل 4 ساعات ويكمّل مع التاني، ولو الاتنين وقفوا بيستنى ويرجع لوحده.
     */
    fun sessionAppAuto(
        ctx: Context, probe: (String) -> String?, log: (String) -> Unit, stop: () -> Boolean
    ): Stats {
        val k = Know.of(ctx)
        val prefs = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val st = Stats()
        val rnd = java.util.Random()
        val asked = HashSet<String>()
        class Q(val q: String, val gen: Int) { var tries = 0 }
        val pool = ArrayDeque<Q>()
        val engines = listOf(GemBridge.GEMINI, GemBridge.CHATGPT).filter { GemBridge.installed(ctx, it) }
        if (engines.isEmpty()) { log("⚠ لا جيميناي ولا شات جي بي تي متسطّبين"); return st }
        val blocked = LongArray(engines.size)
        val lastUsed = LongArray(engines.size)
        val failsE = IntArray(engines.size)
        var refills = 0
        var idle = 0
        fun now() = System.currentTimeMillis()
        fun fmt(s: String) = s.replace("يا {n}", "يا صاحبي").replace("{n}", "صاحبي")
        fun nap(ms: Long) { var t = 0L; while (t < ms && !stop()) { Thread.sleep(1000); t += 1000 } }
        fun pick(avoid: Int): Int {
            val ok = engines.indices.filter { blocked[it] <= now() }
            if (ok.isEmpty()) return -1
            val pref = ok.filter { it != avoid }.ifEmpty { ok }
            return pref.minByOrNull { lastUsed[it] } ?: -1
        }
        fun enq(q: String, gen: Int, minLen: Int = 8, check: Boolean = true): Boolean {
            if (q.length !in minLen..120 || q in asked) return false
            if (check && probe(q) != null) return false
            asked.add(q); pool.add(Q(q, gen)); return true
        }
        /** بيكلّم تطبيق واحد. null لو فشل أو خلصت فترته */
        fun callEngine(e: Int, prompt: String): String? {
            lastUsed[e] = now()
            try {
                val a = GemBridge.ask(ctx, prompt, engines[e])
                failsE[e] = 0
                return a
            } catch (x: GemBridge.LimitReached) {
                blocked[e] = now() + 4 * 3600_000L
                val rest = engines.indices.filter { it != e && blocked[it] <= now() }.joinToString(" و ") { engines[it].name }
                log("⏳ ${x.message}. " + (if (rest.isNotEmpty()) "هكمّل مع $rest" else "مفيش حد تاني شغال، هستنى وأرجع لوحدي"))
            } catch (x: Exception) {
                st.failed++; failsE[e]++
                log("⚠ ${engines[e].name}: ${x.message}")
                val d = GemBridge.dump
                if (failsE[e] == 1 && d.isNotBlank()) log("🔍 اللي شفته في الشاشة (ابعتهولي لو محتاج تعديل):\n$d")
                if (failsE[e] >= 3) { blocked[e] = now() + 10 * 60_000L; failsE[e] = 0; log("⏸ ${engines[e].name}: هسيبه 10 دقايق") }
            }
            return null
        }
        /** اقتراحات جوجل (من غير مفتاح) */
        fun fromGoogle() {
            var tries = 0
            while (pool.size < 8 && tries < 4 && !stop()) {
                tries++
                val seed = starters[rnd.nextInt(starters.size)] + " " + baseWords[rnd.nextInt(baseWords.size)]
                try {
                    for (sug in suggest(seed)) {
                        if (enq(sug, -1)) {
                            val w = sug.substringAfterLast(' ')
                            if (w.length >= 3 && w !in baseWords && baseWords.size < 600) baseWords.add(w)
                        }
                    }
                } catch (e: Exception) { log("⚠ جوجل ما ردش (${e.message})"); break }
            }
        }
        /** أحد التطبيقين يألّف أسئلة، والتاني هو اللي هيجاوب عليها */
        fun fromEngine() {
            val e = pick(-1)
            if (e < 0) return
            val topic = baseWords[rnd.nextInt(baseWords.size)]
            log("📝 بطلب من ${engines[e].name} أسئلة عن «$topic»")
            val raw = callEngine(e,
                "اكتب 8 أسئلة قصيرة ومختلفة بالعامية المصرية عن موضوع «$topic» زي ما صاحب بيسأل صاحبه، كل سؤال ينتهي بعلامة استفهام، من غير ترقيم أو شرح.") ?: return
            var n = 0
            for (part in raw.split(Regex("(?<=[؟?])"))) {
                val q = part.replace(Regex("^[\\d٠-٩.\\-)•*\\s]+"), "").trim()
                if (q.endsWith("؟") || q.endsWith("?")) if (enq(q, e)) n++
            }
            log("✔ ${engines[e].name} ألّف $n سؤال جديد")
        }
        fun refill() {
            refills++
            for (g in k.openGaps(10)) enq(g.first, -1, 2, false)
            val wild = prefs.getBoolean("teach_wild", false)   // أسئلة عشوائية من جوجل/التطبيقات: مقفولة إلا لو فتحتها
            if (wild && refills % 2 == 0 && engines.size > 1) fromEngine()
            if (wild && pool.size < 4) fromGoogle()
            if (pool.isEmpty()) for (q in seeds.shuffled()) { if (enq(q, -1)) if (pool.size >= 8) break }
        }

        log("♾ الوسيط شغّال مع: " + engines.joinToString(" و ") { it.name } + ". هفضل شغال لحد ما توقفني")
        while (!stop()) {
            if (pool.size < 3) refill()
            if (pool.isEmpty()) { log("مفيش أسئلة جديدة دلوقتي، هحاول تاني بعد نص دقيقة"); nap(30_000); continue }
            val item = pool.removeFirst()
            val e = pick(item.gen)
            if (e < 0) {
                val wait = (blocked.minOrNull() ?: 0L) - now()
                if (idle++ % 10 == 0) log("⏳ كل التطبيقات واقفة دلوقتي. هفضل أجرب كل دقيقة، فاضل تقريبا ${maxOf(1L, wait / 60000 + 1)} دقيقة")
                pool.addFirst(item); nap(60_000); continue
            }
            idle = 0
            st.asked++
            log("❓ [${engines[e].name}] ${item.q}")
            val a = callEngine(e,
                ASK + item.q)
            val ans = if (a == null) "" else clean(a)
            if (ans.length < 3) {
                item.tries++
                if (item.tries < 3) pool.addFirst(item)
            } else {
                if (k.addLearned(item.q, ans, if (engines[e] === GemBridge.CHATGPT) "chatgpt-app" else "gemini-app")) {
                    st.taught++
                    log("🎓 ${engines[e].name}: ${fmt(ans)}")
                } else log("🚫 ما حفظتش (${k.lastRejected}): ${item.q}")
            }
            nap(2000)
        }
        k.saveSession(prefs, st)
        return st
    }
}
