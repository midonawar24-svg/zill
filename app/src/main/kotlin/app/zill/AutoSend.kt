package app.zill

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** بيضغط زر "إرسال" في واتساب بعد ما التطبيق يفتح المحادثة والرسالة مكتوبة (لو إنت شغّلته من إمكانية الوصول) */
class AutoSend : AccessibilityService() {
    private val h = Handler(Looper.getMainLooper())
    private val tick: Runnable = Runnable { GemBridge.onEvent(this); h.postDelayed(tick, 1000L) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        GemBridge.svc = this
        h.postDelayed(tick, 1000L)
    }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        if (GemBridge.svc === this) GemBridge.svc = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (GemBridge.active) { GemBridge.onEvent(this); return }
        if (SystemClock.elapsedRealtime() > Bus.sendUntil) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        var target: AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByViewId("$pkg:id/send")?.firstOrNull()
        if (target == null) {
            for (key in listOf("إرسال", "Send")) {
                target = root.findAccessibilityNodeInfosByText(key)
                    ?.firstOrNull { it.contentDescription?.toString() == key }
                if (target != null) break
            }
        }
        var n: AccessibilityNodeInfo? = target
        while (n != null && !n.isClickable) n = n.parent
        if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Bus.sendUntil = 0L
            Bus.status = "اتبعتت"
        }
    }

    override fun onInterrupt() {}
}
