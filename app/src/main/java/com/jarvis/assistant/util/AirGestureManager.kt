package com.jarvis.assistant.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

interface AirGestureListener {
    fun onAirWave()
    fun onDoubleShake()
    fun onFlipFaceDown()
    fun onDoubleChop()
}

/**
 * 100% offline, 0-MB-extra-RAM sensor gesture controller:
 * - Proximity Air-Wave (wave hand over top bezel)
 * - Double Shake (toggle flashlight)
 * - Flip Face-Down (mute & sleep)
 * - Double Chop (open camera)
 */
class AirGestureManager(
    context: Context,
    private val listener: AirGestureListener
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var registered = false
    private var nearEnteredAt = 0L
    private var lastWaveAt = 0L

    private var lastShakeAt = 0L
    private var shakeCount = 0

    private var lastChopAt = 0L
    private var chopCount = 0

    private var faceDownSince = 0L
    private var lastFlipFiredAt = 0L

    fun start() {
        if (registered || sensorManager == null) return
        proximitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        registered = true
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        try {
            sensorManager.unregisterListener(this)
        } catch (_: Exception) {
        }
        registered = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()

        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                val maxRange = proximitySensor?.maximumRange ?: 5f
                val isNear = event.values[0] < (maxRange * 0.5f).coerceAtMost(4f)
                if (isNear) {
                    if (nearEnteredAt == 0L) nearEnteredAt = now
                } else {
                    if (nearEnteredAt > 0L) {
                        val dwell = now - nearEnteredAt
                        nearEnteredAt = 0L
                        // Quick hand wave (40ms - 650ms) triggers air-wave action!
                        if (dwell in 40L..650L && (now - lastWaveAt) > 900L) {
                            lastWaveAt = now
                            listener.onAirWave()
                        }
                    }
                }
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val mag = sqrt(x * x + y * y + z * z)

                // 1. Shake detection (strong total acceleration spike)
                if (mag > 22.0f && (now - lastShakeAt) > 250L) {
                    if (now - lastShakeAt < 900L) {
                        shakeCount++
                    } else {
                        shakeCount = 1
                    }
                    lastShakeAt = now
                    if (shakeCount >= 2) {
                        shakeCount = 0
                        listener.onDoubleShake()
                    }
                }

                // 2. Chop detection (sharp lateral X-axis motion)
                if (abs(x) > 18.0f && abs(y) < 12.0f && (now - lastChopAt) > 240L) {
                    if (now - lastChopAt < 850L) {
                        chopCount++
                    } else {
                        chopCount = 1
                    }
                    lastChopAt = now
                    if (chopCount >= 2) {
                        chopCount = 0
                        listener.onDoubleChop()
                    }
                }

                // 3. Flip Face-Down (phone lying flat facing downward: z < -8.8)
                if (z < -8.8f && abs(x) < 3.0f && abs(y) < 3.0f) {
                    if (faceDownSince == 0L) faceDownSince = now
                    if ((now - faceDownSince) > 1100L && (now - lastFlipFiredAt) > 6000L) {
                        lastFlipFiredAt = now
                        listener.onFlipFaceDown()
                    }
                } else {
                    faceDownSince = 0L
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
