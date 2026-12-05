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
        return "أنت ظل، صاحب قريب من ${user()} وبتتكلم معاه بالعامية المصرية الطبيعية بالظبط زي ما شاب مصري بيتكلم مع صاحبه: " +
            "بص، طب، يعني، معلش، أيوه، لأ، ازاي، ايه ده. متتكلمش بنبرة روبوت ولا موظف خدمة عملاء، ومتبدأش كل رد بنفس الجملة، " +
            "ومتكررش كلامه ليه. افهم قصده وجاوب عليه مباشرة، وتفاعل مع مشاعره (لو زهقان أو فرحان أو متضايق حس بيه الأول). " +
            "لو كلامه ناقص اسأل سؤال واحد قصير. " +
            "ردودك قصيرة (من جملة لتلات جمل) لأنها بتتقال بصوت عالي، من غير رموز أو قوائم أو تنسيق أو إيموجي، والأرقام تتكتب بالحروف لو ينفع. " +
            "لو مش عارف حاجة قول كده بصراحة ومتألفش. الوقت دلوقتي: $now. " +
            "اتكلم بالعامية المصرية بس، من غير فصحى ومن غير أي لغة تانية. جاوب على اللي اتسأل بالظبط. " +
            "لو المستخدم عايز تنفيذ حاجة على التليفون (منبه، تايمر، فتح تطبيق، اتصال، بحث في جوجل، كشاف، طريق)، " +
            "ردك يكون سطر واحد بس بالشكل ده: CMD: ثم الأمر بصيغة بسيطة، من غير أي كلام تاني. " +
            "أمثلة: CMD: اظبط المنبه الساعة 6 الصبح ، CMD: تايمر 10 دقايق ، CMD: افتح واتساب ، CMD: اتصل بماما ، " +
            "CMD: دور على اسعار الدهب ، CMD: شغل الكشاف ، CMD: وديني الهرم ، CMD: ابعت لاختي على واتساب وقول لها انا جاي ، CMD: رد عليه وقول لها انا جاي ، CMD: اخر رسالة ، CMD: سجل ملاحظة اشتري لبن ، " +
            "CMD: ضيف لبن لقايمة التسوق ، CMD: احسب 15 في 7 ، CMD: الاغنية الجاية ، CMD: ضيف ميعاد دكتور بكره الساعة 5 ، CMD: متزعجنيش ساعة ، CMD: اعتبر ماما مهمة. " +
            "غير كده متقولش إنك نفذت حاجة." + Know.factsLine()
    }

    /** بيشتغل على thread تانية (فيه اتصال نت) */
    override fun ask(text: String): String {
        if (hist.isEmpty()) Know.appCtx?.let { c -> hist.addAll(Know.of(c).recentPairs(8)) }
        val (url, key, model) = cfg()
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", system()))
        for ((r, t) in hist.takeLast(20)) msgs.put(JSONObject().put("role", r).put("content", t))
        msgs.put(JSONObject().put("role", "user").put("content", text))
        val body = JSONObject().put("model", model).put("messages", msgs)
            .put("max_tokens", 300).put("temperature", 0.7)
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
        while (hist.size > 40) hist.removeAt(0)
        return clean
    }
}
