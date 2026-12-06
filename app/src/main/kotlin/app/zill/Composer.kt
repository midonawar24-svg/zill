package app.zill

import kotlin.random.Random

/**
 * مؤلّف الردود (كود Kotlin صافي): بيألّف ردود طبيعية للجمل اللي ظل مالوش رد جاهز عليها.
 * بيعتمد على نوع الجملة (Lang.kind) ونوع السؤال، وبيردّد كلامك بصيغة المخاطب ("انا زهقان" -> "انت زهقان؟")،
 * وبيلخّص الكلام الطويل، وبيختار لما تسأله "ده ولا ده".
 */
class Composer(private val rnd: Random = Random.Default) {
    class Out(val text: String, val offerTeach: Boolean = false)

    private val recent = ArrayDeque<String>()

    private fun pick(list: List<String>): String {
        val fresh = list.filter { it !in recent }.ifEmpty { list }
        val r = fresh[rnd.nextInt(fresh.size)]
        recent.addLast(r)
        while (recent.size > 8) recent.removeFirst()
        return r
    }

    // ---------- قلب الضمائر ----------
    private val direct = mapOf(
        "انا" to "انت", "اسمي" to "اسمك", "عندي" to "عندك", "ليا" to "ليك", "عليا" to "عليك", "معايا" to "معاك", "بتاعي" to "بتاعك",
        "نفسي" to "نفسك", "اني" to "انك", "اخويا" to "اخوك", "اختي" to "اختك", "ماما" to "ماما", "حياتي" to "حياتك",
        "موبايلي" to "موبايلك", "تليفوني" to "تليفونك", "شغلي" to "شغلك", "بيتي" to "بيتك", "مني" to "منك", "عني" to "عنك",
        "فيا" to "فيك", "ايدي" to "ايدك", "راسي" to "راسك", "قلبي" to "قلبك", "دماغي" to "دماغك", "صاحبي" to "صاحبك"
    )
    private val verbStems = setOf("روح", "عمل", "سافر", "نام", "شتغل", "قابل", "شتري", "ذاكر", "كلم", "نزل", "قول", "شوف", "سمع", "عرف",
        "قدر", "حاول", "قعد", "صحي", "لعب", "جرب", "حب", "حس", "فكر", "سيب", "شرب", "تعلم", "طلع", "رجع", "كتب", "قرا", "دخل", "خرج", "اتصل")

    fun flip(tokens: List<String>): List<String> = tokens.map { t ->
        direct[t]
            ?: when {
                t.startsWith("ب") && t.drop(1) in verbStems -> "بت" + t.drop(1)
                t.startsWith("ه") && t.drop(1) in verbStems -> "هت" + t.drop(1)
                t.startsWith("ا") && t.drop(1) in verbStems -> "ت" + t.drop(1)
                t == "اكل" -> "تاكل"; t == "باكل" -> "بتاكل"; t == "هاكل" -> "هتاكل"; t == "اخد" -> "تاخد"; t == "هاخد" -> "هتاخد"
                t.length > 4 && t.endsWith("ني") -> t.dropLast(2) + "ك"
                else -> t
            }
    }

    private val fillerWords = setOf("حاجه", "حاجات", "كده", "ممكن", "يعني", "هيكون", "بيكون", "عايزك", "عايزه", "عاوزه", "مثلا", "المثال", "سبيل", "كمان", "برضه", "بتاعي", "بتاعه", "اللي", "عشان", "علشان", "تمام", "ماشي", "طيب", "يلا", "بقي", "تعمل", "تعملي", "نعمل", "اعمل", "نشوف", "نخلي", "تخلي", "تكون", "يكون", "هنبدا", "ابدا", "تشوف", "تقدر", "نقدر", "صاحبي", "معلم", "باشا", "احنا", "هنعوز", "معني", "كلمه", "معنى", "الليله", "كلها", "كله", "اللي", "بتاعي", "تاني", "يبقي", "يستطيع", "يعمل", "اعمله", "تجيش", "بيغلط", "ابحث", "فطبيعي", "الاصطناعي")
    private val verbLike = Regex("^[ينتا][\\u0621-\\u064A]{4,}$")

    /** كلمات الموضوع: محتوى (مش حروف ولا أفعال مساعدة)، بترتيب ظهورها */
    fun topics(text: String, max: Int = 4): List<String> {
        val ranked = ArrayList<Pair<Int, String>>()
        val seenStems = ArrayList<String>()
        for (t0 in Lang.tokens(text)) {
            if (t0.any { it in 'a'..'z' || it.isDigit() }) continue
            val t = if (t0.startsWith("و") && t0.length > 5) t0.drop(1) else t0
            if (t.length < 4 || t in fillerWords || Lang.keys(t).isEmpty()) continue
            val st = t.removePrefix("ال")
            if (st.length < 4 || seenStems.any { Lang.related(it, st) }) continue
            seenStems.add(st)
            // الأسماء ("ال..." أو مش شكل فعل) أولى من الأفعال
            val rank = if (t.startsWith("ال")) 0 else if (verbLike.matches(t)) 2 else 1
            ranked.add(Pair(rank, t))
        }
        return ranked.sortedBy { it.first }.take(max).map { it.second }
    }

    private fun options(text: String): Pair<String, String>? {
        val toks = Lang.tokens(text)
        val i = toks.indexOf("ولا")
        if (i <= 0 || i >= toks.size - 1) return null
        val left = toks.subList(maxOf(0, i - 1), i).joinToString(" ")
        val right = toks.subList(i + 1, minOf(toks.size, i + 2)).joinToString(" ")
        return Pair(left, right)
    }

    /** الرد الأساسي. n = اسمك أو "صاحبي" */
    fun compose(text: String, n: String): Out {
        val toks = Lang.tokens(text)
        val kind = Lang.kind(text)
        val qt = Lang.qtype(text)
        val tp = topics(text, 3)
        val topic = tp.joinToString(" ")

        if (Lang.isLong(text)) {
            val t4 = topics(text, 4)
            if (t4.size >= 2) {
                val list = t4.joinToString("، ") { "«$it»" }
                return Out(pick(listOf(
                    "سمعتك يا $n، وماسك منها: $list. تحب نبدأ بأنهي واحدة؟",
                    "فهمت إن الموضوع حوالين $list. قولي أبدأ بإيه الأول وأنا معاك",
                    "الكلام كبير شوية، لكن لقطت $list. اختار حاجة واحدة وكمّل عليها"
                )))
            }
            return Out("كلامك طويل عليا يا $n، قولي الأهم في جملة أو اتنين")
        }

        if (qt == Lang.QType.CHOICE) {
            val o = options(text)
            if (o != null) {
                val c = if (rnd.nextBoolean()) o.first else o.second
                return Out(pick(listOf("أنا مع «$c» يا $n", "هاخد «$c»، حاسس إنه أنسب", "لو ليا رأي: «$c»")))
            }
        }

        if (qt != null && kind == Lang.Kind.QUESTION) {
            val about = if (topic.isNotEmpty()) " في «$topic»" else ""
            val t = when (qt) {
                Lang.QType.DEF -> listOf("لسه ما اتعلمتش معنى «$topic» بالظبط", "مش متأكد من تعريف «$topic»، مش عايز أقولك كلام غلط")
                Lang.QType.TIME -> listOf("معنديش معلومة عن الميعاد ده$about", "مش عارف الميعاد بالظبط$about")
                Lang.QType.PLACE -> listOf("مش عارف المكان بالظبط$about", "معنديش المكان ده$about")
                Lang.QType.PERSON -> listOf("مش عارف مين بالظبط$about", "معنديش اسم ليه$about")
                Lang.QType.REASON -> listOf("مش عارف السبب$about، ومش هألف", "السبب مش واضح عندي$about")
                Lang.QType.HOW -> listOf("لسه ما اتعلمتش الطريقة$about", "مش عارف الطريقة الصح$about")
                Lang.QType.NUMBER -> listOf("معنديش رقم أكيد$about", "مش عارف الرقم بالظبط$about")
                Lang.QType.YESNO -> listOf("مش قادر أقولك أيوه ولا لأ في ده", "مش متأكد، ومش عايز أجاوب غلط")
                else -> listOf("ده سؤال مش عندي إجابته دلوقتي", "لسه ما اتعلمتش ده")
            }
            return Out(pick(t) + "، بس تقدر تعلمني الإجابة أو أسأل الذكاء الأونلاين لو متاح.", true)
        }

        val echo = flip(toks.filter { it !in setOf("طب", "يعني", "بقي", "اصل", "ده") }).take(9).joinToString(" ")

        return when (kind) {
            Lang.Kind.VENT -> Out(pick(listOf(
                "$echo؟ معلش يا $n، ده بيحصل. إيه اللي مضايقك أكتر؟",
                "حاسس بيك يا $n. احكيلي إيه اللي حصل؟",
                "$echo... أنا سامعك، كمل",
                "ربنا يعدّيها على خير. إيه اللي وصّلك للإحساس ده؟"
            )))
            Lang.Kind.COMMAND -> {
                val f = Lang.frame(text)
                if (f != null && f.verb in setOf("كمل", "كمان", "اكمل", "ابدا")) return Out(pick(listOf("ماشي يا $n، نكمل في إيه بالظبط؟", "تمام، كمّل من فين؟")))
                val what = if (f == null) "ده"
                    else if (f.verb in setOf("عايز", "عاوز", "نفسي", "محتاج", "عايزك", "عاوزك", "عايزه", "عاوزه")) f.obj.joinToString(" ").ifBlank { "ده" }
                    else (f.verb + " " + f.obj.joinToString(" ")).trim()
                Out(pick(listOf(
                    "حاضر يا $n، بس لسه مش بعرف أنفّذ «$what» لوحدي. تحب تعلمني ازاي؟",
                    "فهمت إنك عايز «$what»، لكن ده برا اللي اتعلمته لحد دلوقتي",
                    "الطلب ده لسه مش عندي. قولي إزاي أنفذه وأنا أحفظه"
                )), true)
            }
            Lang.Kind.THANKS -> Out(pick(listOf("العفو يا $n", "ولا يهمك")))
            Lang.Kind.GREETING -> Out(pick(listOf("أهلاً يا $n، نورتني", "يا أهلاً، تحت أمرك")))
            else -> {
                if (toks.size < 3 || toks[0] in setOf("لو", "اللي", "اذا")) Out(pick(listOf("كمّل يا $n، سامعك", "مممم، وبعدين؟")))
                else Out(pick(listOf(
                    "$echo... كمّل يا $n",
                    "فهمت. $echo. وانت حاسس بإيه تجاه ده؟",
                    "أيوه، $echo. احكيلي أكتر يا $n",
                    "ممم، $echo؟ ده يهمني أعرفه",
                    "يعني $echo... وبعدين؟"
                )))
            }
        }
    }
}
