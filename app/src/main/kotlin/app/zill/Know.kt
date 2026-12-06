package app.zill

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ذاكرة ظل الكبيرة (SQLite): كل المحادثات، وكل اللي اتعلمه (منك أو من المعلم)،
 * والحاجات اللي ما عرفش يرد عليها (فجوات) عشان نعلمهاله ونعمل منها تقرير.
 */
class Know private constructor(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "zill_know.db", null, 1) {
    class L(val q: String, val a: String, val src: String, val toks: List<String>)
    @Volatile var lastRejected = ""
    /** آخر سؤال متخزن رجّعه best() */
    @Volatile var lastHit = ""

    private fun voteMap(): JSONObject {
        val c = appCtx ?: return JSONObject()
        return try { JSONObject(c.getSharedPreferences("zill", Context.MODE_PRIVATE).getString("trust", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
    }
    fun votes(q: String): Int = voteMap().optInt(Ar.norm(q), 0)

    /** تأكيد منك على إجابة: بتزود ثقتها */
    @Synchronized
    fun confirm(q: String) {
        val c = appCtx ?: return
        val m = voteMap(); val k = Ar.norm(q)
        m.put(k, m.optInt(k, 0) + 1)
        c.getSharedPreferences("zill", Context.MODE_PRIVATE).edit().putString("trust", m.toString()).apply()
    }

    /** قلت إنها غلط: بتتمسح ويتسجل سؤالها كفجوة علشان يتعلمها صح */
    @Synchronized
    fun refute(q: String) {
        try {
            writableDatabase.delete("learned", "qn=?", arrayOf(Ar.norm(q)))
            cache = null
        } catch (e: Exception) {}
        gap(q, "اتصحح")
    }
    private val GUARDED = setOf("gemini-app", "chatgpt-app", "claude-app", "council")

    private var cache: List<L>? = null
    private var index: HashMap<String, ArrayList<Int>> = HashMap()
    private var turns = 0

    companion object {
        @Volatile private var inst: Know? = null
        @Volatile var appCtx: Context? = null

        fun of(ctx: Context): Know {
            inst?.let { return it }
            synchronized(this) {
                inst?.let { return it }
                val k = Know(ctx)
                appCtx = ctx.applicationContext
                inst = k
                val pf = ctx.applicationContext.getSharedPreferences("zill", Context.MODE_PRIVATE)
                Thread { try { k.cleanupOnce(pf) } catch (e: Exception) {} }.start()
                return k
            }
        }

        private val soft = setOf(
            "يا", "ظل", "ايه", "ده", "دي", "في", "من", "علي", "انا", "انت", "هو", "هي", "لو", "ممكن",
            "كده", "بقي", "يعني", "طيب", "و", "صاحبي", "باشا", "معلم", "غالي", "حبيبي", "اوي", "قوي", "جدا", "دلوقتي"
        )

        fun toks(s: String): List<String> =
            Ar.norm(s).split(" ").map { it.removePrefix("ال") }.filter { it.isNotEmpty() && it !in soft }

        private fun same(a: String, b: String): Boolean =
            a == b || (a.length >= 4 && b.length >= 4 && Phon.lev(a, b) <= 1)

        fun score(q: List<String>, p: List<String>): Double {
            if (q.isEmpty() || p.isEmpty()) return 0.0
            val used = BooleanArray(q.size)
            var m = 0
            for (pt in p) {
                val j = q.indices.firstOrNull { !used[it] && same(q[it], pt) } ?: continue
                used[j] = true
                m++
            }
            return 2.0 * m / (q.size + p.size)
        }

        /** اللي ظل عارفه عنك (من ذاكرة Mind) كسطر يتحط في تعليمات النموذج */
        fun factsLine(): String {
            val c = appCtx ?: return ""
            val raw = c.getSharedPreferences("zill", Context.MODE_PRIVATE).getString("mind_facts", "") ?: ""
            val l = raw.split("\u0002").filter { it.contains("|") }.takeLast(25).map {
                val v = it.substringAfter("|")
                when (it.substringBefore("|")) {
                    "likes" -> "بيحب $v"; "job" -> "بيشتغل $v"; "study" -> "بيدرس $v"
                    "place" -> "ساكن في $v"; "birthday" -> "عيد ميلاده $v"; "team" -> "بيشجع $v"; else -> v
                }
            }
            return if (l.isEmpty()) "" else " اللي تعرفه عنه: " + l.joinToString("، ") + "."
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE convo(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, u TEXT, a TEXT)")
        db.execSQL("CREATE TABLE learned(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, q TEXT, qn TEXT, a TEXT, src TEXT)")
        db.execSQL("CREATE TABLE gaps(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER, q TEXT, qn TEXT, reason TEXT, cnt INTEGER, resolved INTEGER)")
    }

    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    // ---------- المحادثات ----------
    @Synchronized
    fun turn(u: String, a: String) {
        if (u.isBlank() || a.isBlank()) return
        try {
            val cv = ContentValues()
            cv.put("ts", System.currentTimeMillis()); cv.put("u", u.take(500)); cv.put("a", a.take(800))
            writableDatabase.insert("convo", null, cv)
            if (++turns % 200 == 0) writableDatabase.execSQL("DELETE FROM convo WHERE id < (SELECT MAX(id) - 20000 FROM convo)")
        } catch (e: Exception) {}
    }

    @Synchronized
    fun recentPairs(n: Int): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        try {
            readableDatabase.rawQuery("SELECT u, a FROM convo ORDER BY id DESC LIMIT ?", arrayOf(n.toString())).use { c ->
                while (c.moveToNext()) out.add(0, Pair(c.getString(0), c.getString(1)))
            }
        } catch (e: Exception) {}
        val flat = ArrayList<Pair<String, String>>()
        for ((u, a) in out) { flat.add(Pair("user", u)); flat.add(Pair("assistant", a)) }
        return flat
    }

    // ---------- اللي اتعلمه ----------
    @Synchronized
    fun addLearned(q: String, a0: String, src: String): Boolean {
        var a = a0
        if (src in GUARDED) {
            a = LearnGuard.clean(a0)
            val why = if (a.isEmpty()) "الرد فاضي" else LearnGuard.reject(q, a)
            if (why != null) { lastRejected = why; return false }
        }
        val qn = Ar.norm(q)
        if (qn.isEmpty() || a.isBlank()) return false
        try {
            val db = writableDatabase
            db.delete("learned", "qn=?", arrayOf(qn))
            val cv = ContentValues()
            cv.put("ts", System.currentTimeMillis()); cv.put("q", q.trim()); cv.put("qn", qn)
            cv.put("a", a.trim()); cv.put("src", src)
            db.insert("learned", null, cv)
            db.execSQL("UPDATE gaps SET resolved=1 WHERE qn=?", arrayOf(qn))
            db.execSQL("DELETE FROM learned WHERE id < (SELECT MAX(id) - 60000 FROM learned)")
            cache = null
            return true
        } catch (e: Exception) { return false }
    }

    /** مرة واحدة: بينضّف اللي اتحفظ قبل الحارس (بيمسح الوحش ويصلّح الباقي) */
    @Synchronized
    fun cleanupOnce(prefs: android.content.SharedPreferences): String {
        if (prefs.getBoolean("learn_guard_v1", false)) return ""
        var kept = 0; var dropped = 0
        try {
            val db = writableDatabase
            val rows = ArrayList<Triple<Long, String, Pair<String, String>>>()
            db.rawQuery("SELECT id,q,a,src FROM learned WHERE src IN ('gemini-app','chatgpt-app','claude-app','council')", null).use {
                while (it.moveToNext()) rows.add(Triple(it.getLong(0), it.getString(1), Pair(it.getString(2), it.getString(3))))
            }
            for ((id, q, qa) in rows) {
                val a = LearnGuard.clean(qa.first)
                if (a.isEmpty() || LearnGuard.reject(q, a) != null) { db.delete("learned", "id=?", arrayOf(id.toString())); dropped++ }
                else { db.execSQL("UPDATE learned SET a=? WHERE id=?", arrayOf<Any>(a, id)); kept++ }
            }
            cache = null
            prefs.edit().putBoolean("learn_guard_v1", true).apply()
        } catch (e: Exception) {}
        return "نضّفت الذاكرة: فضل $kept ومسحت $dropped"
    }

    @Synchronized
    fun clearSrc(src: String) {
        try { writableDatabase.delete("learned", "src=?", arrayOf(src)); cache = null } catch (e: Exception) {}
    }

    @Synchronized
    private fun all(): List<L> {
        cache?.let { return it }
        val l = ArrayList<L>()
        try {
            readableDatabase.rawQuery("SELECT q, a, src FROM learned", null).use { c ->
                while (c.moveToNext()) l.add(L(c.getString(0), c.getString(1), c.getString(2), toks(c.getString(0))))
            }
        } catch (e: Exception) {}
        val ix = HashMap<String, ArrayList<Int>>()
        for ((i, x) in l.withIndex()) for (t in x.toks.toSet()) ix.getOrPut(t) { ArrayList() }.add(i)
        index = ix
        cache = l
        return l
    }

    @Synchronized fun learnedCount(): Int = all().size
    @Synchronized fun pairs(): List<Pair<String, String>> = all().map { Pair(it.q, it.a) }

    /** أقرب إجابة اتعلمها (الإجابة، الدرجة) */
    fun best(q: String): Pair<String, Double>? {
        val qt = toks(q)
        if (qt.isEmpty()) return null
        val list = all()
        // بنقارن بس بالإجابات اللي بتشارك السؤال في كلمة على الأقل (أسرع بكتير لما الذاكرة بالآلاف)
        val cand = HashSet<Int>()
        for (t in qt) index[t]?.let { cand.addAll(it.take(3000)) }
        var b: L? = null
        var bs = 0.0
        for (i in cand) {
            val x = list[i]
            if (!LearnGuard.sameNumbers(q, x.q)) continue
            val s = score(qt, x.toks)
            if (s > bs) { bs = s; b = x }
        }
        if (b == null) return null
        lastHit = b.q
        val v = votes(b.q)
        if (v > 0) bs = minOf(1.0, bs + 0.05 * minOf(v, 3))
        return Pair(b.a, bs)
    }

    // ---------- الفجوات ----------
    @Synchronized
    fun gap(q: String, reason: String) {
        val qn = Ar.norm(q)
        if (toks(q).isEmpty()) return
        try {
            val db = writableDatabase
            var id = -1L
            db.rawQuery("SELECT id FROM gaps WHERE qn=?", arrayOf(qn)).use { if (it.moveToFirst()) id = it.getLong(0) }
            if (id >= 0) {
                db.execSQL("UPDATE gaps SET cnt=cnt+1, ts=?, resolved=0 WHERE id=?", arrayOf<Any>(System.currentTimeMillis(), id))
            } else {
                val cv = ContentValues()
                cv.put("ts", System.currentTimeMillis()); cv.put("q", q.trim().take(200)); cv.put("qn", qn)
                cv.put("reason", reason); cv.put("cnt", 1); cv.put("resolved", 0)
                db.insert("gaps", null, cv)
            }
        } catch (e: Exception) {}
    }

    /** (السؤال، عدد المرات، السبب) الأكتر تكرارا الأول */
    @Synchronized
    fun openGaps(limit: Int): List<Triple<String, Int, String>> {
        val out = ArrayList<Triple<String, Int, String>>()
        try {
            readableDatabase.rawQuery(
                "SELECT q, cnt, reason FROM gaps WHERE resolved=0 ORDER BY cnt DESC, ts DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c -> while (c.moveToNext()) out.add(Triple(c.getString(0), c.getInt(1), c.getString(2) ?: "")) }
        } catch (e: Exception) {}
        return out
    }

    @Synchronized
    private fun count(sql: String): Long {
        return try { readableDatabase.rawQuery(sql, null).use { if (it.moveToFirst()) it.getLong(0) else 0L } } catch (e: Exception) { 0L }
    }

    fun stats(): String {
        val convo = count("SELECT COUNT(*) FROM convo")
        val ln = count("SELECT COUNT(*) FROM learned")
        val u = count("SELECT COUNT(*) FROM learned WHERE src='user'")
        val t = count("SELECT COUNT(*) FROM learned WHERE src='teacher'")
        val ga = count("SELECT COUNT(*) FROM learned WHERE src='gemini-app'")
        val cg = count("SELECT COUNT(*) FROM learned WHERE src='chatgpt-app'")
        val cl = count("SELECT COUNT(*) FROM learned WHERE src='claude-app'")
        val co = count("SELECT COUNT(*) FROM learned WHERE src='council'")
        val go = count("SELECT COUNT(*) FROM gaps WHERE resolved=0")
        val gr = count("SELECT COUNT(*) FROM gaps WHERE resolved=1")
        return "محادثات محفوظة: $convo\nإجابات متعلّمة: $ln (منك: $u، من المعلم: $t، من تطبيق جيميناي: $ga، من شات جي بي تي: $cg، من كلود: $cl، من المجلس: $co)\n" +
            "حاجات ما عرفش يرد عليها: $go (اتحلّت: $gr)"
    }

    // ---------- جلسات التعلم + التقرير ----------
    fun saveSession(prefs: android.content.SharedPreferences, st: Teacher.Stats) {
        val arr = try { JSONArray(prefs.getString("teach_sessions", "[]")) } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("ts", System.currentTimeMillis()).put("asked", st.asked).put("known", st.known)
            .put("improved", st.improved).put("taught", st.taught).put("failed", st.failed)
            .put("graded", st.graded).put("sum", st.scoreSum))
        val out = JSONArray()
        for (i in maxOf(0, arr.length() - 10) until arr.length()) out.put(arr.get(i))
        prefs.edit().putString("teach_sessions", out.toString()).apply()
    }

    @Synchronized
    fun report(prefs: android.content.SharedPreferences, ver: String): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("تقرير تعلّم ظل — ").append(f.format(Date())).append("\nالنسخة: ").append(ver).append("\n\n")
        sb.append(stats()).append("\n\n")
        val arr = try { JSONArray(prefs.getString("teach_sessions", "[]")) } catch (e: Exception) { JSONArray() }
        sb.append("آخر جلسات التعلّم:\n")
        if (arr.length() == 0) sb.append("  (لسه ما حصلتش جلسة)\n")
        for (i in arr.length() - 1 downTo maxOf(0, arr.length() - 5)) {
            val o = arr.getJSONObject(i)
            val g = o.optInt("graded")
            val avg = if (g > 0) String.format(Locale.US, "%.1f", o.optInt("sum").toDouble() / g) else "-"
            sb.append("  - ").append(f.format(Date(o.getLong("ts")))).append(": سأل ").append(o.optInt("asked"))
                .append("، كان عارف ").append(o.optInt("known")).append("، اتحسّن ").append(o.optInt("improved"))
                .append("، اتعلّم من الصفر ").append(o.optInt("taught")).append("، فشل ").append(o.optInt("failed"))
                .append("، متوسط التقييم ").append(avg).append(" من 5\n")
        }
        sb.append("\nاللي لسه ما اتعلمهوش (الأكتر تكرارا):\n")
        val gaps = openGaps(30)
        if (gaps.isEmpty()) sb.append("  (مفيش)\n")
        gaps.forEachIndexed { i, g -> sb.append("  ").append(i + 1).append(". \"").append(g.first).append("\" ×").append(g.second).append("\n") }
        sb.append("\nآخر اللي اتعلّمه:\n")
        try {
            readableDatabase.rawQuery("SELECT q, a, src FROM learned ORDER BY id DESC LIMIT 40", null).use { c ->
                while (c.moveToNext()) {
                    val s = when (c.getString(2)) { "user" -> "منك"; "teacher" -> "المعلم"; "gemini-app" -> "تطبيق جيميناي"; "chatgpt-app" -> "شات جي بي تي"; "claude-app" -> "كلود"; "council" -> "المجلس"; else -> c.getString(2) }
                    sb.append("  - \"").append(c.getString(0)).append("\" ← \"").append(c.getString(1)).append("\" [").append(s).append("]\n")
                }
            }
        } catch (e: Exception) {}
        return sb.toString()
    }

    // ---------- تصدير بيانات التدريب (JSONL بصيغة محادثة) ----------
    /** كل اللي اتعلّمه + محادثاتك الحقيقية، كل سطر مثال تدريب. بيرجّع عدد الأمثلة ويكتب في out */
    @Synchronized
    fun exportJsonl(system: String, out: java.io.Writer, includeConvo: Boolean = false): Int {
        var n = 0
        fun ex(q: String, a: String) {
            val uq = q.replace("{n}", "صاحبي").trim(); val ua = a.replace("يا {n}", "يا صاحبي").replace("{n}", "صاحبي").trim()
            if (uq.length < 2 || ua.length < 2) return
            val m = JSONArray()
                .put(JSONObject().put("role", "system").put("content", system))
                .put(JSONObject().put("role", "user").put("content", uq))
                .put(JSONObject().put("role", "assistant").put("content", ua))
            out.write(JSONObject().put("messages", m).toString()); out.write("\n"); n++
        }
        try {
            readableDatabase.rawQuery("SELECT q, a FROM learned", null).use { c -> while (c.moveToNext()) ex(c.getString(0), c.getString(1)) }
            if (includeConvo) readableDatabase.rawQuery("SELECT u, a FROM convo", null).use { c -> while (c.moveToNext()) ex(c.getString(0), c.getString(1)) }
        } catch (e: Exception) {}
        return n
    }
}
