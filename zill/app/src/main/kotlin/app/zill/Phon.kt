package app.zill

/** مطابقة صوتية تقريبية بين الكلام العربي والأسماء الإنجليزية (تطبيقات وجهات اتصال) */
object Phon {
    private val ar = mapOf(
        'ب' to 'b', 'ت' to 't', 'ث' to 's', 'ج' to 'g', 'خ' to 'k', 'د' to 'd', 'ذ' to 's', 'ر' to 'r',
        'ز' to 's', 'س' to 's', 'ش' to 's', 'ص' to 's', 'ض' to 'd', 'ط' to 't', 'ظ' to 's', 'غ' to 'g',
        'ف' to 'f', 'ق' to 'k', 'ك' to 'k', 'ل' to 'l', 'م' to 'm', 'ن' to 'n', 'گ' to 'g', 'پ' to 'b', 'چ' to 'k'
    )
    private val lat = mapOf(
        'b' to 'b', 'c' to 'k', 'd' to 'd', 'f' to 'f', 'g' to 'g', 'j' to 'g', 'k' to 'k', 'l' to 'l',
        'm' to 'm', 'n' to 'n', 'p' to 'b', 'q' to 'k', 'r' to 'r', 's' to 's', 't' to 't', 'v' to 'f',
        'x' to 'k', 'z' to 's'
    )

    fun skel(s: String): String {
        val sb = StringBuilder()
        var start = true
        var prev: Char? = null
        for (ch in Ar.norm(s)) {
            if (ch == ' ') { start = true; prev = null; continue }
            if (!ch.isLetter()) continue
            val o: Char? = if (ch == 'و' || ch == 'w') (if (start) 'w' else null) else (ar[ch] ?: lat[ch])
            if (o != null && o != prev) sb.append(o)
            prev = o
            start = false
        }
        return sb.toString()
    }

    private fun words(s: String): List<String> =
        Ar.norm(s).split(" ").map { skel(it) }.filter { it.isNotEmpty() }

    fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]
            d[0] = i
            for (j in 1..b.length) {
                val t = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = t
            }
        }
        return d[b.length]
    }

    /** أقل تكلفة تطابق بين الهيكل الصوتي المنطوق (a) واسم (name)؛ null = مفيش تطابق */
    fun cost(a: String, name: String): Int? {
        if (a.length < 2) return null
        var best: Int? = null
        val cands = ArrayList<String>()
        cands.add(skel(name))
        cands.addAll(words(name))
        for (b in cands) {
            val c: Int? = when {
                b == a -> 0
                maxOf(a.length, b.length) >= 5 && lev(a, b) <= 1 -> 1
                a.length >= 3 && b.contains(a) -> 3 + (b.length - a.length)
                else -> null
            }
            if (c != null && (best == null || c < best)) best = c
        }
        return best
    }

    private fun foldAr(s: String): String = s
        .replace('ظ', 'ز').replace('ض', 'ز').replace('ذ', 'ز').replace('ص', 'س').replace('ث', 'س')

    /** هل الكلمة المسموعة هي كلمة النداء (مع "يا" و"ا" الملزوقة وتشابه الحروف) */
    fun wakeHit(tok: String, wake: String): Boolean {
        val t = foldAr(tok)
        val w = foldAr(wake)
        if (t.isEmpty() || w.isEmpty()) return false
        if (t == w) return true
        for (p in listOf("يا", "ي", "ا", "هاي", "و")) if (t == p + w) return true
        val c = { x: String -> x.filter { it != 'ا' && it != 'و' && it != 'ي' } }
        if (c(w).length >= 2 && c(t) == c(w)) return true
        return w.length >= 4 && lev(t, w) <= 1
    }
}
