package app.zill

import android.content.Context
import android.content.SharedPreferences
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import java.io.File

const val DEF_MODEL_URL =
    "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

const val BIG_MODEL_URL =
    "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

/** أي "عقل" للمحادثة الطبيعية: أوفلاين (على التليفون) أو أونلاين. الواجهتين الصوتية والكتابية بيستخدموه. */
interface Engine {
    fun enabled(): Boolean
    /** بيشتغل على thread تانية */
    fun ask(text: String): String
}

/** تحميل نموذج الذكاء الاصطناعي اللي على التليفون (MediaPipe LLM Inference) مرة واحدة وإعادة استخدامه */
object LocalLlm {
    private var llm: LlmInference? = null

    fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, "local_model.task")

    fun installed(ctx: Context): Boolean = file(ctx).let { it.exists() && it.length() > 50_000_000L }

    fun sizeMb(ctx: Context): Long = file(ctx).length() / (1024 * 1024)

    @Synchronized
    fun get(ctx: Context): LlmInference {
        llm?.let { return it }
        val opts = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(file(ctx).absolutePath)
            .setMaxTokens(1280)
            .build()
        val m = LlmInference.createFromOptions(ctx.applicationContext, opts)
        llm = m
        return m
    }

    fun isLoaded(): Boolean = llm != null

    /** بيتنفذ جوه عملية :llm بس (مش في عملية التطبيق الأساسية) */
    @Synchronized
    fun generate(ctx: Context, prompt: String): String {
        val so = LlmInferenceSession.LlmInferenceSessionOptions.builder()
            .setTopK(20).setTemperature(0.3f).build()
        val sess = LlmInferenceSession.createFromOptions(get(ctx), so)
        try {
            sess.addQueryChunk(prompt)
            return sess.generateResponse()
        } finally {
            try { sess.close() } catch (e: Throwable) {}
        }
    }

    @Synchronized
    fun reset() {
        try { llm?.close() } catch (e: Throwable) {}
        llm = null
        LlmBridge.release()
    }

    fun delete(ctx: Context) {
        reset()
        file(ctx).delete()
        File(ctx.applicationContext.filesDir, "local_model.part").delete()
    }

    fun status(ctx: Context): String =
        if (installed(ctx)) "مركّب (${sizeMb(ctx)} ميجا)" else "مش مركّب"
}

/** المحرك الأوفلاين: نموذج Qwen2.5 (أو أي نموذج .task) شغال على المعالج بدون نت */
class LocalEngine(private val ctx: Context, private val user: () -> String) : Engine {
    private val hist = ArrayList<Pair<String, String>>()

    override fun enabled(): Boolean = LocalLlm.installed(ctx)

    private fun clip(s: String, n: Int) = if (s.length <= n) s else s.take(n)

    private fun prompt(text: String, strict: Boolean): String {
        val sys = "أنت ظل، مساعد صوتي مصري ودود بيكلم ${user()}. اتكلم بالعامية المصرية البسيطة بس، " +
            "ممنوع الفصحى وممنوع أي لغة تانية. جاوب على اللي اتسأل بالظبط في جملة أو اتنين قصار. " +
            "لو مش فاهم اسأل سؤال قصير. متألفش معلومات." +
            (if (strict) " رد بجملة واحدة قصيرة بس." else "")
        val shots = Bank.shots(text, 3)
        val q = clip(text, 300)
        val h = ArrayList(hist.takeLast(4))
        while (true) {
            val sb = StringBuilder("<|im_start|>system\n$sys<|im_end|>\n")
            for ((u, a) in shots) sb.append("<|im_start|>user\n$u<|im_end|>\n<|im_start|>assistant\n$a<|im_end|>\n")
            for ((r, t) in h) sb.append("<|im_start|>$r\n${clip(t, 200)}<|im_end|>\n")
            sb.append("<|im_start|>user\n$q<|im_end|>\n<|im_start|>assistant\n")
            if (sb.length <= 1500 || h.isEmpty()) return sb.toString()
            h.removeAt(0)
        }
    }

    private val msaMarks = listOf(
        "عذرا", "عذراً", "يمكنني", "أستطيع", "لكنني", "لست ", "لدي القدرة", "بإمكاني", "يسعدني", "بالتأكيد", "كنموذج"
    )

    /** بيكشف الرد الوحش: حروف صينية أو روسية، فصحى رسمية، تكرار، أو طويل زيادة */
    private fun looksBad(s: String): Boolean {
        if (s.length < 2 || s.length > 500) return true
        if (s.any { it in '\u3040'..'\u30FF' || it in '\u4E00'..'\u9FFF' || it in '\uAC00'..'\uD7AF' || it in '\u0400'..'\u04FF' }) return true
        val letters = s.count { it.isLetter() }
        val arabic = s.count { it in '\u0600'..'\u06FF' }
        if (letters > 0 && arabic.toDouble() / letters < 0.7) return true
        if (msaMarks.any { s.contains(it) }) return true
        val w = s.split(" ")
        for (i in 0 until w.size - 3) if (w[i] == w[i + 1] && w[i] == w[i + 2] && w[i] == w[i + 3]) return true
        return false
    }

    private fun shorten(s: String): String {
        val parts = s.split(Regex("(?<=[.!؟?])\\s+"))
        return clip(parts.take(2).joinToString(" "), 240).trim()
    }

    private fun remember(q: String, a: String) {
        hist.add(Pair("user", q))
        hist.add(Pair("assistant", a))
        while (hist.size > 8) hist.removeAt(0)
    }

    override fun ask(text: String): String {
        Bank.direct(text)?.let { remember(text, it); return it }
        var out = ""
        for (attempt in 0..1) {
            val raw = LlmBridge.ask(ctx, prompt(text, attempt == 1))
            val c = shorten(
                raw.replace("<|im_end|>", "").replace("<|endoftext|>", "").replace("<|im_start|>", "")
                    .replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim()
            )
            if (!looksBad(c) && !Bank.copiesUnrelated(c, text)) { out = c; break }
        }
        if (out.isEmpty()) {
            out = Bank.hits(text, 1).firstOrNull()?.takeIf { it.score >= 0.3 }?.let { Bank.pick(it.reply) }
                ?: "مش متأكد إني فهمتك صح، ممكن تقولها بطريقة تانية؟"
        }
        remember(text, out)
        return out
    }
}

/**
 * بيختار المحرك: "auto" = أونلاين لو المفتاح موجود (أدق) وإلا أوفلاين، "local" = أوفلاين أولا، "online" = أونلاين أولا.
 * ولو الأول فشل بيجرّب التاني.
 */
class Router(private val local: Engine, private val online: Engine, private val mode: () -> String) : Engine {
    override fun enabled(): Boolean = local.enabled() || online.enabled()

    override fun ask(text: String): String {
        val m = mode()
        val onlineFirst = m == "online" || (m == "auto" && online.enabled())
        val order = if (onlineFirst) listOf(online, local) else listOf(local, online)
        var last: Throwable? = null
        for (e in order) {
            if (!e.enabled()) continue
            try {
                val a = e.ask(text)
                Bus.lastEngine = if (e === online) "أونلاين" else "أوفلاين"
                return a
            } catch (t: Throwable) { last = t }
        }
        throw RuntimeException(last?.message ?: last?.javaClass?.simpleName ?: "مفيش محرك ذكاء شغال")
    }
}

object Engines {
    fun cfgOf(p: SharedPreferences): Triple<String, String, String> = Triple(
        p.getString("api_url", DEF_URL) ?: DEF_URL,
        p.getString("api_key", "") ?: "",
        p.getString("api_model", DEF_MODEL) ?: DEF_MODEL
    )

    /** وصف المحرك اللي شغال دلوقتي */
    fun activeText(ctx: Context, p: SharedPreferences): String {
        val cfg = cfgOf(p)
        val on = cfg.second.isNotBlank()
        val off = LocalLlm.installed(ctx)
        val m = p.getString("engine", "auto") ?: "auto"
        val onlineFirst = m == "online" || (m == "auto" && on)
        val onName: String? = if (on) "أونلاين (${cfg.third})" else null
        val offName: String? = if (off) "أوفلاين (${p.getString("model_name", "نموذج محلي")}، ${LocalLlm.sizeMb(ctx)} ميجا)" else null
        val order = (if (onlineFirst) listOf(onName, offName) else listOf(offName, onName)).filterNotNull()
        if (order.isEmpty()) return "مفيش ذكاء متفعّل (حط مفتاح API أو نزّل نموذج)"
        var t = "الشغال: ${order[0]}"
        if (order.size > 1) t += " — احتياطي: ${order[1]}"
        if (Bus.lastEngine.isNotEmpty()) t += "\nآخر رد جه من: ${Bus.lastEngine}"
        return t
    }

    /** كل الـ lambdas بتتقرأ وقت الاستخدام (مش وقت الإنشاء) عشان نقدر نعمله قبل ما الـ Context يجهز */
    fun create(
        ctx: Context,
        cfg: () -> Triple<String, String, String>,
        user: () -> String,
        mode: () -> String
    ): Engine = Router(LocalEngine(ctx, user), Brain(cfg, user), mode)
}
