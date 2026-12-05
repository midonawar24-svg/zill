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

    private fun clean(s: String): String =
        s.replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim().trim('"', '“', '”').take(260)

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
                    "رد بالعامية المصرية بجملة أو اتنين قصار من غير رموز أو قوائم، كأنك صاحب بيكلم صاحبه. السؤال: $q"))
                if (a.length < 3) throw RuntimeException("الرد فاضي")
                k.addLearned(q, a, "gemini-app")
                st.taught++
                fails = 0
                log("🎓 جيميناي: ${fmt(a)}")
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
}
