package com.jarvis.assistant.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class AgentAction(
    val action: String, // click, type, scroll_down, scroll_up, back, home, done
    val target: String = "",
    val text: String = "",
    val speak: String = ""
)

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
        val cleanQuestion = question
            .trim()
            .replace(Regex("^(?:hey|ok|okay|hi|hello)?\\s*jarvis[,\\s]+", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleanQuestion.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty question."))
        }
        val parts = JSONArray().put(JSONObject().put("text", cleanQuestion))
        executeWithFallback(apiKey, model, SYSTEM_PROMPT, parts)
    }

    suspend fun askWithImage(
        apiKey: String,
        prompt: String,
        jpegBase64: String,
        model: String = DEFAULT_MODEL
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim().ifEmpty {
            "Briefly describe what you see on this screen in 2 short sentences."
        }
        val parts = JSONArray()
            .put(JSONObject().put("text", cleanPrompt))
            .put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", jpegBase64)
                )
            )
        executeWithFallback(apiKey, model, SYSTEM_PROMPT, parts)
    }

    suspend fun translateSiEn(
        apiKey: String,
        inputText: String,
        model: String = DEFAULT_MODEL
    ): Result<String> = withContext(Dispatchers.IO) {
        val sys = "You are a live Sinhala-English translator. If the input is in Sinhala, translate it to natural English. " +
            "If the input is in English, translate it to natural Sinhala. Output ONLY the translated sentence."
        val parts = JSONArray().put(JSONObject().put("text", inputText.trim()))
        executeWithFallback(apiKey, model, sys, parts)
    }

    suspend fun askAgentStep(
        apiKey: String,
        goal: String,
        uiElementsJson: String,
        stepNumber: Int,
        model: String = DEFAULT_MODEL
    ): Result<AgentAction> = withContext(Dispatchers.IO) {
        val sys = "You are an Android UI automation agent. Given the user's goal and visible UI elements, " +
            "return ONLY valid JSON (no markdown) with keys: action (click|type|scroll_down|scroll_up|back|home|done), " +
            "target (exact visible label to click), text (text to type if action=type), speak (short status sentence)."
        val prompt = "Goal: $goal\nStep: $stepNumber/5\nVisible UI:\n$uiElementsJson"
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        val res = executeWithFallback(apiKey, model, sys, parts)
        res.mapCatching { raw ->
            val cleaned = raw.trim()
                .removePrefix("```json").removePrefix("```")
                .removeSuffix("```").trim()
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            val jsonStr = if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
            val obj = JSONObject(jsonStr)
            AgentAction(
                action = obj.optString("action", "done").lowercase(),
                target = obj.optString("target", ""),
                text = obj.optString("text", ""),
                speak = obj.optString("speak", "Done.")
            )
        }
    }

    suspend fun testConnection(apiKey: String, model: String = DEFAULT_MODEL): Result<String> {
        return ask(apiKey, "Say exactly: Jarvis online and ready.", model)
    }

    private suspend fun executeWithFallback(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userParts: JSONArray
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Add your free Gemini API key in Jarvis Settings to use AI features.")
            )
        }

        val normalizedPreferred = model.trim()
            .ifEmpty { DEFAULT_MODEL }
            .let { if (it == "gemini-2.5-flash" || it == "gemini-2.0-flash") DEFAULT_MODEL else it }

        val modelsToTry = (listOf(normalizedPreferred) + FALLBACK_MODELS).distinct()
        var lastError: Exception? = null

        for (candidateModel in modelsToTry) {
            val result = callModel(cleanKey, systemPrompt, userParts, candidateModel)
            if (result.isSuccess) return@withContext result
            val err = result.exceptionOrNull() as? ApiCallException
            if (err != null && err.retryableWithNextModel) {
                lastError = err
                continue
            }
            return@withContext Result.failure(result.exceptionOrNull() ?: Exception("AI request failed."))
        }

        Result.failure(lastError ?: Exception("Could not reach AI service. Check internet or API key."))
    }

    private class ApiCallException(
        message: String,
        val retryableWithNextModel: Boolean
    ) : Exception(message)

    private fun callModel(
        apiKey: String,
        systemPrompt: String,
        userParts: JSONArray,
        modelName: String
    ): Result<String> {
        val firstAttempt = executeHttp(apiKey, systemPrompt, userParts, modelName, includeThinkingConfig = true)
        if (firstAttempt.isSuccess) return firstAttempt

        val errMsg = firstAttempt.exceptionOrNull()?.message.orEmpty().lowercase()
        val thinkingRejected = errMsg.contains("thinking") || errMsg.contains("invalid_argument") ||
            errMsg.contains("unknown name")
        if (thinkingRejected) {
            return executeHttp(apiKey, systemPrompt, userParts, modelName, includeThinkingConfig = false)
        }
        return firstAttempt
    }

    private fun executeHttp(
        apiKey: String,
        systemPrompt: String,
        userParts: JSONArray,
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
                readTimeout = 25000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }

            val genConfig = JSONObject().apply {
                put("maxOutputTokens", 1024)
                if (includeThinkingConfig && !modelName.startsWith("gemini-2.5")) {
                    put("thinkingConfig", JSONObject().put("thinkingLevel", "MINIMAL"))
                }
            }

            val payload = JSONObject().apply {
                put(
                    "system_instruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
                put(
                    "contents",
                    JSONArray().put(JSONObject().put("role", "user").put("parts", userParts))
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

            if (answer.isNotEmpty()) Result.success(answer)
            else Result.failure(ApiCallException("Empty AI response from $modelName.", true))
        } catch (e: Exception) {
            Result.failure(ApiCallException(e.message ?: "Network error.", false))
        } finally {
            conn?.disconnect()
        }
    }
}
