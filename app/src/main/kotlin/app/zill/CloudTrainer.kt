package app.zill

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * بيدرّب النموذج لوحده من غير ما تلمس حاجة:
 * 1) بيصدّر بيانات التدريب  2) يرفعها لمستودع خاص على Hugging Face
 * 3) يبعت سكربت لـ Kaggle (GPU مجاني) يدرّب ويحوّل النموذج ويرفعه تاني على Hugging Face
 * 4) يستنى النتيجة، ينزّل ملف .litertlm ويركّبه كمحرك أوفلاين (TrainedModel).
 * محتاج: توكن Hugging Face (صلاحية كتابة) + حساب Kaggle (واسم المستخدم والتوكن).
 */
object CloudTrainer {
    @Volatile var running = false
    private const val HF = "https://huggingface.co"
    /** (النموذج الأساسي، الوصف). الأكبر أذكى بس أبطأ على التليفون وبياخد تدريب أطول. الافتراضي 1.5B */
    val BASES = listOf(
        "Qwen/Qwen2.5-0.5B-Instruct" to "صغير وسريع (0.5B) - تدريب حوالي ساعة",
        "Qwen/Qwen2.5-1.5B-Instruct" to "أكبر وأذكى (1.5B) - تدريب ساعتين تقريبا، ورد أبطأ شوية على التليفون"
    )
    fun base(p: android.content.SharedPreferences): String {
        val v = p.getString("train_base", BASES[1].first) ?: BASES[1].first
        return if (BASES.any { it.first == v }) v else BASES[1].first
    }
    const val MIN_EXAMPLES = 300

    private fun say(s: String) = Learner.say(s)

    private fun req(method: String, url: String, headers: Map<String, String>, body: ByteArray? = null, timeout: Int = 60000): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = timeout
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setFixedLengthStreamingMode(body.size); c.outputStream.use { it.write(body) } }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader(Charsets.UTF_8)?.readText() ?: ""
        return Pair(code, txt)
    }

    /** تنزيل ملف من Hugging Face: الـ redirect بنتابعه بإيدينا من غير ما نبعت التوكن للـ CDN (S3 بيرفض الهيدر ده) */
    private fun download(url: String, token: String, out: File, progress: (Long) -> Unit = {}) {
        var u = url; var auth = true
        for (hop in 0..5) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 20000; c.readTimeout = 60000
            if (auth) c.setRequestProperty("Authorization", "Bearer $token")
            val code = c.responseCode
            if (code in 300..399) { u = URL(URL(u), c.getHeaderField("Location")).toString(); auth = false; continue }
            if (code !in 200..299) throw RuntimeException("تنزيل فشل HTTP $code")
            c.inputStream.use { i -> out.outputStream().use { o ->
                val buf = ByteArray(1 shl 16); var tot = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); tot += n; progress(tot) }
            } }
            return
        }
        throw RuntimeException("redirects كتير")
    }

    private fun kaggleAuth(user: String, key: String): String =
        if (key.startsWith("KGAT_")) "Bearer $key" else "Basic " + Base64.encodeToString("$user:$key".toByteArray(), Base64.NO_WRAP)

    /** حالة الـ kernel على Kaggle (queued / running / complete / error) وسبب الفشل لو فيه */
    private fun kaggleStatus(user: String, key: String): Pair<String, String>? = try {
        val r = req("GET", "https://www.kaggle.com/api/v1/kernels/status?userName=$user&kernelSlug=zill-trainer",
            mapOf("Authorization" to kaggleAuth(user, key), "Accept" to "application/json"), null, 30000)
        if (r.first in 200..299) {
            val o = JSONObject(r.second)
            Pair(o.optString("status", "").lowercase(), o.optString("failureMessage", ""))
        } else null
    } catch (e: Exception) { null }

    /** آخر سطور لوج الـ kernel */
    private fun kaggleLog(user: String, key: String): String = try {
        val r = req("GET", "https://www.kaggle.com/api/v1/kernels/output?userName=$user&kernelSlug=zill-trainer",
            mapOf("Authorization" to kaggleAuth(user, key), "Accept" to "application/json"), null, 60000)
        val raw = JSONObject(r.second).optString("log", "")
        val txt = try {
            val a = JSONArray(raw)
            (0 until a.length()).joinToString("") { a.getJSONObject(it).optString("data", "") }
        } catch (e: Exception) { raw }
        if (txt.isBlank()) "اللوج فاضي. افتح رابط Kaggle وشوف تبويب Logs" else "آخر اللوج:\n" + txt.takeLast(1200)
    } catch (e: Exception) { "مقدرتش أقرا اللوج. افتح رابط Kaggle وشوفه" }

    fun ready(ctx: Context): String? {
        val p = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
        if ((p.getString("hf_token", "") ?: "").isBlank()) return "محتاج توكن Hugging Face (إعداد التدريب السحابي)"
        if ((p.getString("kg_user", "") ?: "").isBlank() || (p.getString("kg_key", "") ?: "").isBlank()) return "محتاج اسم مستخدم وتوكن Kaggle (إعداد التدريب السحابي)"
        return null
    }

    fun run(ctx: Context) {
        if (running) return
        running = true
        val app = ctx.applicationContext
        val prefs = app.getSharedPreferences("zill", Context.MODE_PRIVATE)
        try {
            ready(app)?.let { say("⚠ $it"); return }
            if (!Council.hasNet(app)) { say("⚠ النت فاصل، التدريب السحابي محتاج نت"); return }
            val hf = prefs.getString("hf_token", "")!!.trim()
            val kgUser = prefs.getString("kg_user", "")!!.trim()
            val kgKey = prefs.getString("kg_key", "")!!.trim()
            val hfH = mapOf("Authorization" to "Bearer $hf")

            // 1) البيانات (من غير محادثاتك الشخصية إلا لو انت فعّلت ده)
            say("☁ 1/6 بجهّز بيانات التدريب")
            val sw = StringWriter()
            val sys = localSys("صاحبي")
            val box = IntArray(1)
            var exErr: Throwable? = null
            val exT = Thread {
                try {
                    box[0] = Know.of(app).exportJsonl(sys, sw, prefs.getBoolean("train_convo", false)) +
                        CmdGen.export(app, sys, sw) + MindExport.write(sys, sw) + BigCorpus.write(sys, sw)
                } catch (t: Throwable) { exErr = t }
            }
            exT.start(); exT.join(40_000)
            if (exT.isAlive) { say("⚠ تصدير البيانات علّق أكتر من 40 ثانية. اقفل التطبيق تماماً وافتحه وجرب تاني"); return }
            exErr?.let { say("⚠ تصدير البيانات فشل: ${it.javaClass.simpleName} ${it.message}"); return }
            val n = box[0]
            if (n < MIN_EXAMPLES) { say("⚠ عندي $n مثال بس. محتاج $MIN_EXAMPLES على الأقل (شغّل التعلّم في الخلفية وولّد أمثلة أوامر الأول)"); return }
            val data = sw.toString().toByteArray(Charsets.UTF_8)
            if (data.size > 25_000_000) { say("⚠ البيانات كبيرة (${data.size / 1_000_000} ميجا)، قلّل العدد"); return }
            say("   $n مثال (${data.size / 1000} ك.ب)")

            // 2) حسابك على Hugging Face
            say("☁ 2/6 بتأكد من حساب Hugging Face")
            val who = req("GET", "$HF/api/whoami-v2", hfH)
            if (who.first != 200) { say("⚠ توكن Hugging Face مرفوض (${who.first})"); return }
            val hfUser = JSONObject(who.second).getString("name")

            // 3) المستودعات (خاصة) + رفع البيانات
            say("☁ 3/6 برفع البيانات لمستودع خاص: $hfUser/zill-train")
            for ((name, type) in listOf("zill-train" to "dataset", "zill-model" to "model")) {
                val r = req("POST", "$HF/api/repos/create", hfH + ("Content-Type" to "application/json"),
                    JSONObject().put("name", name).put("type", type).put("private", true).toString().toByteArray())
                if (r.first !in listOf(200, 201, 409)) { say("⚠ إنشاء مستودع $name فشل (${r.first}): ${r.second.take(150)}"); return }
            }
            val nd = JSONObject().put("key", "header").put("value", JSONObject().put("summary", "zill train data")).toString() + "\n" +
                JSONObject().put("key", "file").put("value", JSONObject().put("path", "train.jsonl")
                    .put("content", Base64.encodeToString(data, Base64.NO_WRAP)).put("encoding", "base64")).toString() + "\n"
            val up = req("POST", "$HF/api/datasets/$hfUser/zill-train/commit/main", hfH + ("Content-Type" to "application/x-ndjson"), nd.toByteArray(), 180000)
            if (up.first !in 200..299) { say("⚠ رفع البيانات فشل (${up.first}): ${up.second.take(200)}"); return }

            // 4) سكربت Kaggle
            val run = System.currentTimeMillis().toString()
            val script = app.assets.open("kernel_train.py").bufferedReader(Charsets.UTF_8).readText()
                .replace("__HF_TOKEN__", hf).replace("__HF_USER__", hfUser).replace("__RUN_ID__", run).replace("__BASE__", base(prefs))
            say("☁ 4/6 بشغّل التدريب على Kaggle (GPU مجاني) على نموذج ${base(prefs).substringAfter('/')}")
            val body = JSONObject().put("slug", "$kgUser/zill-trainer").put("newTitle", "zill trainer").put("text", script)
                .put("language", "python").put("kernelType", "script").put("isPrivate", true)
                .put("enableGpu", true).put("enableInternet", true).put("machineShape", "NvidiaTeslaT4").toString()
            val kp = req("POST", "https://www.kaggle.com/api/v1/kernels/push",
                mapOf("Authorization" to kaggleAuth(kgUser, kgKey), "Content-Type" to "application/json", "Accept" to "application/json"), body.toByteArray(), 120000)
            val err = try { JSONObject(kp.second).optString("error", "") + JSONObject(kp.second).optString("errorNew", "") } catch (e: Exception) { "" }
            if (kp.first !in 200..299 || err.isNotBlank()) {
                say("⚠ Kaggle رفض الطلب (${kp.first}): ${(err.ifBlank { kp.second }).take(250)}")
                say("   لو الرسالة عن GPU: فعّل التحقق برقم التليفون في حساب Kaggle (Settings ← Phone verification)")
                return
            }
            say("   اتبعت. رابط المتابعة: https://www.kaggle.com/code/$kgUser/zill-trainer")

            // 5) استنى النتيجة (بنسأل Hugging Face لو الملفات ظهرت)
            say("☁ 5/6 مستني التدريب والتحويل (ممكن ساعة أو أكتر). تقدر تقفل الشاشة")
            val t0 = System.currentTimeMillis()
            var tick = 0
            var lastSt = ""
            var kgDone = 0
            Thread.sleep(20_000)
            kaggleStatus(kgUser, kgKey)?.let {
                lastSt = it.first; say("   Kaggle: ${it.first}")
                if (it.first.contains("error") || it.first.contains("cancel")) {
                    say("⛔ Kaggle رفض الشغل فوراً: ${it.second}\n" + kaggleLog(kgUser, kgKey)); return
                }
            }
            while (System.currentTimeMillis() - t0 < 4 * 3600_000L) {
                if (Learner.stopFlag) { say("⏹ وقفت المتابعة. Kaggle ممكن يكون لسه شغال"); return }
                Thread.sleep(60_000)
                if (!Council.hasNet(app)) continue
                val files = try {
                    val r = req("GET", "$HF/api/models/$hfUser/zill-model/tree/main", hfH)
                    val a = JSONArray(r.second); (0 until a.length()).map { a.getJSONObject(it).optString("path") }
                } catch (e: Exception) { emptyList() }
                if ("error_$run.txt" in files) {
                    val f = File(app.cacheDir, "err.txt"); download("$HF/$hfUser/zill-model/resolve/main/error_$run.txt", hf, f)
                    say("⛔ التدريب فشل على Kaggle:\n" + f.readText().takeLast(900)); return
                }
                if ("done_$run.json" in files && "zill_$run.litertlm" in files) break
                val ks = kaggleStatus(kgUser, kgKey)
                if (ks != null) {
                    if (ks.first != lastSt) { lastSt = ks.first; say("   Kaggle: ${ks.first}") }
                    if (ks.first.contains("error") || ks.first.contains("cancel")) {
                        say("⛔ Kaggle وقّف الشغل: ${ks.first} ${ks.second}\n" + kaggleLog(kgUser, kgKey)); return
                    }
                    if (ks.first.contains("complete") && ++kgDone >= 3) {
                        say("⛔ Kaggle خلّص بس مفيش نموذج اترفع على Hugging Face.\n" + kaggleLog(kgUser, kgKey)); return
                    }
                }
                if (++tick % 10 == 0) say("   لسه شغال... (${(System.currentTimeMillis() - t0) / 60000} دقيقة)")
                if (tick == 25 && files.isEmpty()) say("   بقالي 25 دقيقة من غير أي ظهور. افتح رابط Kaggle وشوف الـ log")
            }
            if (System.currentTimeMillis() - t0 >= 4 * 3600_000L) { say("⚠ عدّت 4 ساعات من غير نتيجة. شوف Kaggle"); return }

            // 6) تنزيل وتركيب
            say("☁ 6/6 بنزّل النموذج المتدرّب")
            val tmp = File(app.filesDir, "zill_lm.part")
            var last = 0L
            download("$HF/$hfUser/zill-model/resolve/main/zill_$run.litertlm", hf, tmp) { b -> if (b - last > 50_000_000) { last = b; say("   نزل ${b / 1_000_000} ميجا") } }
            if (tmp.length() < 50_000_000L) { say("⚠ الملف صغير غريب (${tmp.length()} بايت)"); tmp.delete(); return }
            val dst = TrainedModel.file(app)
            TrainedModel.reload()
            dst.delete(); tmp.renameTo(dst)
            prefs.edit().putString("trained_run", run).apply()
            say("✅ النموذج المتدرّب اتركّب (${dst.length() / 1_000_000} ميجا). هيتجرّب أول رد أوفلاين")
        } catch (e: Throwable) {
            say("⚠ التدريب السحابي وقع: ${e.javaClass.simpleName} ${e.message}")
        } finally { running = false }
    }
}
