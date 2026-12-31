package com.jarvis.assistant.data

import java.util.concurrent.CopyOnWriteArrayList

data class WhatsAppMessage(
    val sender: String,
    val text: String,
    val timestamp: Long,
    val packageName: String,
    val isGroup: Boolean = false
)

object NotificationRepository {

    private const val MAX_MESSAGES = 30
    private val messages = CopyOnWriteArrayList<WhatsAppMessage>()

    fun addMessage(msg: WhatsAppMessage) {
        if (msg.text.isBlank()) return
        // Avoid adding exact consecutive duplicates from WhatsApp summary updates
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

    fun getRecentMessages(limit: Int = 5): List<WhatsAppMessage> {
        return messages.take(limit)
    }

    fun getMessagesFrom(senderQuery: String, limit: Int = 5): List<WhatsAppMessage> {
        val q = senderQuery.trim().lowercase()
        return messages.filter { it.sender.lowercase().contains(q) }.take(limit)
    }

    fun getLatestMessage(): WhatsAppMessage? = messages.firstOrNull()

    fun getCount(): Int = messages.size

    fun clear() {
        messages.clear()
    }
}
