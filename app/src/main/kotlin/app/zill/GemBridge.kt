package app.zill

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * بيكلّم تطبيق جيميناي المتسطّب على التليفون عن طريق خدمة إمكانية الوصول (AutoSend):
 * يفتح التطبيق، يكتب السؤال، يضغط إرسال، يستنى الرد يخلص، يقراه ويرجع لظل.
 * تجريبي: بيعتمد على شكل شاشة جيميناي، وممكن يتكسر لو جوجل غيّرتها.
 */
object GemBridge {
    const val PKG = "com.google.android.apps.bard"

    @Volatile var active = false
    @Volatile var dump = ""
    @Volatile private var state = 0          // 1 بدور على خانة الكتابة، 2 بدور على زر الإرسال، 3 مستني الرد، 4 خلص
    @Volatile private var question = ""
    @Volatile private var answer: String? = null
    @Volatile private var latch: CountDownLatch? = null
    @Volatile private var baseline: Set<String> = emptySet()
    @Volatile private var startedAt = 0L
    @Volatile private var sentAt = 0L
    @Volatile private var lastChange = 0L
    @Volatile private var lastSig = ""
    private val askLock = Any()

    fun installed(ctx: Context): Boolean = ctx.packageManager.getLaunchIntentForPackage(PKG) != null

    fun serviceOn(ctx: Context): Boolean {
        val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(ctx.packageName + "/")
    }

    /** بيتنادى من thread خلفي. بيرجّع رد جيميناي أو بيرمي استثناء بسبب الفشل */
    fun ask(ctx: Context, q: String): String = synchronized(askLock) {
        val app = ctx.applicationContext
        val launch = app.packageManager.getLaunchIntentForPackage(PKG) ?: throw RuntimeException("تطبيق جيميناي مش متسطّب")
        val l = CountDownLatch(1)
        latch = l; question = q; answer = null; state = 1; dump = ""; lastSig = ""; baseline = emptySet()
        startedAt = SystemClock.elapsedRealtime(); sentAt = 0L; lastChange = 0L
        active = true
        try {
            app.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            val ok = l.await(110, TimeUnit.SECONDS)
            val a = answer
            if (!ok || a.isNullOrBlank()) {
                throw RuntimeException(
                    when (state) {
                        1 -> "ما لقيتش خانة الكتابة في جيميناي (ممكن يكون طالب تسجيل دخول أو شاشة تانية)"
                        2 -> "ما لقيتش زر الإرسال في جيميناي"
                        3 -> "جيميناي ما خلّصش رد في الوقت"
                        else -> "مفيش رد"
                    }
                )
            }
            a ?: ""
        } finally {
            val st = state
            active = false
            state = 0
            if (st != 4) {
                try { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch (e: Exception) {}
            }
        }
    }

    /** بيتنادى من خدمة إمكانية الوصول (مع كل حدث وكل ثانية) */
    fun onEvent(svc: AccessibilityService) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        if (state == 1 && now - startedAt > 30_000) { latch?.countDown(); return }
        val root = svc.rootInActiveWindow ?: return
        if (root.packageName?.toString() != PKG) return
        when (state) {
            1 -> {
                val et = findEditable(root)
                if (et != null) {
                    baseline = texts(root).toSet()
                    val args = Bundle()
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, question)
                    if (et.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { state = 2; lastChange = now }
                }
            }
            2 -> {
                val b = findSend(root)
                if (b != null && click(b)) { state = 3; sentAt = now; lastChange = now; lastSig = "" }
                else if (now - lastChange > 20_000) latch?.countDown()
            }
            3 -> {
                val cur = newTexts(root)
                val sig = cur.joinToString("\u0001")
                if (sig != lastSig) { lastSig = sig; lastChange = now }
                if (!hasStop(root) && cur.isNotEmpty() && now - lastChange > 3000 && now - sentAt > 4000) {
                    answer = cur.joinToString(" ")
                    state = 4
                    latch?.countDown()
                    try {
                        svc.startActivity(Intent(svc, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } catch (e: Exception) {}
                } else if (now - sentAt > 100_000) latch?.countDown()
            }
        }
        if (state in 1..3) dump = describe(root)
    }

    private fun walk(n: AccessibilityNodeInfo?, depth: Int, f: (AccessibilityNodeInfo) -> Unit) {
        if (n == null || depth > 40) return
        f(n)
        for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1, f)
    }

    private fun label(n: AccessibilityNodeInfo): String =
        ((n.contentDescription?.toString() ?: "") + " " + (n.text?.toString() ?: "")).lowercase()

    private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var r: AccessibilityNodeInfo? = null
        walk(root, 0) { if (r == null && it.isEditable) r = it }
        return r
    }

    private fun findSend(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var r: AccessibilityNodeInfo? = null
        walk(root, 0) {
            if (r == null) {
                val l = label(it)
                if ((l.contains("send") || l.contains("إرسال") || l.contains("ارسال") || l.contains("submit")) && !l.contains("stop")) r = it
            }
        }
        return r
    }

    private fun click(n: AccessibilityNodeInfo): Boolean {
        var x: AccessibilityNodeInfo? = n
        while (x != null && !x.isClickable) x = x.parent
        return x?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    private fun hasStop(root: AccessibilityNodeInfo): Boolean {
        var r = false
        walk(root, 0) { val l = label(it); if (l.contains("stop") || l.contains("إيقاف") || l.contains("ايقاف")) r = true }
        return r
    }

    private fun texts(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        walk(root, 0) { val t = it.text?.toString()?.trim() ?: ""; if (t.isNotEmpty()) out.add(t) }
        return out
    }

    private fun newTexts(root: AccessibilityNodeInfo): List<String> {
        val qh = question.take(25)
        return texts(root).filter { it !in baseline && it.length >= 2 && !it.contains(qh) && !question.startsWith(it.take(30)) }.distinct()
    }

    private fun describe(root: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        var n = 0
        walk(root, 0) {
            if (n < 45) {
                val c = (it.className?.toString() ?: "").substringAfterLast('.')
                val t = (it.text?.toString() ?: "").take(40)
                val d = (it.contentDescription?.toString() ?: "").take(40)
                if (t.isNotEmpty() || d.isNotEmpty() || it.isEditable || it.isClickable) {
                    sb.append(c).append(" | ").append(t).append(" | ").append(d)
                        .append(if (it.isEditable) " [edit]" else "").append(if (it.isClickable) " [click]" else "").append("\n")
                    n++
                }
            }
        }
        return sb.toString()
    }
}
