package com.jarvis.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class MemoryEntry(
    val key: String,
    val value: String,
    val timestamp: Long
)

/**
 * Hardware-backed AES-256-GCM encrypted long-term memory vault stored 100% locally on device.
 * Zero extra dependencies, zero cloud upload, instant offline recall.
 */
object MemoryVaultRepository {

    private const val PREFS_NAME = "jarvis_memory_vault"
    private const val KEY_DATA = "vault_enc"
    private const val KEYSTORE_ALIAS = "jarvis_vault_aes_key"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun saveMemory(context: Context, key: String, value: String) {
        val cleanKey = key.trim()
        val cleanVal = value.trim()
        if (cleanKey.isEmpty() || cleanVal.isEmpty()) return
        val list = getAllMemories(context).toMutableList()
        list.removeAll { it.key.equals(cleanKey, ignoreCase = true) }
        list.add(0, MemoryEntry(cleanKey, cleanVal, System.currentTimeMillis()))
        persist(context, list.take(100))
    }

    fun recall(context: Context, query: String): List<MemoryEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return getAllMemories(context).take(5)
        val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
        return getAllMemories(context).filter { entry ->
            val hay = "${entry.key} ${entry.value}".lowercase()
            hay.contains(q) || (tokens.isNotEmpty() && tokens.all { hay.contains(it) })
        }
    }

    fun getAllMemories(context: Context): List<MemoryEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enc = prefs.getString(KEY_DATA, null) ?: return emptyList()
        val plain = decrypt(enc) ?: return emptyList()
        val out = mutableListOf<MemoryEntry>()
        try {
            val arr = JSONArray(plain)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(
                    MemoryEntry(
                        key = obj.optString("k", ""),
                        value = obj.optString("v", ""),
                        timestamp = obj.optLong("t", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_DATA).apply()
    }

    private fun persist(context: Context, list: List<MemoryEntry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(JSONObject().put("k", e.key).put("v", e.value).put("t", e.timestamp))
        }
        val enc = encrypt(arr.toString()) ?: return
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DATA, enc).apply()
    }

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    KEYSTORE_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private fun encrypt(plain: String): String? {
        return try {
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun decrypt(encoded: String): String? {
        return try {
            val parts = encoded.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ct = Base64.decode(parts[1], Base64.NO_WRAP)
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
