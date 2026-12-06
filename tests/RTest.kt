package app.zill
import java.io.File
fun main() {
    val m = Matcher { s -> Lang.tokens(s).map { Lang.stem(it) } }
    Lore.corpus.forEachIndexed { i, t -> t.second.split("|").forEach { p -> m.add(i, p) } }
    m.build()
    for (line in File("convo.txt").readLines()) {
        val parts = ArrayList<String>(); parts.add(line)
        // وكمان كل جملة فرعية لوحدها
        for (c in line.split(Regex("[.؟?!،,]| يعني | تمام | طب "))) if (c.trim().split(" ").size in 2..8) parts.add(c.trim())
        println("\n### " + line.take(90))
        for (p in parts.distinct()) {
            val h = m.best(p, 1).firstOrNull()
            val tag = h?.let { Lore.corpus[it.item] }
            val sc = h?.score ?: 0.0
            val slot = Policy.slotQuestion(p)
            val flag = if (sc >= 0.6) "ANSWER" else "-"
            println("  [${flag}] ${"%.2f".format(sc)} kind=${Lang.kind(p)} q=${Lang.qtype(p) ?: "-"} slot=${slot != null} | '${p.take(50)}' -> ${tag?.third?.split("|")?.get(0)?.take(40) ?: ""}")
        }
    }
}
