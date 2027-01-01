package com.jarvis.assistant.voice

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.jarvis.assistant.data.PreferencesManager
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class OfflineTtsManager(
    context: Context,
    private val prefs: PreferencesManager
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()

    @Volatile
    private var ready = false

    @Volatile
    var isSpeakingNow: Boolean = false
        private set

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts ?: return
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                }

                override fun onDone(utteranceId: String?) {
                    isSpeakingNow = false
                    fireCallback(utteranceId)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    isSpeakingNow = false
                    fireCallback(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    isSpeakingNow = false
                    fireCallback(utteranceId)
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    isSpeakingNow = false
                    fireCallback(utteranceId)
                }
            })

            val result = engine.setLanguage(Locale.US)
            if (result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                preferOfflineVoice(engine)
                engine.setSpeechRate(1.08f)
                engine.setPitch(1.0f)
                ready = true
            } else {
                engine.language = Locale.ENGLISH
                ready = true
            }
        }
    }

    private fun fireCallback(utteranceId: String?) {
        if (utteranceId == null) return
        val cb = callbacks.remove(utteranceId) ?: return
        mainHandler.post { cb.invoke() }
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

    fun speak(text: String, flush: Boolean = true, onDone: (() -> Unit)? = null) {
        if (!prefs.ttsEnabled || !ready || text.isBlank()) {
            onDone?.let { mainHandler.post(it) }
            return
        }
        val id = "jarvis_${System.currentTimeMillis()}_${(Math.random() * 1000).toInt()}"
        if (onDone != null) {
            callbacks[id] = onDone
        }
        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val rc = tts?.speak(text, mode, null, id) ?: TextToSpeech.ERROR
        if (rc == TextToSpeech.ERROR && onDone != null) {
            callbacks.remove(id)
            mainHandler.post(onDone)
        }
    }

    fun stop() {
        isSpeakingNow = false
        callbacks.clear()
        tts?.stop()
    }

    fun shutdown() {
        ready = false
        isSpeakingNow = false
        callbacks.clear()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
