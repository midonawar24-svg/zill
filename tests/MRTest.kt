package app.zill
import java.io.File
fun main() {
    var store = ""
    val m = Meaning({ store }, { store = it }, { 1L })
    var hit = 0
    for (l in File("convo.txt").readLines() + listOf("انا زهقان من الشغل", "الجو حلو", "ايه رايك في الفيلم ده", "ازيك يا ظل", "هروح اشتري موبايل جديد بكره", "اخويا سافر امبارح", "ماما عملت محشي", "انا تعبان")) {
        val r = m.fillPending(l) ?: m.answer(l) ?: m.absorb(l, "صاحبي")
        if (r != null) { hit++; println("• ${l.take(60)}\n    -> $r") }
    }
    println("handled=$hit")
}
