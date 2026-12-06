package app.zill

/**
 * حارس التعلّم: كود Kotlin صافي (من غير أندرويد) علشان يتجرّب لوحده.
 * وظيفته: ينضّف الرد اللي جاي من جيميناي/شات جي بي تي، ويرفض اللي مش لازم يتحفظ.
 */
object LearnGuard {
    const val MAX = 230

    private val bidi = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val markdown = Regex("[*#`_>•]")
    private val ws = Regex("\\s+")
    private val sentenceEnd = Regex("(?<=[.!؟?!])\\s+")
    private val lead = Regex("^(بص|اسمع|شوف|بصراحه|بصراحة)?\\s*يا\\s+(صاحبي|صديقي|باشا|معلم|عم|غالي|حبيبي)\\s*[،,:!.]?\\s*")

    /** جمل بتيجي من التطبيق نفسه مش من الإجابة */
    private val boiler = listOf(
        "نموذج ذكاء", "قد ينتج عنه", "قد يخطئ", "يتم توفير هذه", "can make mistakes", "language model",
        "اللينك", "الرابط", "تحت في آخر", "هتلاقي اللينك", "اضغط هنا"
    )

    fun isBoilerplate(s: String): Boolean {
        val t = bidi.replace(s, "").lowercase()
        return boiler.any { t.contains(it) }
    }

    /** بينضّف الرد: بيشيل الرموز والتنبيهات، ويقطع عند نهاية جملة كاملة. لو مفيش جملة كاملة بيرجّع "" */
    fun clean(raw: String): String {
        var s = bidi.replace(raw, " ")
        s = markdown.replace(s, "")
        s = ws.replace(s, " ").trim().trim('"', '“', '”')
        val sentences = sentenceEnd.split(s).map { it.trim() }.filter { it.isNotEmpty() && !isBoilerplate(it) }
        val out = StringBuilder()
        for ((i, sen) in sentences.withIndex()) {
            val last = i == sentences.lastIndex
            val complete = sen.last() in ".!؟?!" || (!last)
            if (!complete) break                       // جملة مقطوعة في الآخر: نتجاهلها
            if (out.length + sen.length + 1 > MAX) break
            if (out.isNotEmpty()) out.append(' ')
            out.append(sen)
        }
        var r = out.toString().trim()
        if (r.isEmpty() && sentences.isNotEmpty()) {
            // جملة واحدة طويلة: اقطعها عند آخر فاصلة قبل الحد
            val s0 = sentences[0]
            if (s0.length > MAX) {
                val cut = s0.take(MAX).lastIndexOf('،')
                if (cut > 40) r = s0.take(cut).trim() + "."
            }
        }
        r = lead.replace(r, "").trim()
        return r
    }

    private val sensitiveQ = listOf(
        "ثدي", "صدر", "جنس", "سكس", "نيك", "عضو", "حيض", "دوره شهريه", "دورة شهرية", "مهبل", "قضيب", "اباحي", "إباحي", "porn", "sex"
    )
    private val medicalQ = listOf("مضر", "اضرار", "أضرار", "ضغط", "سكر", "حمل", "علاج", "دواء", "دوا ", "مرض", "اعراض", "أعراض", "جرعه", "جرعة", "تحليل", "اسباب", "أسباب")
    private val perishableQ = listOf(
        "دلوقتي", "النهارده", "النهاردة", "امبارح", "بكره", "بكرة", "الساعه", "الساعة", "سعر", "اسعار", "أسعار",
        "اخبار", "أخبار", "الطقس", "نتيجه", "نتيجة", "اسمي"
    )
    private val refuse = listOf("مش متأكد", "معنديش", "ماعنديش", "مقدرش", "مش قادر اساعد", "ما اقدر")

    private val arabic = Regex("[\\u0600-\\u06FF]")
    private val latinWord = Regex("[A-Za-z]{3,}")
    private val digits = Regex("[0-9٠-٩]+")

    private val diac = Regex("[\\u064B-\\u0652\\u0640]")
    private fun fold(s: String): String = diac.replace(s, "").lowercase()
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي')
    private val stop = setOf("ايه", "هو", "هي", "ازاي", "هل", "ده", "دي", "في", "من", "علي", "عن", "ولا", "او", "انا", "انت", "عايز", "عاوز", "كام", "امتي", "فين", "مين", "ليه", "يعني", "بتاع")
    private fun keys(s: String): List<String> =
        fold(s).split(Regex("[^\\u0621-\\u064Aa-z0-9]+")).map { it.removePrefix("ال") }.filter { it.length >= 3 && it !in stop }

    /** لازم الرد يشارك السؤال في كلمة على الأقل، وإلا غالبا ده رد على سؤال تاني (نص قديم على الشاشة) */
    fun relevant(q: String, a: String): Boolean = Lang.keys(q).isEmpty().not() && Lang.overlap(q, a) > 0

    /** بيرجّع سبب الرفض، أو null لو الإجابة تتحفظ */
    fun reject(q: String, a0: String): String? {
        val a = diac.replace(a0, "")
        val ql = fold(q)
        if (arabic.findAll(q).count() < 3) return "السؤال مش عربي"
        if (sensitiveQ.any { ql.contains(fold(it)) }) return "سؤال حساس"
        if (medicalQ.any { ql.contains(fold(it)) }) return "سؤال طبي"
        if (perishableQ.any { ql.contains(fold(it)) }) return "بيتغير مع الوقت"
        if (!relevant(q, a)) return "الرد مش على السؤال"
        if (!Lang.answerFits(q, a)) return "الرد مش من نوع السؤال"
        if (a.length < 12) return "الرد قصير"
        if (a.length > MAX + 20) return "الرد طويل"
        if (a.last() !in ".!؟?!") return "الرد مقطوع"
        if (isBoilerplate(a)) return "فيه كلام التطبيق"
        if (Regex("(?i)gemini|chatgpt|openai|جيميناي|جي بي تي").containsMatchIn(a)) return "بيتكلم عن نفسه كذكاء"
        if (a.contains("؟")) return "بيسأل بدل ما يجاوب"
        if (Regex("^\\s*(قولي|قول لي|احكيلي|اكتبلي|جاوبني)").containsMatchIn(a)) return "بيطلب من المستخدم"
        if (a.contains("قولي") && (a.contains("تقصد") || a.contains("قصدك"))) return "بيسأل بدل ما يجاوب"
        if (refuse.any { a.contains(it) }) return "اعتذار"
        if (a.lowercase().contains("apk") || a.contains("obb")) return "تحميل من برا"
        if (Regex("20[2-9][0-9]").containsMatchIn(a)) return "بيتغير مع الوقت"
        if (latinWord.findAll(a).count() > 2) return "إنجليزي كتير"
        return null
    }

    /** الأرقام في السؤالين لازم تتطابق (دريم ليج 2018 غير 2026) */
    fun sameNumbers(a: String, b: String): Boolean =
        digits.findAll(a).map { it.value }.toSet() == digits.findAll(b).map { it.value }.toSet()
}
