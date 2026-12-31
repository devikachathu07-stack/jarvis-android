package com.jarvis.assistant.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactMatch(
    val name: String,
    val phoneNumber: String
)

object ContactHelper {

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun findContact(context: Context, query: String): ContactMatch? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null

        // If user spoke a raw phone number, return it directly
        val digitsOnly = trimmed.replace(Regex("[\\s\\-().]"), "")
        if (digitsOnly.matches(Regex("^\\+?\\d{3,15}$"))) {
            return ContactMatch(name = trimmed, phoneNumber = digitsOnly)
        }

        if (!hasContactsPermission(context)) return null

        val normalizedQuery = trimmed.lowercase()
        var bestMatch: ContactMatch? = null
        var bestScore = -1

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx =
                    cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx =
                    cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                    val rawNum = if (numIdx >= 0) cursor.getString(numIdx) ?: "" else ""
                    val num = rawNum.replace(Regex("[\\s\\-()]"), "")
                    if (name.isBlank() || num.isBlank()) continue

                    val lowerName = name.lowercase()
                    val score = when {
                        lowerName == normalizedQuery -> 100
                        lowerName.startsWith(normalizedQuery) -> 80
                        lowerName.split(" ").any { it == normalizedQuery } -> 75
                        lowerName.split(" ").any { it.startsWith(normalizedQuery) } -> 65
                        lowerName.contains(normalizedQuery) -> 50
                        normalizedQuery.contains(lowerName) -> 40
                        else -> -1
                    }
                    if (score > bestScore) {
                        bestScore = score
                        bestMatch = ContactMatch(name = name, phoneNumber = num)
                        if (score == 100) break
                    }
                }
            }
        } catch (_: SecurityException) {
            return null
        } catch (_: Exception) {
            return null
        }

        return bestMatch
    }

    fun formatForWhatsApp(rawNumber: String): String {
        val cleaned = rawNumber.replace(Regex("[^+\\d]"), "")
        return when {
            cleaned.startsWith("+") -> cleaned.removePrefix("+")
            cleaned.startsWith("00") -> cleaned.removePrefix("00")
            // Sri Lanka local mobile format convenience (07xxxxxxxx -> 947xxxxxxxx)
            cleaned.startsWith("0") && cleaned.length == 10 -> "94" + cleaned.substring(1)
            else -> cleaned
        }
    }
}
