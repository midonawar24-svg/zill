package app.zill

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import com.google.ai.edge.litertlm.Engine as LmEngine

/** النموذج اللي ظل درّب نفسه (ملف .litertlm) بيتشغّل بـ LiteRT-LM على التليفون من غير نت */
object TrainedModel {
    fun file(ctx: Context): File = File(ctx.applicationContext.filesDir, "zill_lm.litertlm")
    fun installed(ctx: Context): Boolean = file(ctx).let { it.exists() && it.length() > 50_000_000L }

    @Volatile private var eng: LmEngine? = null

    @Synchronized
    private fun get(ctx: Context): LmEngine {
        eng?.let { return it }
        val e = LmEngine(EngineConfig(modelPath = file(ctx).absolutePath, backend = Backend.CPU(), cacheDir = ctx.cacheDir.path))
        e.initialize()
        eng = e
        return e
    }

    @Synchronized
    fun reload() { try { eng?.close() } catch (e: Throwable) {}; eng = null }

    @Synchronized
    fun generate(ctx: Context, system: String, text: String): String {
        val e = get(ctx)
        e.createConversation(ConversationConfig(systemInstruction = Contents.of(system))).use { c ->
            return c.sendMessage(text).toString()
        }
    }
}

class TrainedEngine(private val ctx: Context, private val user: () -> String) : Engine {
    override fun enabled(): Boolean = TrainedModel.installed(ctx)
    override fun ask(text: String): String =
        TrainedModel.generate(ctx, localSys(user()), text.take(400))
            .replace(Regex("[*#`_>]"), "").replace(Regex("\\s+"), " ").trim()
}
