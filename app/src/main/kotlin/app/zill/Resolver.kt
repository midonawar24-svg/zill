package app.zill

import android.content.Context

/**
 * لما ظل ما يعرفش إجابة سؤال: بيسأل جيميناي وشات جي بي تي (من التطبيقات المتسطّبة، من غير مفاتيح)
 * قبل ما يقول "مش عارف". ولو ما قدرش بيقولك السبب بالظبط (النت فاصل، خدمة إمكانية الوصول مقفولة،
 * التطبيق خلّص الحد...) ويعرض عليك إنك انت تعلّمه الإجابة.
 * بيشتغل على thread خلفي (بياخد من 10 ثواني لدقيقة).
 */
object Resolver {
    private const val MARK = "(طلب من تطبيق ظل) "
    @Volatile private var lastGood = ""
    private val limitedUntil = HashMap<String, Long>()

    fun enabled(ctx: Context): Boolean = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE).getBoolean("live_ask", true)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("zill", Context.MODE_PRIVATE).edit().putBoolean("live_ask", on).apply()
    }

    /** اللي نجح آخر مرة الأول */
    private fun engines(ctx: Context): List<GemBridge.Tgt> =
        GemBridge.ALL.filter { GemBridge.installed(ctx, it) }
            .sortedBy { if (it.name == lastGood) 0 else 1 }

    /** هل نسأل؟ (سؤال قصير، الميزة شغالة، وفيه مفتاح ذكاء أو تطبيق ذكاء متسطّب) */
    fun eligible(ctx: Context, raw: String): Boolean =
        enabled(ctx) && Lang.kind(raw) == Lang.Kind.QUESTION && !Lang.isLong(raw) &&
            (engines(ctx.applicationContext).isNotEmpty() || Council.providers(ctx.applicationContext).isNotEmpty())

    fun resolve(ctx: Context, raw: String, mind: Mind): Res {
        val app = ctx.applicationContext
        val es = engines(app)
        val hasApi = Council.providers(app).isNotEmpty()
        if (es.isEmpty() && !hasApi) return noAnswer(mind, raw, "مفيش مفتاح ذكاء ولا جيميناي ولا شات جي بي تي ولا كلود متسطّبين")
        if (!Council.hasNet(app)) return noAnswer(mind, raw, "النت فاصل عندي دلوقتي")
        val why = ArrayList<String>()

        // 1) أدخل المواقع واجمع مصادر
        val web = try { Researcher.gather(app, raw) } catch (e: Exception) { why.add("البحث في النت وقع (${e.message ?: e.javaClass.simpleName})"); null }
        if (web != null) Learner.say("🌐 قريت ${web.srcs.size} مصدر: ${web.hosts().joinToString("، ")}")

        // 2) مفاتيح API (أسرع وأدق): مداولة بين أكتر من ذكاء لو السؤال عميق
        if (hasApi) {
            try {
                val (a, who) = Researcher.askCouncil(app, raw, web)
                if (a.length >= 3 && !Council.looksUnknown(a)) {
                    if (!Researcher.needsFresh(raw)) Know.of(app).addLearned(raw, a, "council")
                    return Res(a)
                }
                why.add("$who ما عرفش")
            } catch (e: Council.Fail) { why.add(e.message ?: "المفتاح فشل") }
        }

        // 3) تطبيقات الذكاء (جيميناي / شات جي بي تي / كلود) والمصادر جوه السؤال
        if (es.isNotEmpty()) {
            if (!GemBridge.serviceOn(app)) {
                why.add("خدمة «ظل - إرسال الرسائل» مقفولة من إمكانية الوصول، فمش قادر أتحكم في تطبيقات الذكاء")
            } else for (t in es) {
                val now = System.currentTimeMillis()
                if ((limitedUntil[t.name] ?: 0L) > now) { why.add("${t.name} خلّص حد الاستخدام"); continue }
                try {
                    val body = if (web != null) Researcher.prompt(raw, web, 3200) else "السؤال: $raw"
                    val a = LearnGuard.clean(GemBridge.ask(app, MARK + "رد بالعامية المصرية بجملة أو اتنين قصار من غير رموز أو قوائم. " + body, t))
                    if (a.length < 3) throw RuntimeException("الرد فاضي")
                    lastGood = t.name
                    if (!Researcher.needsFresh(raw)) Know.of(app).addLearned(raw, a, GemBridge.srcOf(t))
                    return Res("حسب ${t.name}: $a")
                } catch (e: GemBridge.LimitReached) {
                    limitedUntil[t.name] = System.currentTimeMillis() + 30 * 60_000L
                    why.add("${t.name} خلّص حد الاستخدام المجاني")
                } catch (e: Exception) {
                    why.add("${t.name}: ${e.message ?: e.javaClass.simpleName}")
                    val d = GemBridge.dump
                    if (d.isNotBlank()) Learner.say("🔍 ${t.name}: اللي شفته في الشاشة:\n" + d.take(700))
                }
            }
        }
        return noAnswer(mind, raw, "ماقدرتش آخد رد (" + why.joinToString("، ") + ")")
    }

    private fun noAnswer(mind: Mind, raw: String, reason: String): Res {
        mind.awaitTeach(raw)
        return Res("ما قدرتش أجاوب على سؤالك لأن: $reason. وأنا مش عارف إجابته من عندي. تحب تجاوب انت وأنا أحفظها؟ قولها دلوقتي، أو قول بلاش")
    }
}
