package app.zill

import android.content.Context
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * فهم المعنى من بيانات ظل نفسها (Random Indexing): من غير مفتاح ولا نموذج جاهز.
 * كل كلمة بتاخد "بصمة" من الكلمات اللي بتظهر معاها في الأسئلة والأجوبة المتعلّمة،
 * فالكلمات اللي بتتقال في نفس السياق (زي "ازيك" و"عامل ايه") بتقرّب من بعض.
 * الجملة = مجموع بصمات كلماتها، والتشابه بالـ cosine. بيتحسّن كل ما البيانات تزيد.
 * بيتحفّظ عمدا: لو في كلمات جديدة كتير أو التشابه مش عالي، بيقول "مش عارف" بدل ما يجاوب غلط.
 */
object Sem {
    private const val D = 128
    private const val MAX_ROWS = 20000
    private const val MIN_ROWS = 30

    private class Built(
        val count: Int,
        val df: HashMap<String, Int>,
        val n: Int,
        val wv: HashMap<String, FloatArray>,
        val rows: List<Pair<String, String>>,
        val vecs: List<FloatArray>
    )

    private class E(val v: FloatArray, val unk: Float, val ok: Boolean)

    @Volatile private var built: Built? = null

    private fun idxVec(w: String): FloatArray {
        val r = java.util.Random(w.hashCode().toLong() * 2654435761L + 12345L)
        val v = FloatArray(D)
        repeat(6) { v[r.nextInt(D)] += if (r.nextBoolean()) 1f else -1f }
        return v
    }

    private fun normalize(v: FloatArray): Boolean {
        var s = 0.0
        for (x in v) s += x * x
        val n = sqrt(s).toFloat()
        if (n < 1e-6f) return false
        for (i in v.indices) v[i] /= n
        return true
    }

    private fun emb(b: Built, toks: List<String>): E {
        val v = FloatArray(D)
        var tot = 0f
        var unk = 0f
        for (t in toks) {
            val d = b.df[t]
            if (d == null) {
                val x = idxVec(t)
                for (i in 0 until D) v[i] += 1.5f * x[i] * 0.4f
                tot += 1.5f; unk += 1.5f
            } else {
                val m = ln(1.0 + b.n.toDouble() / d).toFloat()
                val x = b.wv[t] ?: idxVec(t)
                for (i in 0 until D) v[i] += m * x[i]
                tot += m
            }
        }
        val ok = normalize(v)
        return E(v, if (tot > 0f) unk / tot else 1f, ok)
    }

    @Synchronized
    private fun get(k: Know): Built? {
        val total = k.learnedCount()
        if (total < MIN_ROWS) return null
        val cur = built
        if (cur != null && Math.abs(total - cur.count) < maxOf(20, cur.count / 20)) return cur
        val rows = k.pairs().takeLast(MAX_ROWS)
        val docs = rows.map { (q, a) -> (Know.toks(q) + Know.toks(a)).distinct().take(40) }
        val df = HashMap<String, Int>()
        for (d in docs) for (t in d) df[t] = (df[t] ?: 0) + 1
        val n = docs.size
        val cache = HashMap<String, FloatArray>()
        fun iv(t: String) = cache.getOrPut(t) { idxVec(t) }
        val ctx = HashMap<String, FloatArray>()
        for (d in docs) {
            val dv = FloatArray(D)
            for (t in d) {
                val m = ln(1.0 + n.toDouble() / (df[t] ?: 1)).toFloat()
                val x = iv(t)
                for (i in 0 until D) dv[i] += m * x[i]
            }
            for (t in d) {
                val c = ctx.getOrPut(t) { FloatArray(D) }
                for (i in 0 until D) c[i] += dv[i]
            }
        }
        val wv = HashMap<String, FloatArray>()
        for ((t, c) in ctx) if (normalize(c)) wv[t] = c
        val skeleton = Built(rows.size, df, n, wv, rows, emptyList())
        val vecs = rows.map { emb(skeleton, Know.toks(it.first)).v }
        val b = Built(rows.size, df, n, wv, rows, vecs)
        built = b
        return b
    }

    /**
     * أقرب إجابة من ناحية المعنى (الإجابة، التشابه) أو null.
     * strict=true للرد على المستخدم (متحفّظ جدا)، strict=false لتفادي تكرار الأسئلة في جلسة التعلّم.
     */
    fun best(c: Context, q: String, strict: Boolean = true): Pair<String, Double>? {
        return try {
            val b = get(Know.of(c)) ?: return null
            val e = emb(b, Know.toks(Ar.norm(q)))
            if (!e.ok || e.unk > (if (strict) 0.30f else 0.40f)) return null
            var bi = -1
            var bs = 0f
            for (i in b.vecs.indices) {
                val x = b.vecs[i]
                var s = 0f
                for (j in 0 until D) s += e.v[j] * x[j]
                if (s > bs) { bs = s; bi = i }
            }
            if (bi >= 0 && bs >= (if (strict) 0.90f else 0.85f)) Pair(b.rows[bi].second, bs.toDouble()) else null
        } catch (t: Throwable) { null }
    }
}
