package app.zill

import android.content.Context
import android.content.SharedPreferences
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import java.io.File

const val DEF_MODEL_URL =
    "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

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

    @Synchronized
    fun reset() {
        try { llm?.close() } catch (e: Throwable) {}
        llm = null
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

    private fun prompt(text: String): String {
        val sys = "أنت ظل، مساعد صوتي بيتكلم مع ${user()} بالعربي المصري. رد بجملة أو اتنين قصيرين من غير رموز ولا قوائم. " +
            "لو مش عارف قول مش عارف."
        val q = clip(text, 300)
        val h = ArrayList(hist.takeLast(4))
        while (true) {
            val sb = StringBuilder("<|im_start|>system\n$sys<|im_end|>\n")
            for ((r, t) in h) sb.append("<|im_start|>$r\n${clip(t, 200)}<|im_end|>\n")
            sb.append("<|im_start|>user\n$q<|im_end|>\n<|im_start|>assistant\n")
            if (sb.length <= 1300 || h.isEmpty()) return sb.toString()
            h.removeAt(0)
        }
    }

    override fun ask(text: String): String {
        val p = prompt(text)
        val raw = synchronized(LocalLlm) { LocalLlm.get(ctx).generateResponse(p) }
        val out = raw.replace("<|im_end|>", "").replace("<|endoftext|>", "")
            .replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim()
        if (out.isEmpty()) throw RuntimeException("النموذج رجّع رد فاضي")
        hist.add(Pair("user", text))
        hist.add(Pair("assistant", out))
        while (hist.size > 8) hist.removeAt(0)
        return out
    }
}

/**
 * بيختار المحرك: "auto" = أوفلاين لو مركّب وإلا أونلاين، "local" = أوفلاين أولا، "online" = أونلاين أولا.
 * ولو الأول فشل بيجرّب التاني.
 */
class Router(private val local: Engine, private val online: Engine, private val mode: () -> String) : Engine {
    override fun enabled(): Boolean = local.enabled() || online.enabled()

    override fun ask(text: String): String {
        val order = if (mode() == "online") listOf(online, local) else listOf(local, online)
        var last: Throwable? = null
        for (e in order) {
            if (!e.enabled()) continue
            try { return e.ask(text) } catch (t: Throwable) { last = t }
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

    /** كل الـ lambdas بتتقرأ وقت الاستخدام (مش وقت الإنشاء) عشان نقدر نعمله قبل ما الـ Context يجهز */
    fun create(
        ctx: Context,
        cfg: () -> Triple<String, String, String>,
        user: () -> String,
        mode: () -> String
    ): Engine = Router(LocalEngine(ctx, user), Brain(cfg, user), mode)
}
