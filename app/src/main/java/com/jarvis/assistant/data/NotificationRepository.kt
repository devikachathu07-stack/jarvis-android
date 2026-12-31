package com.jarvis.assistant.data

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.CopyOnWriteArrayList

data class WhatsAppMessage(
    val sender: String,
    val text: String,
    val timestamp: Long,
    val packageName: String,
    val isGroup: Boolean = false
)

data class ReplyActionEntry(
    val sender: String,
    val pendingIntent: PendingIntent,
    val remoteInput: RemoteInput,
    val timestamp: Long
)

object NotificationRepository {

    private const val MAX_MESSAGES = 30
    private val messages = CopyOnWriteArrayList<WhatsAppMessage>()
    private val replyActions = CopyOnWriteArrayList<ReplyActionEntry>()

    fun addMessage(msg: WhatsAppMessage) {
        if (msg.text.isBlank()) return
        val last = messages.firstOrNull()
        if (last != null && last.sender.equals(msg.sender, ignoreCase = true) &&
            last.text == msg.text && (msg.timestamp - last.timestamp) < 5_000L
        ) {
            return
        }
        messages.add(0, msg)
        while (messages.size > MAX_MESSAGES) {
            messages.removeAt(messages.lastIndex)
        }
    }

    fun saveReplyAction(sender: String, pendingIntent: PendingIntent, remoteInput: RemoteInput) {
        replyActions.removeAll { it.sender.equals(sender, ignoreCase = true) }
        replyActions.add(0, ReplyActionEntry(sender, pendingIntent, remoteInput, System.currentTimeMillis()))
        while (replyActions.size > 15) {
            replyActions.removeAt(replyActions.lastIndex)
        }
    }

    fun sendQuickReply(context: Context, senderFilter: String?, replyText: String): Pair<Boolean, String> {
        val entry = if (!senderFilter.isNullOrBlank()) {
            val q = senderFilter.trim().lowercase()
            replyActions.firstOrNull { it.sender.lowercase().contains(q) }
        } else {
            replyActions.firstOrNull()
        } ?: return Pair(
            false,
            if (senderFilter.isNullOrBlank()) "No recent WhatsApp notification to reply to."
            else "No recent WhatsApp notification from $senderFilter to reply to."
        )

        return try {
            val intent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(entry.remoteInput.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(arrayOf(entry.remoteInput), intent, bundle)
            entry.pendingIntent.send(context, 0, intent)
            Pair(true, "Replied to ${entry.sender}: $replyText")
        } catch (_: Exception) {
            Pair(false, "Could not send quick reply to ${entry.sender}.")
        }
    }

    fun getRecentMessages(limit: Int = 5): List<WhatsAppMessage> = messages.take(limit)

    fun getMessagesFrom(senderQuery: String, limit: Int = 5): List<WhatsAppMessage> {
        val q = senderQuery.trim().lowercase()
        return messages.filter { it.sender.lowercase().contains(q) }.take(limit)
    }

    fun getLatestMessage(): WhatsAppMessage? = messages.firstOrNull()

    fun getCount(): Int = messages.size

    fun clear() {
        messages.clear()
        replyActions.clear()
    }
}
