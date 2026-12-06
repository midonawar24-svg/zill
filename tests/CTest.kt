package app.zill
fun main(args: Array<String>) {
    val m = Matcher { s -> Lang.tokens(s).map { Lang.stem(it) } }
    val grid = args.isNotEmpty()
    val pats = ArrayList<Pair<Int, String>>()
    Lore.corpus.forEachIndexed { i, t -> t.second.split("|").forEach { p -> m.add(i, p); pats.add(Pair(i, p)) } }
    m.build()
    // 1) كل صيغة ترجع لعنصرها
    var miss = 0; var minS = 9.0
    for ((i, p) in pats) {
        val h = m.best(p, 1)[0]
        val dup = pats.any { it.first != i && Lang.tokens(it.second) == Lang.tokens(p) }
        if (h.item != i && !dup) { miss++; println("self-miss '$p' -> ${h.item} (want $i) ${"%.2f".format(h.score)}") }
        if (h.item == i && h.score < minS) minS = h.score
    }
    println("patterns=${pats.size} selfMiss=$miss minSelfScore=${"%.2f".format(minS)}")
    // 2) صيغ بزيادات
    var okF = 0; var totF = 0; val sc = ArrayList<Double>()
    for ((i, p) in pats) {
        if (pats.any { it.first != i && Lang.tokens(it.second) == Lang.tokens(p) }) continue
        totF++
        val h = m.best("طب $p يا ظل", 1)[0]
        if (h.item == i) { okF++; sc.add(h.score) }
    }
    println("framed ok=$okF/$totF")
    // 3) جمل غريبة لازم تقع تحت العتبة
    val unknown = listOf("افتح واتساب", "اتصل بماما", "ظبط منبه الساعة سبعة", "مين رئيس فرنسا", "اشرحلي الجاذبيه", "عايز اعرف سعر الدولار",
        "هتعمل ايه بعد الشغل", "ابعت رساله لاحمد", "شغللي اغنيه", "ايه احسن لغه برمجه", "ازاي اطبخ ارز", "اكتبلي ايميل لمديري", "العربيه فين",
        "امتى ميعاد الامتحان", "مين كسب الماتش امبارح", "ايه رايك في الفيلم ده", "هروح الشغل بدري بكره", "عايز اغير الوان الغرفه",
        "اخويا سافر امبارح", "ايه معنى كلمه ديمقراطيه", "الواي فاي مش شغال", "ماما عملت محشي", "عايز اشتري موبايل جديد", "ايه اخبار البورصه",
        "ازاي احدث دريم ليج", "الايزو ارفعه لحد فين", "قهوه ابو عوف مغشوشه", "عايز اتعلم برمجه")
    var maxU = 0.0
    for (u in unknown) { val h = m.best(u, 1).firstOrNull(); val s = h?.score ?: 0.0; if (s > maxU) maxU = s; if (s >= 0.5) println("  unknown-high '$u' ${"%.2f".format(s)} -> ${Lore.corpus[h!!.item].first} ${Lore.corpus[h.item].second.take(40)}") }
    println("max unknown score=${"%.2f".format(maxU)}")
    val minFramed = sc.minOrNull() ?: 0.0
    println("min framed score=${"%.2f".format(minFramed)} avg=${"%.2f".format(sc.average())}")
    // 4) متابعة
    if (grid) for (ea in listOf(0.3, 0.5, 1.0)) for (eb in listOf(0.7, 1.0, 1.5)) for (u in listOf(1.0, 1.4, 2.0)) {
        m.ea = ea; m.eb = eb; m.unk = u
        var ok = 0; var tot = 0; val f = ArrayList<Double>()
        for ((i, p) in pats) { if (pats.any { it.first != i && Lang.tokens(it.second) == Lang.tokens(p) }) continue
            tot++; val h = m.best("طب $p يا ظل", 1)[0]; if (h.item == i) { ok++; f.add(h.score) } }
        var mu = 0.0; for (x in unknown) mu = maxOf(mu, m.best(x, 1).firstOrNull()?.score ?: 0.0)
        val ps = f.sorted(); val p10 = ps[ps.size / 10]
        println("ea=$ea eb=$eb unk=$u framed=$ok/$tot p10=${"%.2f".format(p10)} maxUnknown=${"%.2f".format(mu)}")
    }
    println("follow: " + Follow.expand("ليه؟", listOf("بوش", "اب")) + " | " + Follow.expand("ازاي اطبخ", listOf("x")) + " | " + Follow.expand("وازاي", emptyList()))
    println("slot: " + Policy.slotQuestion("افتح") + " | " + Policy.slotQuestion("اتصل") + " | " + Policy.slotQuestion("افتح واتساب"))
}
