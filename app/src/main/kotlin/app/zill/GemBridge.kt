package app.zill

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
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
    /** جيميناي ممكن يفتح من تطبيقه أو من تطبيق جوجل (حسب الموبايل) */
    val PKGS = setOf("com.google.android.apps.bard", "com.google.android.googlequicksearchbox")

    /** التطبيق اللي بنكلّمه: جيميناي أو شات جي بي تي */
    class Tgt(val name: String, val launchPkg: String, val pkgs: Set<String>)
    val GEMINI = Tgt("جيميناي", PKG, PKGS)
    val CHATGPT = Tgt("شات جي بي تي", "com.openai.chatgpt", setOf("com.openai.chatgpt"))
    val CLAUDE = Tgt("كلود", "com.anthropic.claude", setOf("com.anthropic.claude"))
    @Volatile var cur: Tgt = GEMINI

    /** كل التطبيقات اللي ظل بيعرف يكلّمها */
    val ALL = listOf(GEMINI, CHATGPT, CLAUDE)
    fun anyInstalled(ctx: Context): Boolean = ALL.any { installed(ctx, it) }
    /** اسم المصدر اللي بيتسجل في الذاكرة */
    fun srcOf(t: Tgt): String = when { t === CHATGPT -> "chatgpt-app"; t === CLAUDE -> "claude-app"; else -> "gemini-app" }
    @Volatile private var limited = false

    /** التطبيق قال إن الفترة المجانية خلصت */
    class LimitReached(msg: String) : RuntimeException(msg)
    private val limitWords = listOf(
        "reached your limit", "reached the limit", "hit your limit", "usage limit", "limit reached",
        "حد الاستخدام", "وصلت للحد", "وصلت إلى الحد", "وصلت الى الحد"
    )
    private val uiWords = setOf("copy", "share", "like", "dislike", "regenerate", "read aloud", "good response", "bad response",
        "نسخ", "مشاركة", "chatgpt", "gemini", "claude", "كلود", "جيميناي")

    /** بيتحط من AutoSend لما الخدمة تشتغل */
    @Volatile var svc: AccessibilityService? = null
    /** MainActivity بتحدّثه: هل ظل شغال في وضع الشاشة المقسومة؟ */
    @Volatile var inMulti = false
    @Volatile var seenPkgs = ""
    @Volatile private var triedOpenField = 0L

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

    fun installed(ctx: Context): Boolean = installed(ctx, GEMINI)
    fun installed(ctx: Context, t: Tgt): Boolean = ctx.packageManager.getLaunchIntentForPackage(t.launchPkg) != null

    fun serviceOn(ctx: Context): Boolean {
        val s = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(ctx.packageName + "/")
    }

    /** بيتنادى من thread خلفي. بيرجّع رد جيميناي أو بيرمي استثناء بسبب الفشل */
    fun ask(ctx: Context, q: String, t: Tgt = GEMINI): String = synchronized(askLock) {
        val app = ctx.applicationContext
        val launch = app.packageManager.getLaunchIntentForPackage(t.launchPkg) ?: throw RuntimeException("${t.name} مش متسطّب")
        val l = CountDownLatch(1)
        cur = t; limited = false
        latch = l; question = q; answer = null; state = 1; dump = ""; lastSig = ""; baseline = emptySet()
        startedAt = SystemClock.elapsedRealtime(); sentAt = 0L; lastChange = 0L
        active = true
        try {
            // الشاشة المقسومة: ظل فوق وجيميناي تحت، والاتنين باينين
            if (!inMulti) {
                val ok = svc?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN) ?: false
                if (ok) { var w = 0; while (!inMulti && w < 30) { Thread.sleep(100); w++ }; Thread.sleep(600) }
            }
            val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                (if (inMulti) Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT else 0)
            app.startActivity(launch.addFlags(flags))
            val ok = l.await(110, TimeUnit.SECONDS)
            val a = answer
            if (limited) throw LimitReached("${t.name}: الفترة المجانية خلصت (وصلت للحد)")
            if (!ok || a.isNullOrBlank()) {
                throw RuntimeException(
                    when (state) {
                        1 -> "ما لقيتش خانة الكتابة في ${t.name} (ممكن يكون طالب تسجيل دخول أو شاشة تانية)"
                        2 -> "ما لقيتش زر الإرسال في ${t.name}"
                        3 -> "${t.name} ما خلّصش رد في الوقت"
                        else -> "مفيش رد"
                    }
                )
            }
            a ?: ""
        } finally {
            val st = state
            active = false
            state = 0
            if (st != 4 && !inMulti) {
                try { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)) } catch (e: Exception) {}
            }
        }
    }

    /** بيتنادى من خدمة إمكانية الوصول (مع كل حدث وكل ثانية) */
    fun onEvent(svc: AccessibilityService) {
        if (!active) return
        val now = SystemClock.elapsedRealtime()
        if (state == 1 && now - startedAt > 30_000) { latch?.countDown(); return }
        val root = gemRoot(svc) ?: return
        if (state in 1..3 && !limited) {
            val all = texts(root).joinToString(" ").lowercase()
            if (limitWords.any { all.contains(it) }) { limited = true; latch?.countDown(); return }
        }
        when (state) {
            1 -> {
                val et = findEditable(root)
                if (et != null) {
                    baseline = texts(root).toSet()
                    et.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    et.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    val args = Bundle()
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, question)
                    var done = et.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    if (!done) { // بديل: لصق من الحافظة
                        try {
                            val cm = svc.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("q", question))
                            done = et.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                        } catch (e: Exception) {}
                    }
                    if (done) { state = 2; lastChange = now }
                } else if (now - triedOpenField > 2500) {
                    // خانة الكتابة مش ظاهرة: جرّب تضغط على "اسأل جيميناي" / زر الكيبورد
                    triedOpenField = now
                    val opener = findOpener(root)
                    if (opener != null) click(opener)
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
                    answer = cur.filter { !LearnGuard.isBoilerplate(it) }.joinToString(" ")
                    state = 4
                    latch?.countDown()
                    if (!inMulti) try {
                        svc.startActivity(Intent(svc, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    } catch (e: Exception) {}
                } else if (now - sentAt > 100_000) latch?.countDown()
            }
        }
        if (state in 1..3) dump = "الحزم اللي شفتها: $seenPkgs\n" + describe(root)
    }

    /** بيدور على نافذة جيميناي بين كل النوافذ الظاهرة (مش بس النافذة النشطة) */
    private fun gemRoot(svc: AccessibilityService): AccessibilityNodeInfo? {
        val seen = StringBuilder()
        var found: AccessibilityNodeInfo? = null
        try {
            for (w in svc.windows) {
                val r = w.root ?: continue
                val pk = r.packageName?.toString() ?: ""
                seen.append(pk).append(" ")
                if (found == null && pk in cur.pkgs) found = r
            }
        } catch (e: Exception) {}
        if (found == null) {
            val r = svc.rootInActiveWindow
            if (r != null) {
                val pk = r.packageName?.toString() ?: ""
                seen.append("(active:").append(pk).append(")")
                if (pk in cur.pkgs) found = r
            }
        }
        seenPkgs = seen.toString().trim()
        return found
    }

    private fun findOpener(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var r: AccessibilityNodeInfo? = null
        walk(root, 0) {
            if (r == null) {
                val l = label(it)
                if (l.contains("ask gemini") || l.contains("ask anything") || l.contains("message chatgpt") || l.contains("type a prompt") || l.contains("enter a prompt") ||
                    l.contains("اسأل") || l.contains("اكتب") || l.contains("keyboard") || l.contains("type")) r = it
            }
        }
        return r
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
        walk(root, 0) { if (r == null && (it.isEditable || it.className?.toString()?.endsWith("EditText") == true)) r = it }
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
        return texts(root).filter { it !in baseline && it.length >= 2 && !it.contains(qh) && !question.startsWith(it.take(30)) && it.lowercase() !in uiWords }.distinct()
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
