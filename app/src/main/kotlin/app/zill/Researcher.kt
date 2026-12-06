package app.zill

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * "البحث": بيدخل المواقع بنفسه زي ما انت بتعمل في المتصفح. بيدوّر (DuckDuckGo + ويكيبيديا)، يفتح أعلى الصفحات،
 * ياخد النص المفيد منها، وبعدين الذكاء (مفتاح API أو تطبيق جيميناي/شات جي بي تي/كلود) يجاوب من المصادر دي
 * مش من حفظه القديم. وده بيخلّي ظل يجاوب على الأخبار والأسعار والأسئلة الحديثة.
 * ملحوظة: نص سؤالك بيتبعت لمحركات البحث دي.
 */
object Researcher {
    class Src(val title: String, val host: String, val text: String)
    class Web(val srcs: List<Src>) {
        fun isEmpty() = srcs.isEmpty()
        fun context(maxChars: Int): String {
            val sb = StringBuilder()
            var n = 1
            for (s in srcs) {
                val room = maxChars - sb.length
                if (room < 300) break
                sb.append("[").append(n++).append("] ").append(s.title).append(" (").append(s.host).append("): ")
                    .append(s.text.take(minOf(room - 40, 1400))).append("\n")
            }
            return sb.toString()
        }
        fun hosts() = srcs.map { it.host }.distinct().take(3)
    }

    fun enabled(ctx: Context) = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE).getBoolean("web_research", true)
    fun setEnabled(ctx: Context, on: Boolean) { ctx.getSharedPreferences("zill", Context.MODE_PRIVATE).edit().putBoolean("web_research", on).apply() }

    private val fresh = listOf("اخبار", "أخبار", "خبر", "النهارده", "النهاردة", "دلوقتي", "حاليا", "حالياً", "اخر", "آخر", "جديد", "سعر", "اسعار", "أسعار",
        "الدولار", "الذهب", "الدهب", "الطقس", "نتيجة", "نتيجه", "ماتش", "مين رئيس", "مين وزير", "مين مدرب", "ايه اللي حصل", "2025", "2026", "الاسبوع", "الشهر ده")
    private val deepCues = listOf("قارن", "الفرق", "افضل", "أفضل", "حلل", "اشرح", "ازاي", "ليه", "مميزات", "عيوب", "نصيحة", "انصحني")

    /** السؤال محتاج معلومة حديثة؟ */
    fun needsFresh(q: String): Boolean = fresh.any { q.contains(it) }
    fun isDeep(q: String): Boolean = q.length > 55 || deepCues.any { q.contains(it) }

    // ---------- HTTP ----------
    private fun get(u: String, maxBytes: Int = 500_000, timeout: Int = 9000): String? = try {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = timeout; c.readTimeout = timeout; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
        c.setRequestProperty("Accept-Language", "ar,en;q=0.7")
        if (c.responseCode !in 200..299) null else {
            val ct = c.contentType ?: ""
            if (ct.isNotEmpty() && !ct.contains("text") && !ct.contains("json") && !ct.contains("xml")) null
            else c.inputStream.use { i ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var tot = 0
                while (tot < maxBytes) { val n = i.read(buf); if (n < 0) break; out.write(buf, 0, n); tot += n }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        }
    } catch (e: Exception) { null }

    // ---------- تنضيف HTML ----------
    private fun entities(s: String) = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: "" }

    fun htmlToText(h: String): String {
        var s = h
        for (t in listOf("script", "style", "nav", "footer", "header", "aside", "form", "noscript", "svg", "iframe"))
            s = s.replace(Regex("<$t[\\s\\S]*?</$t>", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("<!--[\\s\\S]*?-->"), " ")
        s = s.replace(Regex("</(p|div|li|h[1-6]|br|tr)>", RegexOption.IGNORE_CASE), "\n")
        s = entities(s.replace(Regex("<[^>]+>"), " "))
        val paras = s.split("\n").map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.length >= 60 }
        return paras.joinToString(" ")
    }

    private fun titleOf(h: String): String =
        Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE).find(h)?.groupValues?.get(1)?.let { entities(it).replace(Regex("\\s+"), " ").trim() }?.take(90) ?: ""

    private fun hostOf(u: String) = try { URL(u).host.removePrefix("www.") } catch (e: Exception) { u.take(30) }

    // ---------- البحث ----------
    private class Hit(val title: String, val url: String, val snippet: String)

    private fun ddg(q: String): List<Hit> {
        val html = get("https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(q, "UTF-8"), 300_000) ?: return emptyList()
        val out = ArrayList<Hit>()
        val re = Regex("<a[^>]*class=\"result__a\"[^>]*href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>[\\s\\S]*?(?:class=\"result__snippet\"[^>]*>([\\s\\S]*?)</a>)?", RegexOption.IGNORE_CASE)
        for (m in re.findAll(html)) {
            var href = entities(m.groupValues[1])
            val ud = Regex("uddg=([^&]+)").find(href)?.groupValues?.get(1)
            if (ud != null) href = URLDecoder.decode(ud, "UTF-8") else if (href.startsWith("//")) href = "https:$href"
            if (!href.startsWith("http") || href.contains("duckduckgo.com")) continue
            val t = entities(m.groupValues[2].replace(Regex("<[^>]+>"), "")).trim()
            val sn = entities(m.groupValues[3].replace(Regex("<[^>]+>"), "")).trim()
            out.add(Hit(t, href, sn))
            if (out.size >= 6) break
        }
        return out
    }

    private fun wiki(q: String, lang: String): List<Src> {
        val j = get("https://$lang.wikipedia.org/w/api.php?action=query&format=json&prop=extracts&exintro=1&explaintext=1&redirects=1&generator=search&gsrlimit=2&gsrsearch=" +
            URLEncoder.encode(q, "UTF-8")) ?: return emptyList()
        return try {
            val pages = JSONObject(j).getJSONObject("query").getJSONObject("pages")
            val out = ArrayList<Src>()
            for (k in pages.keys()) {
                val p = pages.getJSONObject(k)
                val ex = p.optString("extract", "").replace(Regex("\\s+"), " ").trim()
                if (ex.length > 80) out.add(Src(p.optString("title"), "$lang.wikipedia.org", ex.take(1400)))
            }
            out
        } catch (e: Exception) { emptyList() }
    }

    /** الأسئلة بتتنضف من كلمات الحشو قبل البحث */
    private fun queryOf(raw: String): String {
        val stop = setOf("يا", "صاحبي", "ظل", "لو", "سمحت", "ممكن", "قولي", "قولّي", "عايز", "عاوز", "اعرف", "تعرف", "هو", "هي", "ده", "دي", "بقى", "بقي")
        return raw.replace(Regex("[؟?!,،.]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() && it !in stop }.joinToString(" ").take(120)
    }

    private val cache = object : LinkedHashMap<String, Pair<Long, Web>>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, Web>>?) = size > 30
    }

    /** بيجمّع مصادر من النت للسؤال. بيرجّع null لو مفيش (أو الميزة موقّفة) */
    @Throws(Exception::class)
    fun gather(ctx: Context, raw: String): Web? {
        if (!enabled(ctx)) return null
        val q = queryOf(raw)
        if (q.length < 3) return null
        synchronized(cache) { cache[q]?.let { if (System.currentTimeMillis() - it.first < 10 * 60_000L) return it.second } }
        val pool = Executors.newFixedThreadPool(4)
        try {
            val wk = pool.submit<List<Src>> { wiki(q, "ar").ifEmpty { wiki(q, "en") } }
            val hits = ddg(q)
            val pages: List<Future<Src?>> = hits.take(3).map { h ->
                pool.submit<Src?> {
                    val html = get(h.url, 400_000, 8000)
                    val body = if (html != null) htmlToText(html) else ""
                    val txt = if (body.length > 200) body.take(1600) else h.snippet
                    if (txt.length < 40) null else Src(h.title.ifBlank { html?.let { titleOf(it) } ?: h.url }, hostOf(h.url), txt)
                }
            }
            val srcs = ArrayList<Src>()
            for (f in pages) try { f.get(12, TimeUnit.SECONDS)?.let { srcs.add(it) } } catch (e: Exception) {}
            try { srcs.addAll(0, wk.get(8, TimeUnit.SECONDS)) } catch (e: Exception) {}
            // snippets للنتايج اللي مفتحتش
            for (h in hits.drop(3)) if (h.snippet.length > 60) srcs.add(Src(h.title, hostOf(h.url), h.snippet))
            val w = Web(srcs.take(6))
            if (w.isEmpty()) return null
            synchronized(cache) { cache[q] = Pair(System.currentTimeMillis(), w) }
            return w
        } finally { pool.shutdownNow() }
    }

    // ---------- الإجابة ----------
    private const val SYS = "أنت مساعد صوتي مصري اسمه ظل. جاوب بالعامية المصرية في 2 لـ 4 جمل قصار من غير رموز أو قوائم أو إيموجي. " +
        "لو معاك مصادر من النت استخدمها هي بس في المعلومات الحديثة، وقول اسم الموقع مرة واحدة. لو المصادر مفيهاش الإجابة قول كده بصراحة ومتألفش."

    fun prompt(raw: String, web: Web?, maxChars: Int): String =
        if (web == null) raw
        else "السؤال: $raw\n\nمصادر من النت:\n${web.context(maxChars)}\nجاوب على السؤال من المصادر دي."

    private fun clean(s: String) = s.replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim()

    /** بيسأل المزوّدين (API). لو السؤال عميق والمزوّدين أكتر من واحد بيسأل اتنين مع بعض ويدمج أدق إجابة */
    @Throws(Council.Fail::class)
    fun askCouncil(ctx: Context, raw: String, web: Web?): Pair<String, String> {
        val ps = Council.providers(ctx)
        if (ps.isEmpty()) throw Council.Fail(Council.Kind.NO_KEY, "مفيش مفتاح ذكاء")
        val p = prompt(raw, web, 6000)
        if (ps.size < 2 || !isDeep(raw)) {
            val (a, who) = Council.ask(ctx, SYS, p, 0.3, 450)
            return Pair(clean(a), who + if (web != null) " + نت" else "")
        }
        // مداولة: اتنين مع بعض ثم دمج
        val pool = Executors.newFixedThreadPool(2)
        try {
            val picked = ps.shuffled().take(2)
            val fs = picked.map { pr -> pool.submit<String> { clean(Council.call(ctx, pr, SYS, p, 0.3, 450)) } }
            val answers = ArrayList<Pair<String, String>>()
            var lastFail: Council.Fail? = null
            for ((i, f) in fs.withIndex()) try { answers.add(Pair(picked[i].name, f.get(60, TimeUnit.SECONDS))) } catch (e: Exception) {
                lastFail = (e.cause as? Council.Fail) ?: lastFail
            }
            if (answers.isEmpty()) throw (lastFail ?: Council.Fail(Council.Kind.OTHER, "المزوّدين ما ردّوش"))
            if (answers.size == 1) return Pair(answers[0].second, answers[0].first + if (web != null) " + نت" else "")
            val merge = "السؤال: $raw\n\nإجابة 1: ${answers[0].second}\n\nإجابة 2: ${answers[1].second}\n\n" +
                (if (web != null) "المصادر:\n${web.context(3500)}\n" else "") +
                "قارن الإجابتين، صحّح أي تعارض أو معلومة مش مدعومة، وارجع بأدق إجابة واحدة فقط بالعامية المصرية في 2 لـ 4 جمل."
            return try {
                Pair(clean(Council.call(ctx, picked[0], SYS, merge, 0.2, 450)), "${answers[0].first}+${answers[1].first}" + if (web != null) " + نت" else "")
            } catch (e: Exception) { Pair(answers.maxByOrNull { it.second.length }!!.second, answers[0].first) }
        } finally { pool.shutdownNow() }
    }
}
