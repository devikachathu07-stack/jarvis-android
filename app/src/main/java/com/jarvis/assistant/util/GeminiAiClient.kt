package com.jarvis.assistant.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object GeminiAiClient {

    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"

    private val FALLBACK_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-helium",
        "gemini-3.6-flash",
        "gemini-2.5-flash-lite"
    )

    private const val SYSTEM_PROMPT =
        "You are Jarvis, a concise, helpful English voice assistant running on an Android phone. " +
            "Answer in 1 to 3 short, natural spoken sentences without markdown, bullet lists, or emojis."

    suspend fun ask(
        apiKey: String,
        question: String,
        model: String = DEFAULT_MODEL
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Add your free Gemini API key in Jarvis Settings to use AI answers.")
            )
        }
        val cleanQuestion = question
            .trim()
            .replace(Regex("^(?:hey|ok|okay|hi|hello)?\\s*jarvis[,\\s]+", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleanQuestion.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty question."))
        }

        val normalizedPreferred = model.trim()
            .ifEmpty { DEFAULT_MODEL }
            .let { if (it == "gemini-2.5-flash" || it == "gemini-2.0-flash") DEFAULT_MODEL else it }

        val modelsToTry = (listOf(normalizedPreferred) + FALLBACK_MODELS).distinct()
        var lastError: Exception? = null

        for (candidateModel in modelsToTry) {
            val result = callModel(cleanKey, cleanQuestion, candidateModel)
            if (result.isSuccess) {
                return@withContext result
            }
            val err = result.exceptionOrNull() as? ApiCallException
            if (err != null && err.retryableWithNextModel) {
                lastError = err
                continue
            }
            return@withContext Result.failure(result.exceptionOrNull() ?: Exception("AI request failed."))
        }

        Result.failure(lastError ?: Exception("Could not reach AI service. Check internet or API key."))
    }

    suspend fun testConnection(apiKey: String, model: String = DEFAULT_MODEL): Result<String> {
        return ask(apiKey, "Say exactly: Jarvis online and ready.", model)
    }

    private class ApiCallException(
        message: String,
        val retryableWithNextModel: Boolean
    ) : Exception(message)

    private fun callModel(
        apiKey: String,
        question: String,
        modelName: String
    ): Result<String> {
        // First try with minimal thinking config (fastest on Gemini 3.5+ / Helium),
        // and fall back cleanly without thinkingConfig if an older model rejects it.
        val firstAttempt = executeHttp(apiKey, question, modelName, includeThinkingConfig = true)
        if (firstAttempt.isSuccess) return firstAttempt

        val errMsg = firstAttempt.exceptionOrNull()?.message.orEmpty().lowercase()
        val thinkingRejected = errMsg.contains("thinking") || errMsg.contains("invalid_argument") ||
            errMsg.contains("unknown name")
        if (thinkingRejected) {
            return executeHttp(apiKey, question, modelName, includeThinkingConfig = false)
        }
        return firstAttempt
    }

    private fun executeHttp(
        apiKey: String,
        question: String,
        modelName: String,
        includeThinkingConfig: Boolean
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/" +
                    "$modelName:generateContent"
            )
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9000
                readTimeout = 20000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val genConfig = JSONObject().apply {
                put("maxOutputTokens", 1024)
                if (includeThinkingConfig && !modelName.startsWith("gemini-2.5")) {
                    put(
                        "thinkingConfig",
                        JSONObject().put("thinkingLevel", "MINIMAL")
                    )
                }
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
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", question))
                            )
                    )
                )
                put("generationConfig", genConfig)
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val apiMsg = try {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val cleanMsg = if (apiMsg.isNotBlank()) apiMsg else "AI request failed (HTTP $code)."
                val retryNext = code == 404 || code == 429 ||
                    cleanMsg.contains("deprecated", ignoreCase = true) ||
                    cleanMsg.contains("no longer available", ignoreCase = true) ||
                    cleanMsg.contains("not found", ignoreCase = true) ||
                    cleanMsg.contains("not supported", ignoreCase = true) ||
                    cleanMsg.contains("quota", ignoreCase = true)
                return Result.failure(ApiCallException("$modelName: $cleanMsg", retryNext))
            }

            val json = JSONObject(body)
            val parts = json
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")

            val textBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    // Skip internal thinking tokens so Jarvis never speaks raw thoughts
                    if (part.optBoolean("thought", false)) continue
                    val t = part.optString("text", "")
                    if (t.isNotBlank()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append(' ')
                        textBuilder.append(t.trim())
                    }
                }
            }

            val answer = textBuilder.toString()
                .replace(Regex("[*_`#]+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (answer.isNotEmpty()) {
                Result.success(answer)
            } else {
                Result.failure(ApiCallException("Empty AI response from $modelName.", true))
            }
        } catch (e: Exception) {
            Result.failure(ApiCallException(e.message ?: "Network error.", false))
        } finally {
            conn?.disconnect()
        }
    }
}
