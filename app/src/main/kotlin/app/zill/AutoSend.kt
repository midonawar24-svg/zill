package app.zill

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** بيضغط زر "إرسال" في واتساب بعد ما التطبيق يفتح المحادثة والرسالة مكتوبة (لو إنت شغّلته من إمكانية الوصول) */
class AutoSend : AccessibilityService() {
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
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
