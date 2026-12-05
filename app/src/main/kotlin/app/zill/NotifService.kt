package app.zill

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    private val apps = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "com.facebook.orca", "org.telegram.messenger",
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging"
    )

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category != Notification.CATEGORY_MESSAGE && sbn.packageName !in apps) return
        val e = n.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        if (text.isBlank() || title.isBlank()) return
        if (Regex("^\\d+ (new )?messages?", RegexOption.IGNORE_CASE).containsMatchIn(text)) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (x: Exception) { sbn.packageName.substringAfterLast('.') }
        val act = n.actions?.firstOrNull { x -> x.remoteInputs?.isNotEmpty() == true }
        Bus.service?.onIncoming(Msg(title, text.take(300), app, act))
    }
}
