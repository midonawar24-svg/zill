package app.zill

/**
 * فهم اللغة (كود Kotlin صافي، بيتجرب لوحده):
 *  - fold/tokens/stem: توحيد الكلمة وتفكيكها لجذر تقريبي
 *  - kind: نوع الجملة (سؤال/أمر/فضفضة/شكر/تحية/إخبار)
 *  - qtype + answerFits: نوع السؤال، وهل الرد من النوع اللي السؤال محتاجه
 *  - frame: استخراج الفعل والمفعول والوقت والشخص من الأمر، وإيه الناقص
 */
object Lang {
    enum class Kind { QUESTION, COMMAND, VENT, THANKS, GREETING, STATEMENT }
    enum class QType { DEF, TIME, PLACE, PERSON, REASON, HOW, NUMBER, CHOICE, YESNO, OTHER }
    class Frame(val verb: String, val obj: List<String>, val time: String?, val person: String?, val missing: List<String>)

    private val diac = Regex("[\\u064B-\\u0652\\u0640]")
    fun fold(s: String): String = diac.replace(s, "").lowercase()
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي')
        .replace('٠', '0').replace('١', '1').replace('٢', '2').replace('٣', '3').replace('٤', '4')
        .replace('٥', '5').replace('٦', '6').replace('٧', '7').replace('٨', '8').replace('٩', '9')

    private val splitter = Regex("[^\\u0621-\\u064Aa-z0-9]+")
    fun tokens(s: String): List<String> = fold(s).split(splitter).filter { it.isNotEmpty() }

    // ---------------- تفكيك الكلمة ----------------
    private val pre = listOf("وال", "بال", "فال", "كال", "لل", "ال", "هت", "حت", "بت", "هي", "حي", "بي", "هن", "بن", "و", "ف", "ب", "ل", "ه", "ح")
    private val suf = listOf("ونا", "وها", "تهم", "ني", "نا", "ها", "هم", "هن", "كم", "وا", "ين", "ون", "ات", "ان", "تي", "ه", "ك", "ي", "ت")

    fun stem(w0: String): String {
        var w = fold(w0)
        if (w.length <= 3 || w.any { it.isDigit() } || w.any { it in 'a'..'z' }) return w
        for (p in pre) if (w.startsWith(p) && w.length - p.length >= 3) { w = w.substring(p.length); break }
        for (s in suf) if (w.endsWith(s) && w.length - s.length >= 3) { w = w.substring(0, w.length - s.length); break }
        return w
    }

    private val stopStems = setOf(
        "ايه", "هو", "هي", "ازاي", "هل", "ده", "دي", "في", "من", "علي", "عن", "ولا", "او", "انا", "انت", "عايز", "عاوز", "كام",
        "امتي", "فين", "مين", "ليه", "يعني", "بتاع", "كان", "كانت", "لو", "لما", "اللي", "الي", "ان", "انه", "انها", "مش", "بس", "كل", "كمان", "قوي", "اوي"
    )

    /** كلمات المحتوى (جذور) من جملة */
    fun keys(s: String): List<String> = tokens(s).filter { it !in stopStems }.map { stem(it) }.filter { it.length >= 3 && it !in stopStems }

    fun related(a: String, b: String): Boolean =
        a == b || (a.length >= 4 && b.length >= 4 && (a.startsWith(b) || b.startsWith(a)))

    /** عدد جذور السؤال اللي ليها نظير في الرد */
    fun overlap(q: String, a: String): Int {
        val ak = keys(a)
        return keys(q).count { x -> ak.any { y -> related(x, y) } }
    }

    // ---------------- نوع السؤال ----------------
    private fun has(t: Set<String>, vararg w: String) = w.any { it in t }

    fun qtype(q: String): QType? {
        val toks = tokens(q)
        val t = toks.toSet()
        val f = toks.joinToString(" ")
        if (f.contains("ايه هو") || f.contains("ايه هي") || f.contains("يعني ايه") || f.contains("ايه معني") || f.contains("ما هو") || f.contains("ما هي") || f.contains("ايه ده") || f.contains("ايه دي")) return QType.DEF
        if ("ولا" in t && toks.size >= 4) return QType.CHOICE
        if (has(t, "امتي", "ميعاد", "موعد", "متي") || f.contains("الساعه كام") || f.contains("وقت ايه")) return QType.TIME
        if (has(t, "فين", "اين", "منين", "مكان")) return QType.PLACE
        if (has(t, "مين") || f.contains("من هو") || f.contains("من هي")) return QType.PERSON
        if (has(t, "ليه", "لماذا", "ليش", "سبب")) return QType.REASON
        if (has(t, "ازاي", "كيف", "طريقه")) return QType.HOW
        if (has(t, "كام", "كم", "عدد", "مسافه") || f.contains("قد ايه")) return QType.NUMBER
        // علامات السؤال المبهمة ("ممكن/تقدر/اي/ايه") بتتعدّ بس لو في أول الجملة، لأنها في وسط الكلام الطويل عادية
        val head = toks.take(3).toSet()
        val head2 = toks.take(2).toSet()
        if (has(t, "هل") || has(head, "ينفع", "ممكن", "بتعرف", "عندك", "تقدر", "ينفعش")) return QType.YESNO
        if (has(head, "ايه", "ماذا", "انهي", "اني") || has(head2, "اي") || q.contains("؟") || q.contains("?")) return QType.OTHER
        return null
    }

    private val timeWords = setOf("الصبح", "الضهر", "العصر", "المغرب", "العشا", "الليل", "بليل", "بالليل", "الفجر", "بكره", "النهارده", "امبارح", "ساعه", "ساعات", "يوم", "ايام", "شهر", "شهور", "سنه", "سنين", "اسبوع", "دقيقه", "دقايق", "بعد", "قبل", "الصيف", "الشتا", "رمضان", "العيد", "يناير", "فبراير", "مارس", "ابريل", "مايو", "يونيو", "يوليو", "اغسطس", "سبتمبر", "اكتوبر", "نوفمبر", "ديسمبر", "السبت", "الاحد", "الاتنين", "التلات", "الاربع", "الخميس", "الجمعه", "دلوقتي", "قريب", "بدري", "متاخر")
    private val numWords = setOf("واحد", "واحده", "اتنين", "تلات", "تلاته", "اربع", "اربعه", "خمس", "خمسه", "ست", "سته", "سبع", "سبعه", "تمان", "تمانيه", "تسع", "تسعه", "عشر", "عشره", "حداشر", "اتناشر", "عشرين", "تلاتين", "اربعين", "خمسين", "ستين", "سبعين", "تمانين", "تسعين", "ميه", "مايه", "مئه", "الف", "الاف", "مليون", "نص", "نصف", "ربع", "تلت", "اتنين")
    private val placeWords = setOf("في", "عند", "جنب", "قدام", "ورا", "فوق", "تحت", "جوه", "بره", "مدينه", "مكان", "بلد", "شارع", "محافظه", "منطقه", "بيت", "مصر", "علي")
    private val reasonWords = setOf("علشان", "عشان", "لان", "لانه", "لانها", "بسبب", "سبب", "نتيجه", "لكي", "لاجل", "كده", "عشانه")
    private val yesNoWords = setOf("ايوه", "ايوا", "اه", "ايه", "لا", "اكيد", "طبعا", "ممكن", "مش", "ينفع", "ينفعش", "صح", "غلط", "فعلا", "تقريبا", "اعتقد", "غالبا", "يعتمد", "طبيعي", "مفيش", "فيه", "بيتعمل", "بتعمل", "بتقدر", "اقدر", "اقدر", "اكيد", "ايوة", "مظبوط")
    private val defWords = setOf("هو", "هي", "ده", "دي", "عباره", "بيكون", "بيبقي", "زي", "اسم", "نوع", "معناه", "يعني", "بتاع", "بتاعه", "اللي", "الي", "حاجه", "نظام", "تطبيق", "طريقه", "تمرين", "مستحضر", "شركه", "اداه", "برنامج")

    /** هل الرد من النوع اللي السؤال محتاجه؟ (متساهل: بيرفض بس لما النوع واضح إنه غلط) */
    fun answerFits(q: String, a: String): Boolean {
        val type = qtype(q) ?: return true
        val at = tokens(a)
        val aset = at.toSet()
        val hasDigit = at.any { tk -> tk.any { it.isDigit() } }
        return when (type) {
            QType.TIME -> hasDigit || aset.any { it in timeWords }
            QType.NUMBER -> hasDigit || aset.any { it in numWords }
            QType.PLACE -> aset.any { it in placeWords }
            QType.REASON -> aset.any { it in reasonWords } || at.size >= 8
            QType.YESNO -> aset.any { it in yesNoWords }
            QType.DEF -> aset.any { it in defWords } || at.size >= 8
            QType.CHOICE -> {
                val parts = tokens(q).joinToString(" ").split(" ولا ")
                val ak = keys(a)
                parts.any { p -> keys(p).any { x -> ak.any { y -> related(x, y) } } }
            }
            else -> true
        }
    }

    // ---------------- نوع الجملة ----------------
    private val greet = setOf("ازيك", "اهلا", "هاي", "مرحبا", "السلام", "صباح", "مساء", "ازيكم", "هلا", "سلام")
    private val thanks = setOf("شكرا", "تسلم", "متشكر", "ميرسي", "تسلمي", "مشكور", "جزاك")
    private val feel = setOf("زهقان", "تعبان", "مضغوط", "حزين", "زعلان", "خايف", "قلقان", "فرحان", "مبسوط", "وحيد", "لوحدي", "مخنوق", "مليت", "ملل", "متضايق", "مرهق", "نعسان", "جعان", "متوتر", "مكتئب", "فرحانه", "تعبانه", "زعلانه", "خايفه")
    private val imperative = setOf(
        "افتح", "اقفل", "شغل", "شغللي", "وقف", "اتصل", "كلم", "كلمني", "ابعت", "ابعتلي", "ارسل", "هات", "هاتلي", "قول", "قولي", "اعمل", "اعملي", "ظبط", "ظبطلي",
        "ارفع", "وطي", "دور", "دورلي", "ابحث", "سجل", "اكتب", "اكتبلي", "اقرا", "افتكر", "فكرني", "ذكرني", "روح", "حط", "اطفي", "نور", "زود", "قلل",
        "اختار", "اختارلي", "احسب", "علمني", "فهمني", "اشرحلي", "ساعدني", "جيبلي", "جيب", "خلي", "خليك", "سكت", "اسكت", "كمل", "وقف", "ارجع", "امسح", "احذف", "صور", "غير", "غيرلي"
    )
    private val polite = setOf("ممكن", "لو", "سمحت", "يلا", "طب", "بقي", "ياظل", "ظل", "يا", "بالله", "عليك", "تقدر", "ينفع",
        "ماشي", "تمام", "اوكي", "اوك", "طيب", "حاضر", "صاحبي", "معلم", "باشا", "عم", "غالي", "حبيبي", "برنس", "كبير", "انا", "بس")
    private val desire = setOf("عايز", "عاوز", "نفسي", "محتاج", "عايزك", "عاوزك", "عايزه", "عاوزه")

    /** "تفتحلي" -> افتح */
    private fun politeVerb(t: String): Boolean {
        val b = t.removePrefix("ت")
        val cands = listOf(b, "ا" + b)
        for (c in cands) {
            if (c in imperative) return true
            for (sf in listOf("لي", "ني", "ها", "ه")) if (c.endsWith(sf) && c.removeSuffix(sf) in imperative) return true
        }
        return false
    }

    fun kind(s: String): Kind {
        val toks = tokens(s)
        if (toks.isEmpty()) return Kind.STATEMENT
        val first = toks.firstOrNull { it !in polite } ?: toks[0]
        if (toks.any { it in thanks }) return Kind.THANKS
        // "لو ..." شرط مش أمر (إلا "لو سمحت")
        val li = toks.take(3).indexOf("لو")
        if (li >= 0 && toks.getOrNull(li + 1) != "سمحت") return Kind.STATEMENT
        if (polite.contains(toks[0]) && toks[0] in setOf("ممكن", "تقدر", "ينفع", "لو", "هتقدر") && toks.drop(1).take(2).any { politeVerb(it) }) return Kind.COMMAND
        if (qtype(s) != null && first !in imperative) return Kind.QUESTION
        if (first in imperative) return Kind.COMMAND
        if (toks.size <= 4 && toks.any { it in greet }) return Kind.GREETING
        if (toks.any { it in feel }) return Kind.VENT
        if (first in desire) return Kind.COMMAND
        return Kind.STATEMENT
    }

    /** كلام طويل (فيه 7 كلمات محتوى أو أكتر): مشروع أو شرح، مش جملة حوار */
    fun isLong(s: String): Boolean = keys(s).size >= 7

    // ---------------- استخراج خانات الأمر ----------------
    private val needsObj = setOf("افتح", "اقفل", "شغل", "شغللي", "وقف", "اتصل", "كلم", "كلمني", "ابعت", "ابعتلي", "ارسل", "دور", "دورلي", "ابحث", "اكتب", "اكتبلي", "اقرا", "ذكرني", "فكرني", "افتكر", "سجل", "اطفي", "امسح", "احذف")
    private val needsPerson = setOf("اتصل", "كلم", "كلمني", "ابعت", "ابعتلي", "ارسل")
    private val needsTime = setOf("ذكرني", "فكرني")
    private val timeMarkers = setOf("بكره", "النهارده", "الصبح", "بالليل", "بليل", "بعد", "قبل", "الساعه", "ساعه", "كمان", "الضهر", "العصر", "المغرب", "الفجر")

    fun frame(s: String): Frame? {
        val toks = tokens(s)
        val vi = toks.indexOfFirst { it in imperative }
        val ci = if (vi >= 0) vi else toks.indexOfFirst { it == "عايز" || it == "عاوز" || it == "نفسي" }
        if (ci < 0) return null
        val verb = toks[ci]
        val rest = toks.drop(ci + 1)
        // الوقت: من أول علامة وقت لحد الآخر
        val ti = rest.indexOfFirst { it in timeMarkers }
        val time = if (ti >= 0) rest.drop(ti).joinToString(" ") else null
        val body = if (ti >= 0) rest.take(ti) else rest
        // الشخص: بعد "لـ/مع/ل" أو لو الفعل بتاع اتصال
        var person: String? = null
        val pi = body.indexOfFirst { it == "مع" || it == "ل" || ((it.startsWith("ل") || it.startsWith("ب")) && it.length >= 4 && it.length <= 7 && verb in needsPerson) }
        val obj = ArrayList<String>(body)
        if (pi >= 0) {
            person = if (body[pi] == "مع" || body[pi] == "ل") body.getOrNull(pi + 1) else body[pi].drop(1)
            obj.clear(); obj.addAll(body.take(pi))
        } else if (verb in needsPerson && body.isNotEmpty()) {
            person = body.joinToString(" "); obj.clear()
        }
        val missing = ArrayList<String>()
        if (verb in needsPerson) { if (person.isNullOrBlank()) missing.add("الشخص") }
        else if (verb in needsObj && obj.isEmpty()) missing.add("المطلوب")
        if (verb in needsTime && time == null) missing.add("الوقت")
        return Frame(verb, obj, time, person, missing)
    }
}
