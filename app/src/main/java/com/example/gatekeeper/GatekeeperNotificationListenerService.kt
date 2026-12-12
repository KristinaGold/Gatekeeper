package com.example.gatekeeper

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/**
 * Listens for incoming messaging notifications (WhatsApp, SMS, RCS, Telegram, etc.)
 * and forwards them to [ForegroundMessageBus] ONLY while Gatekeeper is in the foreground.
 */
class GatekeeperNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName == packageName) return

        val extras = notification.extras ?: return
        val fallbackTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()

        // 1. Prefer AndroidX MessagingStyle (used by WhatsApp, Google Messages, Samsung Messages, etc.)
        val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (messagingStyle != null && messagingStyle.messages.isNotEmpty()) {
            val latest = messagingStyle.messages.last()
            val sender = latest.person?.name?.toString()?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val body = latest.text?.toString().orEmpty()
            if (sender.isNotBlank() && body.isNotBlank()) {
                ForegroundMessageBus.dispatchIfForeground(sender, body)
                return
            }
        }

        // 2. Fallback to standard EXTRA_TITLE + EXTRA_BIG_TEXT / EXTRA_TEXT / EXTRA_TEXT_LINES
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        val body = when {
            !textLines.isNullOrEmpty() -> textLines.last().toString()
            else -> (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        }

        if (fallbackTitle.isNotBlank() && body.isNotBlank()) {
            ForegroundMessageBus.dispatchIfForeground(fallbackTitle, body)
        }
    }
}
