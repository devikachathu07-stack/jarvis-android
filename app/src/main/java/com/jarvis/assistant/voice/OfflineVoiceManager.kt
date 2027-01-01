package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.PreferencesManager

interface VoiceCallback {
    fun onListeningStarted()
    fun onPartialResult(text: String)
    fun onFinalResult(text: String)
    fun onRmsChanged(rmsdB: Float)
    fun onError(errorCode: Int, message: String)
}

class OfflineVoiceManager(
    private val context: Context,
    private val prefs: PreferencesManager,
    private val callback: VoiceCallback
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private var recognizerBusyCount = 0

    @Volatile
    var isListening: Boolean = false
        private set

    fun startListening(continuousPassive: Boolean = false) {
        mainHandler.post {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                callback.onError(
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    "Microphone permission is required."
                )
                return@post
            }

            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                callback.onError(
                    SpeechRecognizer.ERROR_CLIENT,
                    "No speech recognition service available on this device."
                )
                return@post
            }

            // Reuse existing SpeechRecognizer instance to skip 300-800ms binder setup latency!
            var recognizer = speechRecognizer
            if (recognizer == null) {
                recognizer = try {
                    SpeechRecognizer.createSpeechRecognizer(context).also {
                        it.setRecognitionListener(createListener())
                    }
                } catch (e: Exception) {
                    callback.onError(
                        SpeechRecognizer.ERROR_CLIENT,
                        "Failed to start speech recognizer: ${e.message}"
                    )
                    return@post
                }
                speechRecognizer = recognizer
            } else if (isListening) {
                try {
                    recognizer.cancel()
                } catch (_: Exception) {
                }
                isListening = false
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, prefs.preferOfflineSpeech)
                // Ultra-snappy silence endpoints (~3x faster offline response!)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (continuousPassive) 650L else 520L
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (continuousPassive) 500L else 380L
                )
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 550L)
            }

            try {
                isListening = true
                recognizer.let {
                    it?.startListening(intent)
                }
                callback.onListeningStarted()
            } catch (e: Exception) {
                isListening = false
                destroyInternal()
                callback.onError(
                    SpeechRecognizer.ERROR_CLIENT,
                    "Could not listen: ${e.message}"
                )
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            isListening = false
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    fun destroy() {
        mainHandler.post { destroyInternal() }
    }

    private fun destroyInternal() {
        isListening = false
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
            // Ignore cleanup errors
        } finally {
            speechRecognizer = null
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isListening = true
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            callback.onRmsChanged(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            isListening = false
        }

        override fun onError(error: Int) {
            isListening = false
            if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_AUDIO) {
                destroyInternal()
            } else if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                recognizerBusyCount++
                if (recognizerBusyCount >= 2) {
                    recognizerBusyCount = 0
                    destroyInternal()
                }
            }
            val msg = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "No speech matched."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission needed."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Offline English pack missing. Download it in Settings."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy."
                SpeechRecognizer.ERROR_SERVER -> "Speech engine error."
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    "Offline English language pack not installed."
                else -> "Voice error ($error)."
            }
            callback.onError(error, msg)
        }

        override fun onResults(results: Bundle?) {
            isListening = false
            recognizerBusyCount = 0
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            if (best.isNotEmpty()) {
                callback.onFinalResult(best)
            } else {
                callback.onError(SpeechRecognizer.ERROR_NO_MATCH, "No speech matched.")
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) {
                callback.onPartialResult(text)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
