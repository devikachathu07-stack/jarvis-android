package com.jarvis.assistant.voice

import android.content.Context
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.jarvis.assistant.data.PreferencesManager
import java.util.Locale

class OfflineTtsManager(
    context: Context,
    private val prefs: PreferencesManager
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    @Volatile
    private var ready = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            val result = engine.setLanguage(Locale.US)
            if (result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                preferOfflineVoice(engine)
                engine.setSpeechRate(1.0f)
                engine.setPitch(1.0f)
                ready = true
            } else {
                // Fallback to default English if US pack missing
                engine.language = Locale.ENGLISH
                ready = true
            }
        }
    }

    private fun preferOfflineVoice(engine: TextToSpeech) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val offlineVoice: Voice? = engine.voices?.firstOrNull { voice ->
                    !voice.isNetworkConnectionRequired &&
                        voice.locale.language.equals("en", ignoreCase = true)
                }
                if (offlineVoice != null) {
                    engine.voice = offlineVoice
                }
            } catch (_: Exception) {
                // Keep default voice
            }
        }
    }

    fun speak(text: String, flush: Boolean = true) {
        if (!prefs.ttsEnabled || !ready || text.isBlank()) return
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        tts?.speak(text, mode, null, "jarvis_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        ready = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
