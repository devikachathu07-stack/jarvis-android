package com.jarvis.assistant.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Local Wi-Fi PC / Laptop remote control client.
 * Talks directly to the optional companion/jarvis_pc_bridge.py script over LAN (no internet needed).
 */
object PcBridgeClient {

    suspend fun sendCommand(
        baseUrl: String,
        action: String,
        arg: String = "",
        pin: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Set your PC Bridge URL in Jarvis Settings first (e.g. http://192.168.1.50:5055).")
            )
        }
        val normalizedBase = if (cleanBase.startsWith("http://") || cleanBase.startsWith("https://")) {
            cleanBase
        } else {
            "http://$cleanBase"
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$normalizedBase/command")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                if (pin.isNotBlank()) {
                    setRequestProperty("X-Jarvis-Pin", pin.trim())
                }
            }

            val payload = JSONObject()
                .put("action", action)
                .put("arg", arg)

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
                it.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code in 200..299) {
                val msg = try {
                    JSONObject(body).optString("message", "Command sent to PC.")
                } catch (_: Exception) {
                    "Command sent to PC."
                }
                Result.success(msg)
            } else {
                Result.failure(Exception("PC Bridge error (HTTP $code): ${body.take(120)}"))
            }
        } catch (e: Exception) {
            Result.failure(Exception("Could not reach PC Bridge on Wi-Fi: ${e.message}"))
        } finally {
            conn?.disconnect()
        }
    }
}
