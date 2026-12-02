package dev.cots.sms.ingest

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

class NotifyListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val s = sbn ?: return
        if (s.packageName == packageName) return

        val n = s.notification ?: return

        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        when (n.category) {
            Notification.CATEGORY_CALL,
            Notification.CATEGORY_MISSED_CALL,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SYSTEM,
            Notification.CATEGORY_SERVICE -> return
        }

        val ex = n.extras ?: return

        var sender = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var body = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val style = try {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        } catch (t: Throwable) {
            null
        }

        val last = style?.messages?.lastOrNull()
        if (last != null) {
            val t = last.text?.toString().orEmpty()
            val p = last.person?.name?.toString().orEmpty()
            if (t.isNotBlank()) body = t
            if (p.isNotBlank()) sender = p
        }

        if (body.isBlank()) {
            val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
            if (big.isNotBlank()) body = big
        }
        if (body.isBlank()) return

        Ingest.accept(
            ctx = applicationContext,
            source = "notif",
            pkg = s.packageName,
            sender = sender,
            body = body,
            ts = s.postTime,
            groupKey = s.key ?: s.packageName
        )
    }
}
