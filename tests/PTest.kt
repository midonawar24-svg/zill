package app.zill
import java.io.File
fun main() {
    val c = Composer(kotlin.random.Random(7))
    val extra = listOf("انا زهقان من الشغل", "هروح اشتري موبايل جديد بكره", "ماما عملت محشي", "اخويا سافر امبارح", "عايز اغير الوان الغرفه",
        "ايه معنى كلمه ديمقراطيه", "مين رئيس فرنسا", "الشاي ولا القهوه احسن", "اتصل بماما", "ازاي اطبخ ارز", "العربيه فين", "انا تعبان ومضايقني الصداع", "الجو حلو النهارده")
    for (t in File("convo.txt").readLines() + extra) {
        val o = c.compose(t, "صاحبي")
        println("• ${t.take(70)}\n   ظل: ${o.text}${if (o.offerTeach) "  [teach]" else ""}")
    }
    println("flip: " + c.flip(Lang.tokens("انا عايز اروح اشتري موبايل بتاعي ومضايقني")))
}
