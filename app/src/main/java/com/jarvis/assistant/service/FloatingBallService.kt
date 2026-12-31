package com.jarvis.assistant.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.R
import com.jarvis.assistant.commands.CommandExecutor
import com.jarvis.assistant.commands.CommandProcessor
import com.jarvis.assistant.commands.SwipeDirection
import com.jarvis.assistant.commands.SystemAction
import com.jarvis.assistant.commands.VoiceCommand
import com.jarvis.assistant.data.PreferencesManager
import com.jarvis.assistant.ui.MainActivity
import com.jarvis.assistant.voice.OfflineVoiceManager
import com.jarvis.assistant.voice.VoiceCallback
import kotlin.math.abs

class FloatingBallService : Service(), VoiceCallback {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: PreferencesManager
    private lateinit var voiceManager: OfflineVoiceManager
    private lateinit var executor: CommandExecutor

    private val handler = Handler(Looper.getMainLooper())

    private var ballView: View? = null
    private var ballParams: WindowManager.LayoutParams? = null

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelStatusText: TextView? = null
    private var panelTranscriptText: TextView? = null
    private var panelMicBtn: ImageButton? = null

    private var hudView: View? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private var hudText: TextView? = null
    private var hudDot: View? = null

    private var isPanelOpen = false
    private var lastTapTime = 0L
    private var longPressRunnable: Runnable? = null
    private var hideHudRunnable: Runnable? = null
    private var pulseAnimator: ValueAnimator? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = JarvisApp.instance.prefs
        voiceManager = OfflineVoiceManager(this, prefs, this)
        executor = CommandExecutor(
            context = this,
            prefs = prefs,
            onHideBall = { stopSelf() },
            onClosePanel = { hidePanel() }
        )

        startAsForeground()
        if (Settings.canDrawOverlays(this)) {
            showBall()
            prefs.ballRunning = true
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN -> {
                triggerVoiceListening()
            }
            ACTION_REFRESH -> {
                applyBallAppearance()
            }
            ACTION_TOGGLE_PANEL -> {
                if (isPanelOpen) hidePanel() else showPanel()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (instance === this) instance = null
        prefs.ballRunning = false
        longPressRunnable?.let { handler.removeCallbacks(it) }
        hideHudRunnable?.let { handler.removeCallbacks(it) }
        pulseAnimator?.cancel()
        voiceManager.destroy()
        removeViewSafe(hudView)
        removeViewSafe(panelView)
        removeViewSafe(ballView)
        hudView = null
        panelView = null
        ballView = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val listenIntent = Intent(this, FloatingBallService::class.java).apply {
            action = ACTION_LISTEN
        }
        val listenPi = PendingIntent.getService(
            this, 1, listenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingBallService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(
            this,
            JarvisApp.CHANNEL_BALL_SERVICE
        )
            .setSmallIcon(R.drawable.ic_jarvis_ball)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(getString(R.string.service_notification_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_mic, getString(R.string.action_listen), listenPi)
            .addAction(R.drawable.ic_close, getString(R.string.action_stop), stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun showBall() {
        if (ballView != null) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_floating_ball, null)
        val sizePx = dp(prefs.ballSizeDp)
        val screenW = resources.displayMetrics.widthPixels

        val initialX = if (prefs.ballX >= 0) prefs.ballX else screenW - sizePx - dp(12)
        val initialY = prefs.ballY.coerceIn(dp(60), resources.displayMetrics.heightPixels - sizePx - dp(80))

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        ballView = view
        ballParams = params
        applyBallAppearance()
        attachBallTouchHandler(view)

        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            stopSelf()
        }
    }

    fun applyBallAppearance() {
        val view = ballView ?: return
        val params = ballParams ?: return
        val sizePx = dp(prefs.ballSizeDp)
        params.width = sizePx
        params.height = sizePx
        view.alpha = prefs.ballOpacityPercent / 100f
        try {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
        } catch (_: Exception) {
        }
    }

    private fun attachBallTouchHandler(view: View) {
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var longPressed = false
        val touchSlop = dp(10)

        view.setOnTouchListener { _, event ->
            val params = ballParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    longPressed = false

                    longPressRunnable?.let { handler.removeCallbacks(it) }
                    if (prefs.longPressVoice) {
                        val r = Runnable {
                            if (!moved) {
                                longPressed = true
                                vibrateTick()
                                triggerVoiceListening()
                            }
                        }
                        longPressRunnable = r
                        handler.postDelayed(r, 480L)
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                        longPressRunnable?.let { handler.removeCallbacks(it) }
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        params.x = (initialX + dx).coerceIn(0, screenW - params.width)
                        params.y = (initialY + dy).coerceIn(dp(24), screenH - params.height - dp(24))
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { handler.removeCallbacks(it) }
                    if (moved) {
                        if (prefs.snapToEdge) {
                            snapBallToEdge()
                        } else {
                            prefs.ballX = params.x
                            prefs.ballY = params.y
                        }
                    } else if (!longPressed && event.action == MotionEvent.ACTION_UP) {
                        val now = System.currentTimeMillis()
                        if (prefs.doubleTapVoice && (now - lastTapTime) < 280L) {
                            lastTapTime = 0L
                            handler.removeCallbacks(singleTapRunnable)
                            vibrateTick()
                            triggerVoiceListening()
                        } else {
                            lastTapTime = now
                            if (prefs.doubleTapVoice) {
                                handler.postDelayed(singleTapRunnable, 290L)
                            } else {
                                singleTapRunnable.run()
                            }
                        }
                    }
                    true
                }

                else -> false
            }
        }
    }

    private val singleTapRunnable = Runnable {
        vibrateTick()
        if (isPanelOpen) hidePanel() else showPanel()
    }

    private fun snapBallToEdge() {
        val view = ballView ?: return
        val params = ballParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val margin = dp(8)
        val targetX = if (params.x + params.width / 2 < screenW / 2) {
            margin
        } else {
            screenW - params.width - margin
        }

        val animator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                params.x = va.animatedValue as Int
                try {
                    if (view.isAttachedToWindow) {
                        windowManager.updateViewLayout(view, params)
                    }
                } catch (_: Exception) {
                }
            }
        }
        animator.start()
        prefs.ballX = targetX
        prefs.ballY = params.y
    }

    private fun showPanel() {
        if (isPanelOpen) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_control_panel, null)

        val panelWidth = (resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(360))
        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        panelStatusText = view.findViewById(R.id.tvPanelStatus)
        panelTranscriptText = view.findViewById(R.id.tvPanelTranscript)
        panelMicBtn = view.findViewById(R.id.btnPanelMic)

        panelTranscriptText?.text = if (prefs.lastCommand.isNotBlank()) {
            "Last: \"${prefs.lastCommand}\""
        } else {
            "Say \"Open YouTube\", \"Call Mom\", \"Swipe left\"..."
        }
        panelStatusText?.text = if (prefs.lastResponse.isNotBlank()) {
            prefs.lastResponse
        } else {
            "Jarvis Offline Ready"
        }

        bindPanelButtons(view)

        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                hidePanel()
                true
            } else {
                false
            }
        }

        panelView = view
        panelParams = params
        isPanelOpen = true

        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            isPanelOpen = false
        }
    }

    private fun hidePanel() {
        if (!isPanelOpen) return
        removeViewSafe(panelView)
        panelView = null
        panelParams = null
        panelStatusText = null
        panelTranscriptText = null
        panelMicBtn = null
        isPanelOpen = false
    }

    private fun bindPanelButtons(root: View) {
        root.findViewById<View>(R.id.btnPanelClose).setOnClickListener { hidePanel() }
        root.findViewById<View>(R.id.btnPanelMic).setOnClickListener {
            vibrateTick()
            triggerVoiceListening()
        }

        // System / Navigation
        bindCmd(root, R.id.btnBack, VoiceCommand.PerformSystem(SystemAction.BACK))
        bindCmd(root, R.id.btnHome, VoiceCommand.PerformSystem(SystemAction.HOME))
        bindCmd(root, R.id.btnRecents, VoiceCommand.PerformSystem(SystemAction.RECENTS))
        bindCmd(root, R.id.btnNotif, VoiceCommand.PerformSystem(SystemAction.NOTIFICATIONS))
        bindCmd(root, R.id.btnQuickSet, VoiceCommand.PerformSystem(SystemAction.QUICK_SETTINGS))
        bindCmd(root, R.id.btnLock, VoiceCommand.PerformSystem(SystemAction.LOCK_SCREEN))
        bindCmd(root, R.id.btnShot, VoiceCommand.PerformSystem(SystemAction.SCREENSHOT))
        bindCmd(root, R.id.btnPower, VoiceCommand.PerformSystem(SystemAction.POWER_DIALOG))

        // 4-Way Screen Swipe D-Pad
        bindCmd(root, R.id.btnSwipeUp, VoiceCommand.Swipe(SwipeDirection.UP))
        bindCmd(root, R.id.btnSwipeDown, VoiceCommand.Swipe(SwipeDirection.DOWN))
        bindCmd(root, R.id.btnSwipeLeft, VoiceCommand.Swipe(SwipeDirection.LEFT))
        bindCmd(root, R.id.btnSwipeRight, VoiceCommand.Swipe(SwipeDirection.RIGHT))

        // Hardware Controls
        bindCmd(root, R.id.btnFlash, VoiceCommand.SetFlashlight(null))
        bindCmd(root, R.id.btnVolUp, VoiceCommand.VolumeUp)
        bindCmd(root, R.id.btnVolDown, VoiceCommand.VolumeDown)
        bindCmd(root, R.id.btnMute, VoiceCommand.SetMute(null))
        bindCmd(root, R.id.btnBrightUp, VoiceCommand.BrightnessUp)
        bindCmd(root, R.id.btnBrightDown, VoiceCommand.BrightnessDown)
        bindCmd(root, R.id.btnWifi, VoiceCommand.OpenWifi)
        bindCmd(root, R.id.btnBluetooth, VoiceCommand.OpenBluetooth)

        // Quick Apps & Voice Actions
        bindCmd(root, R.id.btnOpenWa, VoiceCommand.OpenWhatsApp)
        bindCmd(root, R.id.btnOpenYt, VoiceCommand.OpenYouTube)
        bindCmd(root, R.id.btnReadWa, VoiceCommand.ReadWhatsAppMessages())
        bindCmd(root, R.id.btnTimeDate, VoiceCommand.TellTimeAndDate)
        bindCmd(root, R.id.btnAlarms, VoiceCommand.OpenAlarms)

        root.findViewById<View>(R.id.btnOpenApp).setOnClickListener {
            hidePanel()
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }
    }

    private fun bindCmd(root: View, id: Int, command: VoiceCommand) {
        root.findViewById<View?>(id)?.setOnClickListener {
            vibrateTick()
            val result = executor.execute(command)
            prefs.lastResponse = result.message
            panelStatusText?.text = result.message
            if (result.speak && command !is VoiceCommand.Swipe) {
                JarvisApp.instance.tts.speak(result.message)
            }
            if (result.closePanel) {
                hidePanel()
            }
        }
    }

    fun triggerVoiceListening() {
        if (voiceManager.isListening) {
            voiceManager.stopListening()
            hideHud()
            setBallListeningVisual(false)
            return
        }
        JarvisApp.instance.tts.stop()
        voiceManager.startListening()
    }

    private fun showHud(text: String, active: Boolean) {
        hideHudRunnable?.let { handler.removeCallbacks(it) }
        if (hudView == null) {
            val view = LayoutInflater.from(this).inflate(R.layout.overlay_voice_hud, null)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(48)
            }
            hudText = view.findViewById(R.id.tvHudText)
            hudDot = view.findViewById(R.id.viewHudPulse)
            hudView = view
            hudParams = params
            try {
                windowManager.addView(view, params)
            } catch (_: Exception) {
                hudView = null
                return
            }
        }
        hudText?.text = text
        hudDot?.setBackgroundResource(
            if (active) R.drawable.bg_dot_active else R.drawable.bg_dot_idle
        )
    }

    private fun hideHud(delayMs: Long = 0L) {
        hideHudRunnable?.let { handler.removeCallbacks(it) }
        if (delayMs <= 0L) {
            removeViewSafe(hudView)
            hudView = null
            hudParams = null
            hudText = null
            hudDot = null
        } else {
            val r = Runnable { hideHud(0L) }
            hideHudRunnable = r
            handler.postDelayed(r, delayMs)
        }
    }

    private fun setBallListeningVisual(listening: Boolean) {
        val icon = ballView?.findViewById<ImageView>(R.id.ivBallIcon)
        val ring = ballView?.findViewById<View>(R.id.viewBallRing)
        pulseAnimator?.cancel()
        icon?.setImageResource(R.drawable.jarvis_bubble)
        if (listening) {
            ring?.setBackgroundResource(R.drawable.bg_ball_ring_listening)
            pulseAnimator = ValueAnimator.ofFloat(1.0f, 1.12f).apply {
                duration = 520L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                addUpdateListener { va ->
                    val s = va.animatedValue as Float
                    ballView?.scaleX = s
                    ballView?.scaleY = s
                }
                start()
            }
        } else {
            ring?.setBackgroundResource(R.drawable.bg_ball_ring_idle)
            ballView?.scaleX = 1.0f
            ballView?.scaleY = 1.0f
        }
    }

    private fun vibrateTick() {
        if (!prefs.hapticFeedback) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(
                    VibrationEffect.createOneShot(25L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(25L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(25L)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun removeViewSafe(view: View?) {
        if (view != null) {
            try {
                if (view.isAttachedToWindow) {
                    windowManager.removeView(view)
                }
            } catch (_: Exception) {
            }
        }
    }

    // VoiceCallback
    override fun onListeningStarted() {
        setBallListeningVisual(true)
        panelStatusText?.text = "Listening (Offline English)..."
        showHud("Jarvis is listening...", active = true)
    }

    override fun onPartialResult(text: String) {
        panelTranscriptText?.text = "\"$text\""
        showHud(text, active = true)
    }

    override fun onFinalResult(text: String) {
        setBallListeningVisual(false)
        prefs.lastCommand = text
        panelTranscriptText?.text = "\"$text\""

        val command = CommandProcessor.parse(text)
        val result = executor.execute(command)
        prefs.lastResponse = result.message

        panelStatusText?.text = result.message
        showHud(result.message, active = false)
        hideHud(delayMs = 2600L)

        if (result.speak) {
            JarvisApp.instance.tts.speak(result.message)
        }
        if (result.closePanel) {
            hidePanel()
        }
    }

    override fun onRmsChanged(rmsdB: Float) {
        // Subtle reactive pulse feedback handled by animator
    }

    override fun onError(message: String) {
        setBallListeningVisual(false)
        panelStatusText?.text = message
        showHud(message, active = false)
        hideHud(delayMs = 2600L)
    }

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.action.STOP"
        const val ACTION_LISTEN = "com.jarvis.assistant.action.LISTEN"
        const val ACTION_REFRESH = "com.jarvis.assistant.action.REFRESH"
        const val ACTION_TOGGLE_PANEL = "com.jarvis.assistant.action.TOGGLE_PANEL"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var instance: FloatingBallService? = null
            private set
    }
}
