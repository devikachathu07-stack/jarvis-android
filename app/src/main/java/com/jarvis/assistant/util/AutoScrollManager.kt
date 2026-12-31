package com.jarvis.assistant.util

import android.os.Handler
import android.os.Looper
import com.jarvis.assistant.commands.SwipeDirection
import com.jarvis.assistant.service.VoiceControlAccessibilityService

object AutoScrollManager {

    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    var isScrolling: Boolean = false
        private set

    private var intervalMs = 2600L

    private val scrollRunnable = object : Runnable {
        override fun run() {
            if (!isScrolling) return
            val service = VoiceControlAccessibilityService.instance
            if (service == null) {
                isScrolling = false
                return
            }
            service.performSwipe(SwipeDirection.DOWN)
            handler.postDelayed(this, intervalMs)
        }
    }

    fun start(speed: String = "normal"): String {
        val service = VoiceControlAccessibilityService.instance
            ?: return "Enable Accessibility Service to use auto-scrolling."
        intervalMs = when (speed.lowercase()) {
            "slow" -> 4200L
            "fast" -> 1400L
            else -> 2600L
        }
        isScrolling = true
        handler.removeCallbacks(scrollRunnable)
        service.performSwipe(SwipeDirection.DOWN)
        handler.postDelayed(scrollRunnable, intervalMs)
        return "Auto-scroll started ($speed). Say stop scrolling anytime."
    }

    fun stop(): String {
        isScrolling = false
        handler.removeCallbacks(scrollRunnable)
        return "Auto-scroll stopped."
    }
}
