package com.jarvis.assistant.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class JarvisMacro(
    val name: String,
    val steps: List<String> // Voice command strings executed sequentially
)

object MacroRepository {

    private const val PREFS_NAME = "jarvis_macros_prefs"
    private const val KEY_MACROS = "macros_json"

    fun saveMacro(context: Context, name: String, steps: List<String>) {
        val cleanName = name.trim().lowercase()
        val cleanSteps = steps.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanName.isEmpty() || cleanSteps.isEmpty()) return
        val map = getMacros(context).associateBy { it.name.lowercase() }.toMutableMap()
        map[cleanName] = JarvisMacro(name.trim(), cleanSteps)
        persist(context, map.values.toList())
    }

    fun getMacros(context: Context): List<JarvisMacro> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MACROS, "[]") ?: "[]"
        val out = mutableListOf<JarvisMacro>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name", "")
                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = mutableListOf<String>()
                for (j in 0 until stepsArr.length()) {
                    val s = stepsArr.optString(j, "")
                    if (s.isNotBlank()) steps.add(s)
                }
                if (name.isNotBlank() && steps.isNotEmpty()) {
                    out.add(JarvisMacro(name, steps))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun findMacro(context: Context, query: String): JarvisMacro? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return null
        val list = getMacros(context)
        return list.firstOrNull { it.name.lowercase() == q }
            ?: list.firstOrNull { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) }
    }

    fun deleteMacro(context: Context, name: String): Boolean {
        val list = getMacros(context)
        val filtered = list.filterNot { it.name.equals(name.trim(), ignoreCase = true) }
        return if (filtered.size != list.size) {
            persist(context, filtered)
            true
        } else false
    }

    private fun persist(context: Context, list: List<JarvisMacro>) {
        val arr = JSONArray()
        for (m in list) {
            val stepsArr = JSONArray()
            m.steps.forEach { stepsArr.put(it) }
            arr.put(JSONObject().put("name", m.name).put("steps", stepsArr))
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MACROS, arr.toString())
            .apply()
    }
}
