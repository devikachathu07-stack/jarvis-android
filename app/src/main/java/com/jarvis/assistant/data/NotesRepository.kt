package com.jarvis.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class VoiceNote(
    val text: String,
    val timestamp: Long
)

object NotesRepository {

    private const val PREFS_NAME = "jarvis_notes_prefs"
    private const val KEY_NOTES = "notes_json"
    private const val MAX_NOTES = 50

    fun addNote(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val list = getNotes(context).toMutableList()
        list.add(0, VoiceNote(clean, System.currentTimeMillis()))
        while (list.size > MAX_NOTES) {
            list.removeAt(list.lastIndex)
        }
        save(context, list)
    }

    fun getNotes(context: Context): List<VoiceNote> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_NOTES, "[]") ?: "[]"
        val out = mutableListOf<VoiceNote>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(VoiceNote(obj.optString("text", ""), obj.optLong("ts", 0L)))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun deleteLastNote(context: Context): VoiceNote? {
        val list = getNotes(context).toMutableList()
        if (list.isEmpty()) return null
        val removed = list.removeAt(0)
        save(context, list)
        return removed
    }

    fun clearAll(context: Context) {
        save(context, emptyList())
    }

    private fun save(context: Context, list: List<VoiceNote>) {
        val arr = JSONArray()
        for (note in list) {
            arr.put(JSONObject().put("text", note.text).put("ts", note.timestamp))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_NOTES, arr.toString())
            .apply()
    }
}
