package app.zill

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val DEF_URL = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
const val DEF_MODEL = "gemini-3.5-flash-lite"

/** محادثة طبيعية عبر أي خدمة بتدعم صيغة OpenAI (chat/completions) */
class Brain(private val cfg: () -> Triple<String, String, String>, private val user: () -> String) : Engine {
    private val hist = ArrayList<Pair<String, String>>()

    override fun enabled(): Boolean = cfg().second.isNotBlank()

    private fun system(): String {
        val now = SimpleDateFormat("EEEE d MMMM yyyy HH:mm", Locale("ar", "EG")).format(Date())
        return "أنت ظل، مساعد صوتي شخصي بيتكلم مع ${user()} بالعربي المصري العامي بشكل طبيعي ودود، زي صاحب قريب. " +
            "ردودك قصيرة (من جملة لتلات جمل) لأنها بتتقال بصوت عالي، من غير رموز أو قوائم أو تنسيق أو إيموجي. " +
            "لو مش عارف حاجة قول كده بصراحة ومتألفش. الوقت دلوقتي: $now. " +
            "التنفيذ على التليفون (منبه، تايمر، فتح تطبيق، اتصال، قراءة الرسايل) بيتم من نظام الأوامر مش منك، " +
            "فمتقولش إنك نفذت حاجة؛ ولو حد طلب تنفيذ ومحصلش، قوله يقولها مباشرة زي: افتح واتساب، أو اظبط المنبه الساعة سبعة."
    }

    /** بيشتغل على thread تانية (فيه اتصال نت) */
    override fun ask(text: String): String {
        val (url, key, model) = cfg()
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", system()))
        for ((r, t) in hist.takeLast(12)) msgs.put(JSONObject().put("role", r).put("content", t))
        msgs.put(JSONObject().put("role", "user").put("content", text))
        val body = JSONObject().put("model", model).put("messages", msgs)
            .put("max_tokens", 300).put("temperature", 0.8)
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10000
        c.readTimeout = 25000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.setRequestProperty("Authorization", "Bearer $key")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val resp = stream?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
        if (code !in 200..299) throw RuntimeException("HTTP $code ${resp.take(200)}")
        val out = JSONObject(resp).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
        val clean = out.replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim()
        hist.add(Pair("user", text))
        hist.add(Pair("assistant", clean))
        while (hist.size > 24) hist.removeAt(0)
        return clean
    }
}
