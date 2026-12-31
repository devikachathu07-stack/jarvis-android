package com.jarvis.assistant.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.jarvis.assistant.JarvisApp
import kotlin.math.abs

object ClapFinderManager {

    private const val SAMPLE_RATE = 16000
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    var isActive: Boolean = false
        private set

    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    fun start(context: Context, onFound: (() -> Unit)? = null): String {
        val ctx = context.applicationContext
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return "Microphone permission is required for Clap Finder."
        }
        if (isActive) {
            return "Clap finder is already active. Clap twice to find me."
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf
            )
        } catch (_: Exception) {
            return "Could not start microphone for Clap Finder."
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return "Microphone busy. Try Clap Finder again in a moment."
        }

        audioRecord = recorder
        isActive = true
        workerThread = Thread {
            val buffer = ShortArray(1024)
            var lastClapAt = 0L
            var clapCount = 0
            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) continue

                    var maxAmp = 0
                    var sum = 0L
                    for (i in 0 until read) {
                        val a = abs(buffer[i].toInt())
                        if (a > maxAmp) maxAmp = a
                        sum += a
                    }
                    val avg = sum.toDouble() / read
                    // Sharp transient energy peak characteristic of a hand clap
                    val isClapPeak = maxAmp > 18_500 && avg > 900.0 && (maxAmp / (avg + 1.0)) > 4.2
                    val now = System.currentTimeMillis()
                    if (isClapPeak && (now - lastClapAt) > 220L) {
                        if (now - lastClapAt <= 1300L) {
                            clapCount++
                        } else {
                            clapCount = 1
                        }
                        lastClapAt = now

                        if (clapCount >= 2) {
                            clapCount = 0
                            handler.post {
                                onPhoneFound(ctx)
                                onFound?.invoke()
                            }
                            break
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                stopInternal()
            }
        }.apply {
            name = "JarvisClapFinder"
            start()
        }

        return "Clap finder enabled. Clap twice anytime to find your phone."
    }

    private fun onPhoneFound(context: Context) {
        DeviceControlHelper.setFlashlight(context, true)
        EmergencySosHelper.startAlarmSiren(context)
        JarvisApp.instance.tts.speak("I am right here!", flush = true)
        // Stop siren and flashlight automatically after 6 seconds
        handler.postDelayed({
            EmergencySosHelper.stopAlarmSiren()
            DeviceControlHelper.setFlashlight(context, false)
        }, 6000L)
    }

    fun stop(): String {
        stopInternal()
        EmergencySosHelper.stopAlarmSiren()
        return "Clap finder stopped."
    }

    private fun stopInternal() {
        isActive = false
        try {
            audioRecord?.stop()
            audioRecord?.release()
        } catch (_: Exception) {
        } finally {
            audioRecord = null
            workerThread = null
        }
    }
}
