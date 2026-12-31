package com.jarvis.assistant.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.jarvis.assistant.data.NotificationRepository
import com.jarvis.assistant.data.WhatsAppMessage

class WhatsAppNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
    }

    override fun onListenerDisconnected() {
        isConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg != WHATSAPP_PKG && pkg != WHATSAPP_BUSINESS_PKG) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        // Ignore ongoing call/backup notifications or group summary duplicates
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: return

        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: return

        val cleanSender = title.trim()
        val cleanText = text.trim()

        // Skip generic status lines
        if (cleanText.isEmpty() ||
            cleanText.equals("Checking for new messages", ignoreCase = true) ||
            cleanText.matches(Regex("^\\d+ new messages?$", RegexOption.IGNORE_CASE)) ||
            cleanText.equals("Ongoing voice call", ignoreCase = true)
        ) {
            return
        }

        val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        NotificationRepository.addMessage(
            WhatsAppMessage(
                sender = cleanSender,
                text = cleanText,
                timestamp = sbn.postTime,
                packageName = pkg,
                isGroup = isGroup
            )
        )

        // Save notification RemoteInput reply action for hands-free reply without opening WhatsApp
        notification.actions?.forEach { action ->
            val ri = action.remoteInputs?.firstOrNull()
            val pi = action.actionIntent
            if (ri != null && pi != null) {
                NotificationRepository.saveReplyAction(cleanSender, pi, ri)
            }
        }

        // Hands-free auto-read while Driving Mode is active
        try {
            val app = com.jarvis.assistant.JarvisApp.instance
            if (app.prefs.drivingModeActive && app.prefs.ttsEnabled) {
                app.tts.speak("WhatsApp from $cleanSender: $cleanText", flush = false)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val WHATSAPP_PKG = "com.whatsapp"
        private const val WHATSAPP_BUSINESS_PKG = "com.whatsapp.w4b"

        @Volatile
        var isConnected: Boolean = false
            private set
    }
}
