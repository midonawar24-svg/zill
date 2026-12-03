package app.zill

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class UpdateInfo(val code: Int, val tag: String, val assetUrl: String, val size: Long)

/** تحديث التطبيق تلقائيا من Releases بتاعة جيت هاب */
object Updater {
    fun repo(p: SharedPreferences): String {
        val r = p.getString("gh_repo", "") ?: ""
        return if (r.isNotBlank()) r.trim() else BuildConfig.GH_REPO
    }

    fun token(p: SharedPreferences): String = (p.getString("gh_token", "") ?: "").trim()

    fun currentCode(ctx: Context): Int {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode.toInt() else pi.versionCode
    }

    fun latest(repo: String, token: String): UpdateInfo? {
        val c = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (token.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $token")
        val code = c.responseCode
        if (code == 404) throw RuntimeException("مفيش إصدارات منشورة، أو الريبو خاص ومحتاج توكن")
        if (code !in 200..299) throw RuntimeException("HTTP $code")
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        val tag = j.getString("tag_name")
        val vc = Regex("\\d+").find(tag)?.value?.toIntOrNull() ?: return null
        val assets = j.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk")) return UpdateInfo(vc, tag, a.getString("url"), a.getLong("size"))
        }
        return null
    }

    /** التنزيل بيمشي على الـ redirect بإيده عشان الـ token ما يتبعتش للسيرفر التاني */
    fun download(info: UpdateInfo, token: String, dest: File, onPct: (Int) -> Unit) {
        var url = info.assetUrl
        var auth = token.isNotBlank()
        var hops = 0
        while (true) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 20000
            c.readTimeout = 30000
            c.setRequestProperty("Accept", "application/octet-stream")
            if (auth) c.setRequestProperty("Authorization", "Bearer $token")
            val code = c.responseCode
            if (code in 300..399) {
                url = c.getHeaderField("Location") ?: throw RuntimeException("redirect من غير عنوان")
                auth = false
                if (++hops > 5) throw RuntimeException("redirects كتير")
                continue
            }
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            val total = if (c.contentLengthLong > 0) c.contentLengthLong else info.size
            val part = File(dest.path + ".part")
            var done = 0L
            var last = -1
            c.inputStream.use { ins ->
                FileOutputStream(part).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = ins.read(buf)
                        if (r < 0) break
                        out.write(buf, 0, r)
                        done += r
                        if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; onPct(p) } }
                    }
                }
            }
            if (total > 0 && done < total) throw RuntimeException("التنزيل اتقطع")
            dest.delete()
            if (!part.renameTo(dest)) throw RuntimeException("ما قدرتش أحفظ التحديث")
            return
        }
    }

    /** تثبيت عن طريق PackageInstaller. من أندرويد 12 التحديثات اللي بعد كده ممكن تتثبت من غير ضغطة */
    fun install(ctx: Context, f: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        if (Build.VERSION.SDK_INT >= 31)
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            f.inputStream().use { ins ->
                s.openWrite("zill", 0, f.length()).use { out ->
                    ins.copyTo(out)
                    s.fsync(out)
                }
            }
            val intent = Intent(ctx, InstallReceiver::class.java).setAction("app.zill.INSTALL_RESULT")
            val pend = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(pend.intentSender)
        }
    }

    fun notify(ctx: Context, title: String, text: String, pi: PendingIntent?) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("upd", "تحديثات ظل", NotificationManager.IMPORTANCE_HIGH))
        val b = Notification.Builder(ctx, "upd")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title).setContentText(text).setAutoCancel(true)
        if (pi != null) b.setContentIntent(pi)
        nm.notify(2, b.build())
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val conf: Intent? = if (Build.VERSION.SDK_INT >= 33)
                    i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else i.getParcelableExtra(Intent.EXTRA_INTENT)
                if (conf != null) {
                    conf.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val pi = PendingIntent.getActivity(ctx, 7, conf, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    Updater.notify(ctx, "تحديث ظل جاهز", "اضغط هنا عشان تثبّته", pi)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> Updater.notify(ctx, "فشل تثبيت التحديث", i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "", null)
        }
    }
}
