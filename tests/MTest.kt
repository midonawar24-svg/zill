package app.zill
var mfail = 0
fun mck(n: String, ok: Boolean, info: String = "") { if (!ok) { mfail++; println("FAIL $n  -> $info") } else println("ok   $n") }
fun main() {
    var store = ""
    var t = 1_000_000L
    val m = Meaning({ store }, { store = it }, { t += 1000; t })
    fun say(u: String): String? {
        val r = m.fillPending(u) ?: m.answer(u) ?: m.absorb(u, "صاحبي")
        println("  انت: $u\n  ظل : ${r ?: "(مفيش فهم)"}"); return r
    }
    println("--- محشي")
    mck("absorb fact", say("ماما عملت محشي امبارح")?.contains("ماما عملت محشي") == true)
    mck("who", say("مين عمل محشي")?.contains("ماما عملت محشي") == true)
    mck("what", say("ماما عملت ايه")?.contains("محشي") == true)
    mck("when", say("امتى ماما عملت المحشي")?.contains("امبارح") == true)
    println("--- اخويا")
    val a = say("اخويا سافر"); mck("asks place", a?.contains("فين") == true, a ?: "")
    val b = say("اسكندريه"); mck("fills place", b?.contains("اسكندريه") == true, b ?: "")
    mck("where", say("اخويا راح فين")?.contains("اخوك سافر") == true)
    println("--- اسم")
    say("اخويا اسمه احمد")
    mck("name q", say("اسم اخويا ايه")?.contains("احمد") == true)
    say("اسمي كريم")
    mck("my name", say("انا اسمي ايه")?.contains("كريم") == true)
    println("--- تغيير معلومة")
    say("انا سكنت في القاهره")
    val c = say("انا سكنت في الجيزه"); mck("correction", c?.contains("عدّلتها") == true && c.contains("القاهره"), c ?: "")
    println("--- ضمائر")
    say("اختي اشترت موبايل")
    mck("pronoun", say("هي اشترت ايه")?.contains("موبايل") == true)
    println("--- المستقبل والمكان")
    say("هروح الشغل بكره")
    mck("future where", say("انا هروح فين بكره")?.contains("الشغل") == true)
    println("--- نفي ويس/لا")
    say("انا ما رحتش الجامعه")
    mck("neg yes/no", say("هل انا رحت الجامعه")?.startsWith("لأ") == true)
    println("--- مش مفهوم لازم يعدي")
    for (u in listOf("الجو حلو النهارده", "ايه رايك في الفيلم ده", "انا زهقان", "افتح واتساب", "ازيك")) mck("passes '$u'", say(u) == null)
    println("--- مفيش خطف لجملة جديدة ومفيش فهم لكلام طويل")
    say("اخويا سافر امبارح")
    val nf = say("ماما عملت كيكه"); mck("new fact not eaten by pending slot", nf?.contains("ماما عملت كيكه") == true && nf.contains("اخوك سافر امبارح ماما") == false, nf ?: "")
    mck("long rambling ignored", say("ابدا يا صاحبي التنفيذ ولو في حاجات قويه عن كده بتحسنوا نفذها") == null)
    println("--- حفظ وتحميل")
    val m2 = Meaning({ store }, { store = it }, { t += 1000; t })
    mck("persisted", m2.answer("مين عمل محشي")?.contains("ماما") == true)
    println(if (mfail == 0) "ALL OK" else "fails=$mfail"); if (mfail > 0) System.exit(1)
}
