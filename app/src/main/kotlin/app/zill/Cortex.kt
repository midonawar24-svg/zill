package app.zill

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * قشرة الذكاء (كود Kotlin صافي، بيتجرب لوحده):
 *  - Matcher: مطابقة بوزن الكلمة (الكلمة النادرة وزنها أكبر من "يا/ايه/ده")، بتحسب الثقة والفرق عن التاني
 *  - Follow:  فهم المتابعة ("ليه؟" "كمان" "وازاي؟") من موضوع الجملة اللي فاتت
 *  - Policy:  قرار: يجاوب، يسأل عن الخانة الناقصة، ولا يطلب تعليم
 */
class Matcher(private val tok: (String) -> List<String>) {
    var ea = 0.5
    var eb = 1.0
    var unk = 1.4
    private val soft = setOf("يا", "ظل", "طب", "طيب", "بقي", "بقا", "يعني", "كده", "بس", "لو", "سمحت", "ممكن", "انا", "انت", "ده", "دي", "في", "من", "علي", "هو", "هي", "و", "ان", "عايز", "عاوز", "قولي", "صاحبي", "باشا", "معلم", "غالي", "حبيبي", "عم", "اوي", "قوي", "خالص", "جدا", "دلوقتي", "برضه", "شويه", "كتير", "ايه")
    private class Doc(val item: Int, val toks: List<String>)
    class Hit(val item: Int, val score: Double)

    private val docs = ArrayList<Doc>()
    private val df = HashMap<String, Int>()
    private val idf = HashMap<String, Double>()
    private var maxIdf = 1.0

    fun add(item: Int, text: String) {
        val t = tok(text)
        if (t.isEmpty()) return
        docs.add(Doc(item, t))
        for (x in t.toSet()) df[x] = (df[x] ?: 0) + 1
    }

    fun build() {
        val n = docs.size.toDouble()
        idf.clear()
        for ((k, v) in df) idf[k] = ln(1.0 + n / v)
        maxIdf = idf.values.maxOrNull() ?: 1.0
    }

    private fun fold(t: String) = t.replace('ث', 'ت').replace('ذ', 'د').replace('ظ', 'ض')

    private fun lev1(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        if (a.length == b.length) return a.substring(i + 1) == b.substring(i + 1) || a.substring(i) == b.substring(i)
        val (s, l) = if (a.length < b.length) Pair(a, b) else Pair(b, a)
        return s.substring(i) == l.substring(i + 1)
    }

    /** جودة التطابق بين كلمتين: 1 تام، 0.75 تقريبي، 0 مفيش */
    private fun quality(a: String, b: String): Double {
        if (a == b) return 1.0
        val fa = fold(a); val fb = fold(b)
        if (fa == fb) return 1.0
        if (fa.length >= 4 && fb.length >= 4 && (lev1(fa, fb) || (fa.length >= 5 && fb.length >= 5 && (fa.startsWith(fb) || fb.startsWith(fa))))) return 0.75
        return 0.0
    }

    private fun w(t: String): Double = if (t in soft) minOf(idf[t] ?: 0.3, 0.6) else idf[t] ?: (maxIdf * unk)

    private fun sim(q: List<String>, p: List<String>): Double {
        val used = BooleanArray(q.size)
        var m = 0.0
        for (pt in p) {
            var bj = -1; var bq = 0.0
            for (j in q.indices) {
                if (used[j]) continue
                val s = quality(q[j], pt)
                if (s > bq) { bq = s; bj = j }
            }
            if (bj >= 0) { used[bj] = true; m += w(pt) * bq }
        }
        if (m <= 0.0) return 0.0
        val wp = p.sumOf { w(it) }
        val wq = q.sumOf { w(it) }
        val cov = m / wp
        val con = m / wq
        return Math.pow(cov, ea) * Math.pow(con, eb)
    }

    /** أحسن k عناصر مختلفة (كل عنصر بأحسن صيغة فيه) */
    fun best(text: String, k: Int = 2): List<Hit> {
        val q = tok(text)
        if (q.isEmpty()) return emptyList()
        val per = HashMap<Int, Double>()
        for (d in docs) {
            val s = sim(q, d.toks)
            if (s > (per[d.item] ?: 0.0)) per[d.item] = s
        }
        return per.entries.sortedByDescending { it.value }.take(k).map { Hit(it.key, it.value) }
    }
}

object Follow {
    private val starters = setOf("ليه", "لي", "ازاي", "وبعدين", "كمان", "طب", "والتاني", "يعني", "امتي", "فين", "مين", "كام", "ايه", "و", "وليه", "وازاي", "وفين", "وامتي", "ومين", "وكام", "طيب")

    /** لو الجملة قصيرة ومفيهاش كلمات محتوى ("ليه؟" "وازاي؟")، بنلزقها بموضوع الجملة اللي فاتت */
    fun expand(text: String, prevKeys: List<String>): String? {
        if (prevKeys.isEmpty()) return null
        val t = Lang.tokens(text)
        if (t.isEmpty() || t.size > 3) return null
        if (Lang.keys(text).isNotEmpty()) return null
        if (t[0] !in starters && !(t.size <= 2 && t.any { it == "ده" || it == "دي" || it == "كده" })) return null
        return text.trim() + " " + prevKeys.take(3).joinToString(" ")
    }
}

object Policy {
    enum class Act { ANSWER, ASK_SLOT, LEARN }
    class Decision(val act: Act, val say: String = "")

    /** سؤال عن الخانة الناقصة في الأمر، أو null لو الأمر كامل */
    fun slotQuestion(text: String): String? {
        if (Lang.kind(text) != Lang.Kind.COMMAND) return null
        val f = Lang.frame(text) ?: return null
        if (f.missing.isEmpty()) return null
        return when (f.missing[0]) {
            "الشخص" -> "تقصد مين بالظبط يا {n}؟"
            "الوقت" -> "تحب أفكرك امتى؟"
            else -> "عايزني " + (if (f.verb.startsWith("ا")) "أ" + f.verb.drop(1) else "أ" + f.verb) + " إيه بالظبط يا {n}؟"
        }
    }
}
