package app.zill

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * "المجلس": كذا مزوّد ذكاء (Gemini / OpenAI / Claude / Groq / OpenRouter ... أي حاجة بصيغة OpenAI)
 * بمفاتيحك انت. لو واحد وقع أو خلّص حدّه ظل بيجرّب اللي بعده، ولو كلهم وقعوا بيقولك السبب بالظبط.
 *
 * الإعداد: السطر الأول = المزوّد الأساسي (من إعدادات الذكاء)، والباقي من حقل "مزوّدين إضافيين"
 * سطر لكل مزوّد بالشكل:  اسم|رابط|مفتاح|نموذج
 * أمثلة للرابط:
 *   Gemini  : https://generativelanguage.googleapis.com/v1beta/openai/chat/completions
 *   OpenAI  : https://api.openai.com/v1/chat/completions
 *   Groq    : https://api.groq.com/openai/v1/chat/completions
 *   Claude  : https://api.anthropic.com/v1/chat/completions   (طبقة التوافق مع OpenAI، مخصّصة للتجربة)
 */
object Council {
    class P(val name: String, val url: String, val key: String, val model: String)

    /** سبب فشل واضح بالعامية */
    class Fail(val kind: Kind, msg: String) : RuntimeException(msg)
    enum class Kind { NO_KEY, NO_NET, RATE, AUTH, OTHER }

    private val cooldown = HashMap<String, Long>()   // اسم المزوّد -> وقت ما يرجع
    private val streak = HashMap<String, Int>()      // فشل ورا بعض
    @Volatile private var rr = 0

    fun providers(ctx: Context): List<P> {
        val p = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        val out = ArrayList<P>()
        val (u, k, m) = Engines.cfgOf(p)
        if (k.isNotBlank()) out.add(P(nameOf(u, "الأساسي"), u, k, m))
        for (line in (p.getString("providers_txt", "") ?: "").lines()) {
            val s = line.split("|").map { it.trim() }
            if (s.size >= 4 && s[2].isNotBlank() && s[1].startsWith("http")) out.add(P(s[0].ifBlank { nameOf(s[1], "مزوّد") }, s[1], s[2], s[3]))
        }
        return out.distinctBy { it.name + it.key }
    }

    private fun nameOf(url: String, def: String): String = when {
        url.contains("generativelanguage") -> "Gemini"
        url.contains("openai.com") -> "ChatGPT"
        url.contains("anthropic") -> "Claude"
        url.contains("groq") -> "Groq"
        url.contains("openrouter") -> "OpenRouter"
        else -> def
    }

    fun hasNet(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork
        val c = if (n != null) cm.getNetworkCapabilities(n) else null
        c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (e: Exception) { true }

    @Synchronized private fun ready(p: P): Boolean = (cooldown[p.name] ?: 0L) <= System.currentTimeMillis()
    @Synchronized fun cool(p: P, ms: Long) { cooldown[p.name] = System.currentTimeMillis() + ms }
    @Synchronized fun ok(p: P) { streak[p.name] = 0 }
    @Synchronized fun bad(p: P): Int { val n = (streak[p.name] ?: 0) + 1; streak[p.name] = n; return n }

    /** نداء واحد لمزوّد واحد. بيرمي Fail بنوع السبب */
    fun call(ctx: Context, p: P, system: String, user: String, temp: Double = 0.6, maxTok: Int = 400, timeoutMs: Int = 40000): String {
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", system))
        msgs.put(JSONObject().put("role", "user").put("content", user))
        val body = JSONObject().put("model", p.model).put("messages", msgs).put("max_tokens", maxTok).put("temperature", temp)
        try {
            val c = URL(p.url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 12000; c.readTimeout = timeoutMs; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("Authorization", "Bearer ${p.key}")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val resp = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
            when {
                code == 429 -> { cool(p, 60_000); throw Fail(Kind.RATE, "${p.name}: خلّص حدّ الاستخدام (429)") }
                code == 401 || code == 403 -> { cool(p, 10 * 60_000); throw Fail(Kind.AUTH, "${p.name}: المفتاح مرفوض ($code)") }
                code !in 200..299 -> { cool(p, 20_000); throw Fail(Kind.OTHER, "${p.name}: HTTP $code ${resp.take(100)}") }
            }
            val txt = JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            ok(p)
            return txt
        } catch (e: Fail) { throw e }
        catch (e: UnknownHostException) { throw Fail(Kind.NO_NET, "النت فاصل") }
        catch (e: SocketTimeoutException) { cool(p, 15_000); throw Fail(Kind.OTHER, "${p.name}: اتأخر في الرد") }
        catch (e: IOException) { throw Fail(if (hasNet(ctx)) Kind.OTHER else Kind.NO_NET, if (hasNet(ctx)) "${p.name}: ${e.message}" else "النت فاصل") }
        catch (e: Exception) { cool(p, 20_000); throw Fail(Kind.OTHER, "${p.name}: ${e.message}") }
    }

    /** بيسأل المزوّدين واحد ورا التاني (بيبدأ من اللي عليه الدور) لحد ما حد يرد. بيرجّع (الرد، اسم المزوّد) */
    fun ask(ctx: Context, system: String, q: String, temp: Double = 0.6, maxTok: Int = 300): Pair<String, String> {
        val ps = providers(ctx)
        if (ps.isEmpty()) throw Fail(Kind.NO_KEY, "مفيش ولا مفتاح ذكاء متسجّل")
        if (!hasNet(ctx)) throw Fail(Kind.NO_NET, "النت فاصل")
        val start = rr++ % ps.size
        val errs = ArrayList<Fail>()
        for (i in ps.indices) {
            val p = ps[(start + i) % ps.size]
            if (!ready(p)) continue
            try { return Pair(call(ctx, p, system, q, temp, maxTok), p.name) } catch (f: Fail) {
                errs.add(f)
                if (f.kind == Kind.NO_NET) throw f
            }
        }
        if (errs.isEmpty()) throw Fail(Kind.RATE, "كل المزوّدين في استراحة قصيرة بعد حدّ الاستخدام")
        throw errs.firstOrNull { it.kind != Kind.RATE } ?: errs.first()
    }

    /** شرح المشكلة بالمصري بدل "معرفش" */
    fun explain(f: Throwable, haveLocal: Boolean): String {
        val tail = if (haveLocal) "" else " ومفيش نموذج أوفلاين متنزّل يرد بداله"
        return when ((f as? Fail)?.kind) {
            Kind.NO_NET -> "مش عارف أجاوب دلوقتي لأن النت فاصل عندك$tail. أول ما يرجع هسأل المزوّدين وأرد عليك"
            Kind.NO_KEY -> "لسه معرفش أجاوب على ده. هتعلّمه من جيميناي وشات جي بي تي في جلسة التعلّم، أو علّمني انت"
            Kind.AUTH -> "المفتاح بتاع الذكاء مرفوض (${f.message}). غيّره من الإعدادات"
            Kind.RATE -> "كل المزوّدين خلّص حدّ الاستخدام عندهم، جرّب كمان دقيقة"
            else -> "مقدرتش أوصل لحد يجاوبني: ${f.message ?: "عطل غير معروف"}"
        }
    }

    private val unknownMarks = listOf(
        "مش عارف", "معرفش", "مش متأكد", "مش فاهم", "ما اعرفش", "ما أعرفش", "مفيش عندي", "معنديش معلومات", "مش قادر اجاوب", "مش قادر أجاوب"
    )

    fun looksUnknown(a: String): Boolean {
        val t = a.trim()
        if (t.isEmpty()) return true
        return t.length < 120 && unknownMarks.any { t.contains(it) }
    }

    /** أسئلة وقتها مهم أو شخصية: ما نخزّنش ردها كمعرفة دايمة */
    private val perishable = listOf("دلوقتي", "النهارده", "النهاردة", "امبارح", "بكره", "بكرة", "الساعه", "الساعة", "سعر", "اسعار", "أسعار", "اخبار", "أخبار", "الطقس", "نتيجه", "نتيجة", "انا ", "أنا ", "اسمي")

    fun storable(q: String): Boolean = perishable.none { q.contains(it) }

    const val SYS = "أنت مساعد صوتي مصري اسمه ظل. جاوب بالعامية المصرية في جملة أو اتنين قصار (لحد 220 حرف) من غير رموز أو قوائم أو إيموجي. " +
        "لو مش متأكد من معلومة قول إنك مش متأكد ومتألفش."
}
