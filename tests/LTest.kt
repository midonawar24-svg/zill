package app.zill
var bad = 0
fun ck(n: String, ok: Boolean, i: String = "") { if (!ok) { bad++; println("FAIL $n $i") } else println("ok   $n") }
fun main() {
    val kinds = listOf(
        "ازيك يا ظل" to Lang.Kind.GREETING, "افتح واتساب" to Lang.Kind.COMMAND, "ممكن تفتحلي الكاميرا" to Lang.Kind.COMMAND,
        "انا زهقان اوي" to Lang.Kind.VENT, "شكرا يا ظل" to Lang.Kind.THANKS, "امتى ميعاد الامتحان" to Lang.Kind.QUESTION,
        "عايز اتصل بماما" to Lang.Kind.COMMAND, "اتصل بماما" to Lang.Kind.COMMAND, "النهاردة الجو حلو" to Lang.Kind.STATEMENT,
        "ايه هو بوش اب" to Lang.Kind.QUESTION, "ذكرني اشرب مية بعد ساعة" to Lang.Kind.COMMAND,
        "ماشي يا صاحبي كمل يلا" to Lang.Kind.COMMAND, "طب لو عايز اطلع فيديو من دقيقتين" to Lang.Kind.STATEMENT, "لو سمحت افتح الكاميرا" to Lang.Kind.COMMAND,
        "انا عايزك تعمل حاجه تقوي الليله" to Lang.Kind.COMMAND, "طب ما نقدرش نطور الذكاء" to Lang.Kind.STATEMENT, "طب تقدر تطوره في اي او او اس" to Lang.Kind.QUESTION
    )
    for ((t, k) in kinds) ck("kind '$t'", Lang.kind(t) == k, Lang.kind(t).toString())
    val qts = listOf("امتى الامتحان" to Lang.QType.TIME, "فين العربية" to Lang.QType.PLACE, "مين رئيس فرنسا" to Lang.QType.PERSON,
        "ليه السما زرقا" to Lang.QType.REASON, "ازاي اطبخ ارز" to Lang.QType.HOW, "كام عدد سكان مصر" to Lang.QType.NUMBER,
        "الشاي ولا القهوة احسن" to Lang.QType.CHOICE, "هل ينفع اسافر" to Lang.QType.YESNO, "ايه هو الواي فاي" to Lang.QType.DEF)
    for ((t, k) in qts) ck("qtype '$t'", Lang.qtype(t) == k, Lang.qtype(t).toString())
    ck("fits time", Lang.answerFits("امتى الامتحان", "الامتحان يوم الخميس الصبح."))
    ck("rejects time", !Lang.answerFits("امتى الامتحان", "الامتحان مهم جدا وبيحتاج مذاكرة كويسة."))
    ck("fits number", Lang.answerFits("كام عدد سكان مصر", "حوالي 110 مليون."))
    ck("rejects number", !Lang.answerFits("كام عدد سكان مصر", "مصر بلد كبيرة."))
    ck("fits choice", Lang.answerFits("الشاي ولا القهوة احسن", "القهوة تفوقك اكتر."))
    ck("rejects choice", !Lang.answerFits("الشاي ولا القهوة احسن", "الاتنين حلوين."))
    ck("stem verb forms", Lang.stem("هتروحوا") == Lang.stem("روح"), Lang.stem("هتروحوا"))
    ck("stem noun", Lang.stem("الكتابين") == Lang.stem("كتاب"), Lang.stem("الكتابين"))
    ck("overlap", Lang.overlap("ايه هو الاندر بوش", "الأندربوش ده حمالة") >= 0)
    val f = Lang.frame("اتصل بماما بعد ساعة")!!
    ck("frame verb", f.verb == "اتصل"); ck("frame person", f.person == "ماما", f.person ?: "null"); ck("frame time", f.time == "بعد ساعه", f.time ?: "null")
    val g = Lang.frame("اتصل")!!; ck("missing person", g.missing == listOf("الشخص"), g.missing.toString())
    val h = Lang.frame("ذكرني اشرب مية")!!; ck("missing time", h.missing == listOf("الوقت"), h.missing.toString())
    val o = Lang.frame("افتح واتساب")!!; ck("frame obj", o.obj == listOf("واتساب") && o.missing.isEmpty(), o.obj.toString())
    println(if (bad == 0) "ALL OK" else "bad=$bad"); if (bad > 0) System.exit(1)
}
