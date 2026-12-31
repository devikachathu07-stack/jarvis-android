package com.jarvis.assistant.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiAiClient {

    private const val SYSTEM_PROMPT =
        "You are Jarvis, a concise, helpful English voice assistant running on an Android phone. " +
            "Answer in 1 to 3 short, natural spoken sentences without markdown, bullet lists, or emojis."

    suspend fun ask(
        apiKey: String,
        question: String,
        model: String = "gemini-2.5-flash"
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Add your free Gemini API key in Jarvis Settings to use AI answers.")
            )
        }
        val cleanQuestion = question.trim()
        if (cleanQuestion.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty question."))
        }

        val modelsToTry = listOf(model.trim().ifEmpty { "gemini-2.5-flash" }, "gemini-2.0-flash").distinct()
        var lastError: Exception? = null

        for (candidateModel in modelsToTry) {
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        "$candidateModel:generateContent?key=$cleanKey"
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                val payload = JSONObject().apply {
                    put(
                        "system_instruction",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT))
                        )
                    )
                    put(
                        "contents",
                        JSONArray().put(
                            JSONObject().put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", cleanQuestion))
                            )
                        )
                    )
                    put(
                        "generationConfig",
                        JSONObject()
                            .put("maxOutputTokens", 180)
                            .put("temperature", 0.5)
                    )
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                conn.disconnect()

                if (code == 404 && candidateModel != modelsToTry.last()) {
                    lastError = Exception("Model $candidateModel unavailable.")
                    continue
                }
                if (code !in 200..299) {
                    val msg = try {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    return@withContext Result.failure(
                        Exception(if (msg.isNotBlank()) msg else "AI request failed (HTTP $code).")
                    )
                }

                val json = JSONObject(body)
                val answer = json
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    ?.trim()
                    .orEmpty()

                if (answer.isNotEmpty()) {
                    val spoken = answer
                        .replace(Regex("[*_`#]+"), "")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    return@withContext Result.success(spoken)
                } else {
                    lastError = Exception("Empty AI response.")
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        Result.failure(lastError ?: Exception("Could not reach AI service. Check internet."))
    }
}
