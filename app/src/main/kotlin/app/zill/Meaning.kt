package app.zill

/**
 * فهم المعنى المنظّم (كود Kotlin صافي، بيتجرب لوحده).
 * بيحلّل الجملة لـ (مين، عمل إيه، إيه/لمين، امتى، فين، نفي)، بيخزّنها كحقيقة،
 * بيجاوب على أسئلتك من اللي قلته، بيحل الضمائر (هي/هو)، بيسأل عن الخانة الناقصة، وبينتبه لو غيّرت معلومة.
 * ده فهم لمعنى الجمل البسيطة اللي بتقولها، مش فهم عام للغة.
 */
class Meaning(
    private val load: () -> String,
    private val save: (String) -> Unit,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    class Fact(val s: String, val v: String, var o: String, var time: String, var place: String, val neg: Boolean, val clause: String, val ts: Long)

    private class VInfo(val stem: String, val person: Int, val neg: Boolean)
    private class Parsed(val s: String, val v: String, val o: String, val time: String, val place: String, val neg: Boolean, val clause: String, val subjectGiven: Boolean)

    private val composer = Composer()
    private val facts = ArrayList<Fact>()
    private val focus = ArrayList<String>()           // آخر كيانات اتذكرت (الأحدث أولاً)
    private var awaiting: Pair<Fact, String>? = null  // خانة سألنا عنها: "time" أو "place"
    private var awaitingAt = 0L

    init { loadAll() }

    // ---------------- التخزين ----------------
    private fun loadAll() {
        facts.clear()
        for (rec in load().split("\u0002")) {
            val p = rec.split("\u0001")
            if (p.size == 8) facts.add(Fact(p[0], p[1], p[2], p[3], p[4], p[5] == "1", p[6], p[7].toLongOrNull() ?: 0L))
        }
    }

    private fun persist() {
        while (facts.size > 400) facts.removeAt(0)
        save(facts.joinToString("\u0002") { listOf(it.s, it.v, it.o, it.time, it.place, if (it.neg) "1" else "0", it.clause, it.ts.toString()).joinToString("\u0001") })
    }

    fun count() = facts.size
    fun forgetAll() { facts.clear(); focus.clear(); awaiting = null; persist() }

    // ---------------- المعجم ----------------
    private val verbs = setOf(
        "عمل", "اكل", "شرب", "روح", "راح", "جه", "جيت", "سافر", "نام", "شتغل", "اشتغل", "قابل", "شتري", "اشتري", "ذاكر", "كلم", "نزل", "قول", "قال",
        "شوف", "شاف", "سمع", "عرف", "قدر", "حاول", "قعد", "صحي", "لعب", "جرب", "حب", "حس", "فكر", "سيب", "تعلم", "طلع", "رجع", "كتب", "قرا", "دخل",
        "خرج", "اتصل", "بعت", "خد", "اخد", "جاب", "جيب", "دفع", "كسب", "خسر", "نسي", "طبخ", "غسل", "نضف", "ركن", "سوق", "وصل", "مشي", "جري", "ضحك",
        "عيط", "زعل", "خاف", "مات", "اتجوز", "سكن", "عاش", "درس", "نجح", "سقط", "فتح", "قفل", "شغل", "وقف", "بدا", "خلص", "كمل", "غير", "صلح", "كسر",
        "زار", "لاقي", "لقي", "وقع", "رمي", "مسك", "حط", "رفع", "ركب", "طير", "سبح", "رسم", "غني", "ادي", "تعب", "مرض", "اتخرج", "اتعلم", "اتفرج",
        "عزم", "جاب", "باع", "بني", "هدم", "حجز", "لبس", "قلع", "استلم", "سلم", "فطر", "اتغدي", "اتعشي", "تغدي", "تعشي"
    )
    /** جذور الأفعال المجوّفة في الماضي: رحت -> روح */
    private val alias = mapOf("رح" to "روح", "نم" to "نام", "قل" to "قول", "شف" to "شوف", "جب" to "جاب", "كل" to "اكل", "عد" to "رجع", "ست" to "سافر")
    private fun vmatch(a: String, b: String) = a == b || (a in moveVerbs && b in moveVerbs)
    private val moveVerbs = setOf("روح", "راح", "سافر", "نزل", "طلع", "دخل", "رجع", "وصل", "جه", "جيت", "خرج", "مشي")
    private val functional = setOf("سكن", "اسم", "عاش", "اشتغل", "شتغل", "اتجوز")
    private val timeWords = setOf("امبارح", "النهارده", "بكره", "الصبح", "الضهر", "العصر", "المغرب", "بليل", "بالليل", "الليله", "دلوقتي", "اسبوع", "الاسبوع", "الشهر", "السنه", "قبل", "بعد", "الجمعه", "السبت", "الاحد", "الاتنين", "التلات", "الاربع", "الخميس", "كل", "يوم", "اول", "امبارحه", "بدري", "متاخر")
    private val placePrep = setOf("في", "جوه", "عند", "جنب", "فوق", "تحت", "قدام", "ورا")
    private val fillers = setOf("طب", "يعني", "بقي", "اصل", "ده", "دي", "ان", "انه", "انها", "و", "ف", "يا", "ظل", "ماشي", "تمام", "طيب", "بس", "كمان", "اللي", "برضه", "قلتلك", "تعرف", "عارف")
    private val stopObj = setOf("من", "علي", "عن", "مع", "ل", "الي", "بـ", "ب")
    private val pronouns = setOf("هو", "هي", "هما", "هم")

    private fun nz(t: String) = t.removePrefix("ال")
    private fun same(a: String, b: String): Boolean {
        val x = nz(a); val y = nz(b)
        return x == y || Lang.related(Lang.stem(x), Lang.stem(y)) || (x.length >= 4 && y.length >= 4 && (x.startsWith(y) || y.startsWith(x)))
    }

    // ---------------- تحليل الفعل ----------------
    private fun analyze(t0: String): VInfo? {
        var t = t0
        var neg = false
        if (t.length >= 4 && t.endsWith("ش")) { t = t.dropLast(1); neg = true }
        if (neg && t.length > 4 && t.startsWith("ما")) t = t.drop(2) else if (neg && t.length > 4 && t.startsWith("م")) t = t.drop(1)
        if (t in verbs) return VInfo(t, 3, neg)
        if (t.length >= 3 && t.endsWith("ت")) {                                                 // رحت / عملت / اشترت (المتكلم أو هي)
            val b = t.dropLast(1)
            val st = if (b in verbs) b else if (b + "ي" in verbs) b + "ي" else alias[b]
            if (st != null) return VInfo(st, 0, neg)
        }
        if (t.endsWith("وا") && t.dropLast(2) in verbs) return VInfo(t.dropLast(2), 3, neg)
        if (t.endsWith("نا") && t.dropLast(2) in verbs) return VInfo(t.dropLast(2), 1, neg)
        for (p in listOf("بي", "هي", "حي", "بت", "هت", "حت", "بن", "هن", "حن")) {
            if (t.startsWith(p)) {
                var r = t.drop(p.length)
                if (r.endsWith("وا") || r.endsWith("ين")) r = r.dropLast(2)
                if (r in verbs) return VInfo(r, if (p[1] == 'ن') 1 else if (p[1] == 'ت') 2 else 3, neg)
            }
        }
        for (p in listOf("ب", "ه", "ح")) {
            if (t.startsWith(p) && t.length > 3) {
                val r = t.drop(1)
                if (r in verbs) return VInfo(r, 1, neg)
            }
        }
        return null
    }

    private fun speaker() = "انا"

    private fun resolve(subj: String): String =
        if (subj in pronouns) (focus.firstOrNull() ?: subj) else subj

    // ---------------- التحليل ----------------
    private fun parse(raw: String, wh: Set<String> = emptySet()): Parsed? {
        val toks0 = Lang.tokens(raw).filter { it !in fillers && it !in wh }
        if (toks0.isEmpty() || toks0.size > 12) return null
        // وقت
        val time = ArrayList<String>()
        val toks = ArrayList<String>()
        for (t in toks0) if (t in timeWords) time.add(t) else toks.add(t)
        val clause = Lang.tokens(raw).filter { it !in setOf("طب", "يعني", "بقي", "اصل") && it !in wh }.joinToString(" ")

        // اسم: "اسمي كريم" / "اخويا اسمه احمد" / "اسم اخويا ايه"
        val ni = toks.indexOfFirst { it == "اسمي" || it == "اسمه" || it == "اسمها" || it == "اسم" }
        if (ni >= 0) {
            val before = toks.take(ni)
            val after = toks.drop(ni + 1)
            return when (toks[ni]) {
                "اسمي" -> Parsed(speaker(), "اسم", after.joinToString(" "), "", "", false, clause, true)
                "اسم" -> Parsed(resolve(after.firstOrNull() ?: speaker()), "اسم", after.drop(1).joinToString(" "), "", "", false, clause, true)
                else -> Parsed(resolve(before.lastOrNull() ?: focus.firstOrNull() ?: return null), "اسم", after.joinToString(" "), "", "", false, clause, before.isNotEmpty())
            }
        }
        // فعل
        var vi = -1; var info: VInfo? = null
        for ((i, t) in toks.withIndex()) { val a = analyze(t); if (a != null) { vi = i; info = a; break } }
        if (info == null) {
            // "العربيه فين": اسم بس (للأسئلة)
            return if (wh.isNotEmpty() && toks.isNotEmpty()) Parsed(resolve(toks.joinToString(" ")), "", "", time.joinToString(" "), "", false, clause, true) else null
        }
        val before = toks.take(vi)
        var subj = before.filter { it !in placePrep && it != "ما" && it != "مش" }.takeLast(3).joinToString(" ")
        val given = subj.isNotBlank()
        if (subj.isBlank()) subj = when (info.person) { 1, 0 -> speaker(); 2 -> "انت"; else -> if (wh.isNotEmpty()) "" else (focus.firstOrNull() ?: return null) }
        else if (info.person == 0 && subj == "انا") subj = speaker()
        val rawSubj = subj
        subj = resolve(subj)
        val clauseFull = if (!given) (subj + " " + clause).trim() else if (rawSubj != subj) clause.split(" ").joinToString(" ") { if (it == rawSubj) subj else it } else clause
        // المفعول والمكان
        val after = toks.drop(vi + 1)
        var place = ""
        val objs = ArrayList<String>()
        var i = 0
        while (i < after.size) {
            val t = after[i]
            if (t in placePrep && i + 1 < after.size) { place = after.drop(i + 1).take(2).joinToString(" "); break }
            if (t !in stopObj && t !in setOf("مش", "ما")) objs.add(t)
            i++
        }
        var obj = objs.take(3).joinToString(" ")
        if (info.stem in moveVerbs && place.isEmpty() && obj.isNotEmpty()) { place = obj; obj = "" }
        return Parsed(subj, info.stem, obj, time.joinToString(" "), place, info.neg || toks.contains("مش"), clauseFull, given)
    }

    private fun remember(p: Parsed): Fact {
        val f = Fact(p.s, p.v, p.o, p.time, p.place, p.neg, p.clause, clock())
        facts.add(f)
        focus.remove(p.s); focus.add(0, p.s)
        if (p.o.isNotEmpty()) { focus.remove(p.o); focus.add(1.coerceAtMost(focus.size), p.o) }
        while (focus.size > 6) focus.removeAt(focus.size - 1)
        persist()
        return f
    }

    private fun say(f: Fact): String {
        val fl = composer.flip(f.clause.split(" ").filter { it.isNotEmpty() })
        return (if (fl.firstOrNull() == "انت") listOf("إنك") + fl.drop(1) else fl).joinToString(" ")
    }

    // ---------------- 1) ملء الخانة الناقصة ----------------
    fun fillPending(raw: String): String? {
        val aw = awaiting ?: return null
        awaiting = null
        if (clock() - awaitingAt > 90_000L) return null
        val toks = Lang.tokens(raw).filter { it !in fillers }
        if (toks.isEmpty() || toks.size > 4) return null
        val (f, slot) = aw
        if (slot == "time") {
            val t = toks.filter { it in timeWords }
            if (t.isEmpty()) return null
            f.time = t.joinToString(" ")
        } else {
            if (toks.any { it in timeWords } || toks.any { analyze(it) != null }) return null   // جملة جديدة مش إجابة
            f.place = toks.filter { it !in placePrep }.joinToString(" ")
        }
        persist()
        return "تمام، يعني " + say(f) + (if (slot == "time" && f.clause.contains(f.time)) "" else " " + (if (slot == "time") f.time else f.place))
    }

    // ---------------- 2) أسئلة ----------------
    private val whWords = setOf("مين", "ايه", "فين", "امتي", "هل", "ليه", "ازاي", "كام")

    /** بيجاوب من اللي اتقال قبل كده. null لو مفيش إجابة أكيدة */
    fun answer(raw: String): String? {
        val toks = Lang.tokens(raw)
        val wh = toks.firstOrNull { it in whWords } ?: return null
        if (wh == "ليه" || wh == "ازاي" || wh == "كام") return null
        val q = parse(raw, setOf(wh)) ?: return null
        val cands = facts.filter { f ->
            (wh == "مين" || same(f.s, q.s)) &&
                (q.v.isEmpty() || vmatch(f.v, q.v)) &&
                (wh == "ايه" || q.o.isEmpty() || same(f.o, q.o)) &&
                (wh == "فين" || q.place.isEmpty() || same(f.place, q.place)) &&
                (wh == "امتي" || q.time.isEmpty() || same(f.time, q.time)) &&
                (wh != "امتي" || f.time.isNotEmpty()) &&
                (wh != "فين" || f.place.isNotEmpty())
        }.sortedByDescending { it.ts }
        val hit = cands.firstOrNull() ?: return null
        focus.remove(hit.s); focus.add(0, hit.s)
        val core = say(hit) +
            (if (hit.place.isNotEmpty() && !hit.clause.contains(hit.place)) " " + hit.place else "") +
            (if (hit.time.isNotEmpty() && !hit.clause.contains(hit.time)) " " + hit.time else "")
        return when (wh) {
            "هل" -> (if (hit.neg) "لأ، " else "أيوه، ") + "قلتلي " + (if (core.startsWith("إنك")) core else "إن $core")
            else -> "قلتلي " + (if (core.startsWith("إنك")) core else "إن $core")
        }
    }

    // ---------------- 3) جمل خبرية ----------------
    /** بيفهم ويخزّن. بيرجّع الرد، أو null لو مش جملة خبرية مفهومة */
    fun absorb(raw: String, n: String): String? {
        if (Lang.kind(raw) != Lang.Kind.STATEMENT) return null
        val toks = Lang.tokens(raw)
        if (toks.any { it in whWords }) return null
        if (toks.size > 8) return null                      // الحقائق جمل بسيطة، مش شرح طويل
        val p = parse(raw) ?: return null
        if (p.v.isEmpty()) return null
        if (p.o.isEmpty() && p.place.isEmpty() && p.time.isEmpty() && p.v != "اسم") {
            // فعل لوحده ("اخويا سافر"): مفهوم، بنخزنه وبنسأل عن الناقص
        }
        // تغيير معلومة (مكان سكن، اسم، شغل...)
        var correction = ""
        if (p.v in functional) {
            val old = facts.lastOrNull { it.v == p.v && same(it.s, p.s) }
            if (old != null && !same(old.o + old.place, p.o + p.place) && (old.o + old.place).isNotEmpty() && (p.o + p.place).isNotEmpty()) {
                correction = " كنت فاكر قبل كده " + say(old).let { if (it.startsWith("إنك")) it else "إن $it" } + "، فعدّلتها."
                facts.remove(old)
            }
        }
        val f = remember(p)
        val sf = say(f)
        val ack = "تمام يا $n، فهمت " + (if (sf.startsWith("إنك")) sf else "إن $sf") + "." + correction
        // سؤال عن أهم خانة ناقصة
        val ask: String? = when {
            f.v in moveVerbs && f.place.isEmpty() -> { awaiting = Pair(f, "place"); "راح فين بالظبط؟" }
            f.time.isEmpty() && !f.clause.contains("انا زهقان") && f.v != "اسم" && f.v !in functional && f.v !in setOf("حب", "حس") -> { awaiting = Pair(f, "time"); "وده كان امتى؟" }
            else -> null
        }
        if (ask != null) awaitingAt = clock()
        return if (ask != null) "$ack $ask" else ack
    }
}
