package com.jarvis.assistant.service

import android.Manifest
import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.speech.SpeechRecognizer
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
import androidx.core.content.ContextCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.R
import com.jarvis.assistant.commands.CommandExecutor
import com.jarvis.assistant.commands.CommandProcessor
import com.jarvis.assistant.commands.SwipeDirection
import com.jarvis.assistant.commands.SystemAction
import com.jarvis.assistant.commands.VoiceCommand
import com.jarvis.assistant.data.PreferencesManager
import com.jarvis.assistant.ui.MainActivity
import com.jarvis.assistant.util.GeminiAiClient
import com.jarvis.assistant.voice.OfflineVoiceManager
import com.jarvis.assistant.voice.VoiceCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingBallService : Service(), VoiceCallback {

    enum class AssistantMode {
        ACTIVE,
        SLEEPING,
        HIDDEN_STANDBY
    }

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: PreferencesManager
    private lateinit var voiceManager: OfflineVoiceManager
    private lateinit var executor: CommandExecutor

    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    var currentMode: AssistantMode = AssistantMode.ACTIVE
        private set

    private var isStopping = false
    private var consecutiveErrors = 0
    private var lastWakeHandledAt = 0L
    private var manualMicTrigger = false
    private var aiBusy = false
    private var translatorMode = false

    private var ballView: View? = null
    private var ballParams: WindowManager.LayoutParams? = null

    private var islandView: View? = null
    private var islandText: TextView? = null
    private var islandDot: View? = null

    private var speedView: View? = null
    private var speedValueText: TextView? = null
    private var speedMetaText: TextView? = null
    private var locationListener: android.location.LocationListener? = null
    private var telemetryRunnable: Runnable? = null

    private var airGestureManager: com.jarvis.assistant.util.AirGestureManager? = null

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
    private var restartListenRunnable: Runnable? = null
    private var ttsFallbackRunnable: Runnable? = null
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
            onHideBall = { enterHiddenStandby(announce = false) },
            onClosePanel = { hidePanel() },
            onGoSleep = { enterSleepMode(announce = false) },
            onWakeUp = { wakeUpFromAnyState(announce = false) },
            onClapFinderChange = { active ->
                if (active) {
                    cancelScheduledListening()
                    voiceManager.stopListening()
                    updateIsland("CLAP FINDER ON", true)
                } else if (prefs.alwaysListenEnabled && currentMode == AssistantMode.ACTIVE) {
                    updateIsland("JARVIS READY", true)
                    scheduleNextListen(delayMs = 800L)
                }
            },
            onThemeChanged = {
                setBallVisualForMode()
            },
            onVisionScan = { prompt ->
                performVisionScan(prompt)
            },
            onRunAgent = { goal ->
                runAutonomousAgent(goal)
            },
            onTranslate = { text ->
                performLiveTranslation(text)
            },
            onTranslatorModeChange = { enabled ->
                translatorMode = enabled
                if (enabled) {
                    showHud("Translator Mode ON (Si ↔ En)", active = true, forceShow = true)
                    hideHud(2200L)
                } else {
                    hideHud(0L)
                }
                updateIsland(if (enabled) "SI ↔ EN TRANSLATOR" else "JARVIS READY", true)
            },
            onSpeedometerChange = { show ->
                if (show) showSpeedometer() else hideSpeedometer()
            },
            onToggleIsland = {
                if (prefs.dynamicIslandEnabled) showIsland() else hideIsland()
            },
            onPcCommand = { action, arg ->
                sendPcBridgeCommand(action, arg)
            }
        )

        airGestureManager = com.jarvis.assistant.util.AirGestureManager(
            this,
            object : com.jarvis.assistant.util.AirGestureListener {
                override fun onAirWave() {
                    if (!prefs.airGesturesEnabled) return
                    vibrateTick()
                    if (isMediaPlaying()) {
                        com.jarvis.assistant.util.DeviceControlHelper.sendMediaKey(
                            this@FloatingBallService,
                            android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                        )
                        updateIsland("AIR WAVE • MEDIA", true)
                    } else {
                        wakeUpFromAnyState(announce = false)
                        triggerVoiceListening()
                    }
                }

                override fun onDoubleShake() {
                    if (!prefs.airGesturesEnabled) return
                    vibrateTick()
                    val on = com.jarvis.assistant.util.DeviceControlHelper.toggleFlashlight(this@FloatingBallService)
                    updateIsland(if (on) "TORCH ON" else "TORCH OFF", on)
                }

                override fun onFlipFaceDown() {
                    if (!prefs.airGesturesEnabled) return
                    com.jarvis.assistant.util.DeviceControlHelper.setMute(this@FloatingBallService, true)
                    enterSleepMode(announce = false)
                }

                override fun onDoubleChop() {
                    if (!prefs.airGesturesEnabled) return
                    vibrateTick()
                    val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    com.jarvis.assistant.util.DeviceControlHelper.safeStartActivity(this@FloatingBallService, intent)
                    updateIsland("CAMERA OPEN", true)
                }
            }
        )

        startAsForeground()
        prefs.applyV31DefaultsIfNeeded()
        if (Settings.canDrawOverlays(this)) {
            currentMode = AssistantMode.ACTIVE
            showBall()
            if (prefs.dynamicIslandEnabled) showIsland()
            if (prefs.airGesturesEnabled) airGestureManager?.start()
            prefs.ballRunning = true
            updateNotification()
            if (prefs.alwaysListenEnabled && hasMicPermission()) {
                scheduleNextListen(delayMs = 150L)
            }
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isStopping = true
                cancelScheduledListening()
                voiceManager.destroy()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN, ACTION_WAKE -> {
                wakeUpFromAnyState(announce = true)
            }
            ACTION_SLEEP -> {
                enterSleepMode(announce = true)
            }
            ACTION_HIDE_BALL -> {
                enterHiddenStandby(announce = true)
            }
            ACTION_REFRESH -> {
                applyBallAppearance()
                if (prefs.dynamicIslandEnabled) showIsland() else hideIsland()
                if (prefs.airGesturesEnabled) airGestureManager?.start() else airGestureManager?.stop()
                if (prefs.alwaysListenEnabled && hasMicPermission()) {
                    scheduleNextListen(delayMs = 300L)
                } else {
                    cancelScheduledListening()
                    voiceManager.stopListening()
                    setBallVisualForMode()
                }
                updateNotification()
            }
            ACTION_TOGGLE_PANEL -> {
                if (currentMode == AssistantMode.HIDDEN_STANDBY) showBall()
                if (isPanelOpen) hidePanel() else showPanel()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopping = true
        if (instance === this) instance = null
        prefs.ballRunning = false
        serviceScope.cancel()
        airGestureManager?.stop()
        hideSpeedometer()
        hideIsland()
        com.jarvis.assistant.util.ClapFinderManager.stop()
        com.jarvis.assistant.util.AutoScrollManager.stop()
        cancelScheduledListening()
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

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun cancelScheduledListening() {
        restartListenRunnable?.let { handler.removeCallbacks(it) }
        ttsFallbackRunnable?.let { handler.removeCallbacks(it) }
        restartListenRunnable = null
        ttsFallbackRunnable = null
    }

    private fun scheduleNextListen(delayMs: Long) {
        if (isStopping) return
        if (!prefs.alwaysListenEnabled && currentMode != AssistantMode.ACTIVE) return
        if (!hasMicPermission()) return

        cancelScheduledListening()
        val r = Runnable {
            if (isStopping) return@Runnable
            if (JarvisApp.instance.tts.isSpeakingNow || aiBusy ||
                com.jarvis.assistant.util.ClapFinderManager.isActive
            ) {
                // Wait briefly until Jarvis finishes speaking/thinking or Clap Finder stops
                scheduleNextListen(delayMs = 260L)
                return@Runnable
            }
            if (!voiceManager.isListening) {
                manualMicTrigger = false
                val passive = (currentMode != AssistantMode.ACTIVE) || isMediaPlaying()
                voiceManager.startListening(continuousPassive = passive)
            }
        }
        restartListenRunnable = r
        handler.postDelayed(r, delayMs)
    }

    private fun speakThenResume(text: String, delayAfterMs: Long = 150L) {
        cancelScheduledListening()
        voiceManager.stopListening()

        if (!prefs.ttsEnabled || text.isBlank()) {
            if (prefs.alwaysListenEnabled) scheduleNextListen(delayAfterMs)
            return
        }

        val fallback = Runnable {
            if (!isStopping && prefs.alwaysListenEnabled) {
                scheduleNextListen(delayAfterMs)
            }
        }
        ttsFallbackRunnable = fallback
        // Safety timeout in case TTS utterance callback never arrives
        handler.postDelayed(fallback, 7000L)

        JarvisApp.instance.tts.speak(text, flush = true) {
            ttsFallbackRunnable?.let { handler.removeCallbacks(it) }
            ttsFallbackRunnable = null
            if (!isStopping && prefs.alwaysListenEnabled) {
                scheduleNextListen(delayAfterMs)
            }
        }
    }

    fun wakeUpFromAnyState(announce: Boolean) {
        val now = System.currentTimeMillis()
        if (currentMode == AssistantMode.ACTIVE && (now - lastWakeHandledAt) < 1500L) {
            return
        }
        lastWakeHandledAt = now

        val wasAsleepOrHidden = (currentMode != AssistantMode.ACTIVE)
        currentMode = AssistantMode.ACTIVE
        consecutiveErrors = 0

        if (ballView == null && Settings.canDrawOverlays(this)) {
            showBall()
        }
        setBallVisualForMode()
        updateNotification()

        val msg = "I am awake and listening."
        panelStatusText?.text = msg
        showHud(msg, active = true)
        hideHud(delayMs = 2000L)

        if (announce && wasAsleepOrHidden) {
            speakThenResume(msg, delayAfterMs = 280L)
        } else if (announce) {
            speakThenResume("Listening.", delayAfterMs = 250L)
        } else if (prefs.alwaysListenEnabled) {
            scheduleNextListen(delayMs = 350L)
        }
    }

    fun enterSleepMode(announce: Boolean) {
        currentMode = AssistantMode.SLEEPING
        consecutiveErrors = 0
        hidePanel()
        if (ballView == null && Settings.canDrawOverlays(this)) {
            showBall()
        }
        setBallVisualForMode()
        updateNotification()

        val msg = "Sleeping. Tap the bubble or say wake up."
        showHud(msg, active = false)
        hideHud(delayMs = 2600L)

        if (announce) {
            speakThenResume("Going to sleep. Tap the bubble or say wake up when you need me.", delayAfterMs = 500L)
        } else if (prefs.alwaysListenEnabled) {
            scheduleNextListen(delayMs = 500L)
        }
    }

    fun enterHiddenStandby(announce: Boolean) {
        currentMode = AssistantMode.HIDDEN_STANDBY
        consecutiveErrors = 0
        hidePanel()
        removeViewSafe(ballView)
        ballView = null
        ballParams = null
        updateNotification()

        val msg = "Ball hidden. Say wake up anytime."
        showHud(msg, active = false)
        hideHud(delayMs = 2500L)

        if (announce) {
            speakThenResume("Control ball hidden. Say wake up anytime to bring me back.", delayAfterMs = 500L)
        } else if (prefs.alwaysListenEnabled) {
            scheduleNextListen(delayMs = 500L)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val wakeIntent = Intent(this, FloatingBallService::class.java).apply {
            action = ACTION_WAKE
        }
        val wakePi = PendingIntent.getService(
            this, 1, wakeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sleepIntent = Intent(this, FloatingBallService::class.java).apply {
            action = ACTION_SLEEP
        }
        val sleepPi = PendingIntent.getService(
            this, 3, sleepIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingBallService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusTitle = when (currentMode) {
            AssistantMode.ACTIVE -> "Jarvis is listening"
            AssistantMode.SLEEPING -> "Jarvis is sleeping"
            AssistantMode.HIDDEN_STANDBY -> "Jarvis standby (ball hidden)"
        }
        val statusText = when (currentMode) {
            AssistantMode.ACTIVE ->
                if (prefs.alwaysListenEnabled) "Always-on voice ready • Say \"go sleep\" to pause"
                else "Control ball active • Tap to open panel"
            AssistantMode.SLEEPING -> "Tap bubble or say \"wake up\" to resume"
            AssistantMode.HIDDEN_STANDBY -> "Say \"wake up\" anytime to show bubble"
        }

        val largeIcon = try {
            BitmapFactory.decodeResource(resources, R.drawable.jarvis_bubble)
        } catch (_: Exception) {
            null
        }

        val builder = NotificationCompat.Builder(this, JarvisApp.CHANNEL_BALL_SERVICE)
            .setSmallIcon(R.drawable.ic_jarvis_ball)
            .setContentTitle(statusTitle)
            .setContentText(statusText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)

        if (largeIcon != null) {
            builder.setLargeIcon(largeIcon)
        }

        if (currentMode == AssistantMode.ACTIVE) {
            builder.addAction(R.drawable.ic_sleep, "Sleep", sleepPi)
        } else {
            builder.addAction(R.drawable.ic_mic, "Wake Up", wakePi)
        }
        builder.addAction(R.drawable.ic_close, getString(R.string.action_stop), stopPi)

        return builder.build()
    }

    private fun startAsForeground() {
        val notification = buildNotification()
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

    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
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
        setBallVisualForMode()
        attachBallTouchHandler(view)

        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            ballView = null
            ballParams = null
        }
    }

    fun applyBallAppearance() {
        val view = ballView ?: return
        val params = ballParams ?: return
        val sizePx = dp(prefs.ballSizeDp)
        params.width = sizePx
        params.height = sizePx
        val baseAlpha = prefs.ballOpacityPercent / 100f
        view.alpha = if (currentMode == AssistantMode.SLEEPING) baseAlpha * 0.65f else baseAlpha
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
                    if (prefs.longPressVoice && currentMode == AssistantMode.ACTIVE) {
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
                        // When sleeping, a single touch immediately wakes Jarvis up!
                        if (currentMode == AssistantMode.SLEEPING) {
                            vibrateTick()
                            wakeUpFromAnyState(announce = true)
                            return@setOnTouchListener true
                        }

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
        if (currentMode == AssistantMode.SLEEPING) {
            wakeUpFromAnyState(announce = true)
        } else {
            if (isPanelOpen) hidePanel() else showPanel()
        }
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
            "Say \"go sleep\" to pause • \"wake up\" to return"
        }
        panelStatusText?.text = when (currentMode) {
            AssistantMode.ACTIVE ->
                if (prefs.alwaysListenEnabled) "Listening Continuously (Offline)" else "Jarvis Ready"
            AssistantMode.SLEEPING -> "Sleeping — tap bubble or say \"wake up\""
            AssistantMode.HIDDEN_STANDBY -> "Standby"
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
            wakeUpFromAnyState(announce = false)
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

        root.findViewById<View?>(R.id.btnSleep)?.setOnClickListener {
            vibrateTick()
            enterSleepMode(announce = true)
        }
        root.findViewById<View?>(R.id.btnHideBall)?.setOnClickListener {
            vibrateTick()
            enterHiddenStandby(announce = true)
        }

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
                speakThenResume(result.message)
            }
            if (result.closePanel) {
                hidePanel()
            }
        }
    }

    fun triggerVoiceListening() {
        cancelScheduledListening()
        JarvisApp.instance.tts.stop()
        manualMicTrigger = true
        if (currentMode != AssistantMode.ACTIVE) {
            currentMode = AssistantMode.ACTIVE
            if (ballView == null && Settings.canDrawOverlays(this)) showBall()
            setBallVisualForMode()
            updateNotification()
        }
        voiceManager.startListening(continuousPassive = false)
    }

    private fun showHud(text: String, active: Boolean, forceShow: Boolean = false) {
        // Default clean mode: NO annoying top bars — pulse/blink the floating bubble instead!
        // Translator Mode & critical errors pass forceShow = true so translated text stays readable.
        if (!forceShow) {
            if (prefs.dynamicIslandEnabled && islandView != null) {
                updateIsland(text, active)
                return
            }
            if (!prefs.responsePopupEnabled) {
                blinkBubble(active)
                return
            }
        }

        // Never show TWO bars stacked at the top: temporarily update/hide island if forceShow pops up!
        if (prefs.dynamicIslandEnabled && islandView != null && !forceShow) {
            updateIsland(text, active)
            return
        }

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
                y = if (islandView != null) dp(50) else dp(12)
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

    private fun blinkBubble(active: Boolean) {
        val view = ballView ?: return
        val ring = view.findViewById<View>(R.id.viewBallRing)
        if (currentMode != AssistantMode.ACTIVE) return
        handler.post {
            ring?.setBackgroundResource(
                if (active) R.drawable.bg_ball_ring_listening else idleRingDrawableForTheme()
            )
            view.animate().cancel()
            view.animate()
                .scaleX(if (active) 1.14f else 1.09f)
                .scaleY(if (active) 1.14f else 1.09f)
                .alpha(1.0f)
                .setDuration(90L)
                .withEndAction {
                    view.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .alpha(prefs.ballOpacityPercent / 100f)
                        .setDuration(140L)
                        .start()
                }
                .start()
        }
    }

    private fun idleRingDrawableForTheme(): Int {
        return when (prefs.ballTheme) {
            "crimson" -> R.drawable.bg_ball_ring_crimson
            "emerald" -> R.drawable.bg_ball_ring_emerald
            "stealth" -> R.drawable.bg_ball_ring_stealth
            else -> R.drawable.bg_ball_ring_idle
        }
    }

    private fun setBallVisualForMode() {
        val view = ballView ?: return
        val icon = view.findViewById<ImageView>(R.id.ivBallIcon)
        val ring = view.findViewById<View>(R.id.viewBallRing)
        pulseAnimator?.cancel()
        icon?.setImageResource(R.drawable.jarvis_bubble)
        applyBallAppearance()

        when (currentMode) {
            AssistantMode.ACTIVE -> {
                if (voiceManager.isListening) {
                    ring?.setBackgroundResource(
                        if (prefs.ballTheme == "crimson") R.drawable.bg_ball_ring_crimson
                        else R.drawable.bg_ball_ring_listening
                    )
                    view.scaleX = 1.0f
                    view.scaleY = 1.0f
                } else {
                    ring?.setBackgroundResource(idleRingDrawableForTheme())
                    view.scaleX = 1.0f
                    view.scaleY = 1.0f
                }
            }
            AssistantMode.SLEEPING -> {
                ring?.setBackgroundResource(R.drawable.bg_ball_ring_sleeping)
                view.scaleX = 0.94f
                view.scaleY = 0.94f
            }
            AssistantMode.HIDDEN_STANDBY -> {
                // Ball is hidden
            }
        }
    }

    private fun isWakePhrase(raw: String): Boolean {
        val lower = raw.lowercase().trim()
        return Regex("\\b(wake up|wake|show ball|come back|jarvis wake)\\b").containsMatchIn(lower)
    }

    private fun isSleepPhrase(raw: String): Boolean {
        val lower = raw.lowercase().trim()
        return Regex("\\b(go sleep|go to sleep|sleep mode|jarvis sleep|pause listening|stop listening|take a nap|pause jarvis)\\b").containsMatchIn(lower) ||
            lower == "sleep"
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

    private fun isMediaPlaying(): Boolean {
        if (!prefs.mediaGuardEnabled) return false
        return try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.isMusicActive
        } catch (_: Exception) {
            false
        }
    }

    private fun isAddressedToJarvis(raw: String): Boolean {
        val lower = raw.lowercase().trim()
        return Regex("^(?:hey|ok|okay|hi|hello)?\\s*jarvis[,\\s]+").containsMatchIn(lower)
    }

    private fun isAllowedDuringMedia(command: VoiceCommand): Boolean {
        return when (command) {
            is VoiceCommand.Media,
            is VoiceCommand.Swipe,
            is VoiceCommand.PlayVisibleYouTubeVideo,
            VoiceCommand.VolumeUp,
            VoiceCommand.VolumeDown,
            is VoiceCommand.SetVolumePercent,
            is VoiceCommand.SetMute,
            VoiceCommand.GoSleep,
            VoiceCommand.WakeUp,
            VoiceCommand.HideBall,
            VoiceCommand.ClosePanel,
            VoiceCommand.DrivingModeOn,
            VoiceCommand.DrivingModeOff,
            VoiceCommand.EmergencySos,
            VoiceCommand.StopSos -> true
            else -> false
        }
    }

    private fun askGeminiAndRespond(question: String, fromManualMic: Boolean) {
        if (!prefs.aiBrainEnabled || prefs.geminiApiKey.isBlank()) {
            if (fromManualMic) {
                val msg = "Add your Gemini API key in Settings for AI questions."
                panelStatusText?.text = msg
                showHud(msg, active = false)
                hideHud(delayMs = 2800L)
                speakThenResume(msg, delayAfterMs = 450L)
            } else if (prefs.alwaysListenEnabled) {
                scheduleNextListen(delayMs = 700L)
            }
            return
        }

        aiBusy = true
        cancelScheduledListening()
        voiceManager.stopListening()
        panelStatusText?.text = "Thinking..."
        showHud("Jarvis is thinking...", active = true)

        serviceScope.launch {
            val result = GeminiAiClient.ask(prefs.geminiApiKey, question, prefs.geminiModel)
            aiBusy = false
            val reply = result.getOrElse { err ->
                err.message ?: "Could not reach AI brain right now."
            }
            prefs.lastResponse = reply
            panelStatusText?.text = reply
            showHud(reply, active = false)
            hideHud(delayMs = 4500L)
            speakThenResume(reply, delayAfterMs = 400L)
        }
    }

    private fun isLikelyQuestion(raw: String): Boolean {
        val lower = raw.lowercase().trim()
        if (lower.split(Regex("\\s+")).size < 3) return false
        return Regex("^(what is|what's|whats|what are|who is|who was|where is|when is|why is|why do|how do|how does|how to|how many|can you|could you|explain|tell me about|write a|define)\\b")
            .containsMatchIn(lower)
    }

    // VoiceCallback
    override fun onListeningStarted() {
        setBallVisualForMode()
        if (currentMode == AssistantMode.ACTIVE) {
            panelStatusText?.text = if (isMediaPlaying()) {
                "Media Guard ON • Say \"stop video\" or \"Jarvis ...\""
            } else {
                "Listening continuously (Offline)..."
            }
        }
    }

    override fun onPartialResult(text: String) {
        if (currentMode != AssistantMode.ACTIVE) {
            // Instant wake-up even while sleeping or ball is hidden!
            if (isWakePhrase(text)) {
                voiceManager.stopListening()
                vibrateTick()
                wakeUpFromAnyState(announce = true)
            }
            return
        }

        val mediaPlaying = isMediaPlaying()
        if (!mediaPlaying || manualMicTrigger || isAddressedToJarvis(text)) {
            panelTranscriptText?.text = "\"$text\""
            if (text.length >= 2) {
                showHud(text, active = true)
            }
        }
    }

    override fun onFinalResult(text: String) {
        consecutiveErrors = 0
        val wasManual = manualMicTrigger
        manualMicTrigger = false
        setBallVisualForMode()

        // When SLEEPING or HIDDEN_STANDBY, ONLY respond to "wake up"!
        if (currentMode != AssistantMode.ACTIVE) {
            if (isWakePhrase(text)) {
                vibrateTick()
                wakeUpFromAnyState(announce = true)
            } else if (prefs.alwaysListenEnabled) {
                scheduleNextListen(delayMs = if (isMediaPlaying()) 1200L else 600L)
            }
            return
        }

        val mediaPlaying = isMediaPlaying()
        val addressed = isAddressedToJarvis(text)

        // Fast-path sleep phrase (ignore random video dialogue saying "sleep" unless addressed/explicit)
        if (isSleepPhrase(text) && (!mediaPlaying || wasManual || addressed)) {
            prefs.lastCommand = text
            prefs.lastResponse = "Going to sleep. Tap the bubble or say wake up."
            vibrateTick()
            enterSleepMode(announce = true)
            return
        }

        // Live Sinhala <-> English Translator mode intercepts spoken phrases
        if (translatorMode && !text.lowercase().contains("stop translator") &&
            !text.lowercase().contains("exit translator") &&
            !text.lowercase().contains("translator off") &&
            !isSleepPhrase(text)
        ) {
            performLiveTranslation(text)
            return
        }

        val command = CommandProcessor.parse(text)

        // Secret Passphrase Lock for sensitive commands (Guard Mode Off & Clear Memories)
        val passphrase = prefs.secretPassphrase
        if (passphrase.isNotEmpty() &&
            (command is VoiceCommand.GuardModeOff || command is VoiceCommand.ClearMemories)
        ) {
            if (!text.lowercase().contains(passphrase)) {
                val msg = "Secret passphrase required."
                updateIsland("LOCKED • PASSPHRASE", false)
                showHud(msg, false)
                hideHud(2500L)
                speakThenResume(msg)
                return
            }
        }

        // Smart Media Guard: when YouTube/video is playing, silently ignore random audio!
        if (mediaPlaying && !wasManual && !addressed && !isAllowedDuringMedia(command)) {
            if (prefs.alwaysListenEnabled) {
                scheduleNextListen(delayMs = 380L)
            }
            return
        }

        // In continuous background listening, NEVER interrupt room chatter / TV with "I didn't recognize"
        if (command is VoiceCommand.Unknown) {
            val shouldAskAi = wasManual || addressed || (!mediaPlaying && isLikelyQuestion(text))
            if (shouldAskAi && prefs.aiBrainEnabled && prefs.geminiApiKey.isNotBlank()) {
                prefs.lastCommand = text
                panelTranscriptText?.text = "\"$text\""
                askGeminiAndRespond(text, fromManualMic = wasManual)
                return
            }
            if (wasManual) {
                val msg = "I didn't recognize: $text"
                prefs.lastResponse = msg
                panelStatusText?.text = msg
                showHud(msg, active = false)
                hideHud(delayMs = 2400L)
                speakThenResume(msg, delayAfterMs = 150L)
            } else if (prefs.alwaysListenEnabled) {
                scheduleNextListen(delayMs = if (mediaPlaying) 380L else 160L)
            }
            return
        }

        prefs.lastCommand = text
        panelTranscriptText?.text = "\"$text\""

        val result = executor.execute(command)
        prefs.lastResponse = result.message

        panelStatusText?.text = result.message
        // Pulse the bubble crisply on every command; top bar only shows if enabled or Translator Mode
        blinkBubble(active = result.success)
        showHud(result.message, active = false)
        hideHud(delayMs = if (command is VoiceCommand.Media) 1200L else 2200L)

        if (result.closePanel) {
            hidePanel()
        }

        val nextDelay = when {
            command is VoiceCommand.Swipe || command is VoiceCommand.PlayVisibleYouTubeVideo -> 90L
            isMediaPlaying() -> 380L
            else -> 110L
        }
        if (command is VoiceCommand.GoSleep || command is VoiceCommand.HideBall) {
            speakThenResume(result.message, delayAfterMs = 280L)
        } else if (result.speak && !(mediaPlaying && command is VoiceCommand.Media)) {
            speakThenResume(result.message, delayAfterMs = nextDelay)
        } else if (prefs.alwaysListenEnabled) {
            scheduleNextListen(delayMs = nextDelay)
        }
    }

    override fun onRmsChanged(rmsdB: Float) {
        if (currentMode != AssistantMode.ACTIVE || isMediaPlaying()) return
        val view = ballView ?: return
        // Map typical voice rms (-2dB..12dB) to lively pulse scale (1.00..1.18)
        val norm = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
        val targetScale = 1.0f + (norm * 0.18f)
        view.scaleX = targetScale
        view.scaleY = targetScale
    }

    override fun onError(errorCode: Int, message: String) {
        setBallVisualForMode()

        // Do NOT loop on fatal configuration/permission errors
        val fatal = errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
            errorCode == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
        if (fatal) {
            showHud(message, active = false, forceShow = true)
            hideHud(delayMs = 3200L)
            panelStatusText?.text = message
            return
        }

        if (!prefs.alwaysListenEnabled) {
            if (currentMode == AssistantMode.ACTIVE) {
                panelStatusText?.text = message
                showHud(message, active = false)
                hideHud(delayMs = 2200L)
            }
            return
        }

        val mediaBoost = if (isMediaPlaying()) 220L else 0L
        // Fast smart backoff for always-on offline continuous listening
        val delay = when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                consecutiveErrors = 0
                (if (currentMode == AssistantMode.ACTIVE) 160L else 350L) + mediaBoost
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(5)
                350L + (consecutiveErrors * 200L) + mediaBoost
            }
            else -> {
                consecutiveErrors = (consecutiveErrors + 1).coerceAtMost(5)
                if (currentMode == AssistantMode.ACTIVE && consecutiveErrors == 1 && !isMediaPlaying()) {
                    panelStatusText?.text = message
                }
                650L + (consecutiveErrors * 300L) + mediaBoost
            }
        }
        scheduleNextListen(delayMs = delay)
    }

    // ==================== Jarvis v3.0.0 Iron Man Features ====================

    private fun showIsland() {
        if (islandView != null || !Settings.canDrawOverlays(this)) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_dynamic_island, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(6)
        }
        islandText = view.findViewById(R.id.tvIslandText)
        islandDot = view.findViewById(R.id.viewIslandDot)
        view.setOnClickListener {
            vibrateTick()
            if (currentMode == AssistantMode.SLEEPING) wakeUpFromAnyState(announce = true)
            else if (isPanelOpen) hidePanel() else showPanel()
        }
        islandView = view
        try {
            windowManager.addView(view, params)
            updateIsland("JARVIS READY", true)
        } catch (_: Exception) {
            islandView = null
        }
    }

    private fun hideIsland() {
        removeViewSafe(islandView)
        islandView = null
        islandText = null
        islandDot = null
    }

    private fun updateIsland(text: String, active: Boolean) {
        handler.post {
            islandText?.text = text.take(28)
            islandDot?.setBackgroundResource(
                if (active) R.drawable.bg_dot_active else R.drawable.bg_dot_idle
            )
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun showSpeedometer() {
        if (speedView != null || !Settings.canDrawOverlays(this)) return
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_speedometer, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(90)
        }
        speedValueText = view.findViewById(R.id.tvSpeedValue)
        speedMetaText = view.findViewById(R.id.tvTelemetryMeta)
        view.setOnClickListener { hideSpeedometer() }
        speedView = view
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
            speedView = null
            return
        }

        // Start GPS speed updates if location permission granted
        val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fineOk) {
            try {
                val lm = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                val ll = android.location.LocationListener { loc ->
                    val kmh = if (loc.hasSpeed()) (loc.speed * 3.6f).toInt() else 0
                    handler.post { speedValueText?.text = kmh.toString() }
                }
                locationListener = ll
                lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000L, 1f, ll, Looper.getMainLooper())
            } catch (_: Exception) {
            }
        }

        val r = object : Runnable {
            override fun run() {
                if (speedView == null) return
                val (bat, _) = com.jarvis.assistant.util.DeviceControlHelper.getBatteryInfo(this@FloatingBallService)
                val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val mi = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                val freeMb = mi.availMem / (1024 * 1024)
                speedMetaText?.text = "BAT ${if (bat >= 0) "$bat%" else "--"} • FREE ${freeMb}MB"
                handler.postDelayed(this, 3000L)
            }
        }
        telemetryRunnable = r
        handler.post(r)
    }

    private fun hideSpeedometer() {
        telemetryRunnable?.let { handler.removeCallbacks(it) }
        telemetryRunnable = null
        locationListener?.let { ll ->
            try {
                val lm = getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
                lm.removeUpdates(ll)
            } catch (_: Exception) {
            }
        }
        locationListener = null
        removeViewSafe(speedView)
        speedView = null
        speedValueText = null
        speedMetaText = null
    }

    private fun performVisionScan(prompt: String) {
        val acc = VoiceControlAccessibilityService.instance
        if (acc == null) {
            val msg = "Enable Accessibility Service to use Jarvis Vision."
            showHud(msg, false)
            hideHud(2600L)
            speakThenResume(msg)
            return
        }
        if (prefs.geminiApiKey.isBlank()) {
            val msg = "Add your Gemini API key in Settings to use Jarvis Vision."
            showHud(msg, false)
            hideHud(2600L)
            speakThenResume(msg)
            return
        }

        aiBusy = true
        updateIsland("VISION SCANNING...", true)
        showHud("Jarvis Vision scanning...", true)

        acc.captureScreenBase64 { b64 ->
            if (b64 == null) {
                aiBusy = false
                val msg = "Screen capture needs Android 11 or newer."
                updateIsland("JARVIS READY", true)
                showHud(msg, false)
                hideHud(2600L)
                speakThenResume(msg)
                return@captureScreenBase64
            }
            serviceScope.launch {
                val res = GeminiAiClient.askWithImage(prefs.geminiApiKey, prompt, b64, prefs.geminiModel)
                aiBusy = false
                val reply = res.getOrElse { it.message ?: "Vision scan failed." }
                prefs.lastResponse = reply
                updateIsland("VISION DONE", true)
                showHud(reply, false)
                hideHud(5000L)
                speakThenResume(reply)
            }
        }
    }

    private fun runAutonomousAgent(goal: String) {
        val acc = VoiceControlAccessibilityService.instance
        if (acc == null) {
            speakThenResume("Enable Accessibility Service to run the AI agent.")
            return
        }
        if (prefs.geminiApiKey.isBlank()) {
            speakThenResume("Add your Gemini API key in Settings to use the AI agent.")
            return
        }

        aiBusy = true
        cancelScheduledListening()
        voiceManager.stopListening()
        updateIsland("AGENT RUNNING...", true)
        showHud("Agent: $goal", true)

        serviceScope.launch {
            var finalSpeech = "Agent completed."
            for (step in 1..5) {
                val ui = acc.getCompactUiTree(30)
                val res = GeminiAiClient.askAgentStep(prefs.geminiApiKey, goal, ui, step, prefs.geminiModel)
                val act = res.getOrNull()
                if (act == null) {
                    finalSpeech = res.exceptionOrNull()?.message ?: "Agent stopped."
                    break
                }
                finalSpeech = act.speak.ifBlank { finalSpeech }
                updateIsland("AGENT STEP $step", true)
                when (act.action) {
                    "click" -> if (act.target.isNotBlank()) acc.clickNodeByText(act.target)
                    "type" -> if (act.text.isNotBlank()) acc.typeIntoFocusedField(act.text)
                    "scroll_down" -> acc.performSwipe(SwipeDirection.DOWN)
                    "scroll_up" -> acc.performSwipe(SwipeDirection.UP)
                    "back" -> acc.performGlobal(SystemAction.BACK)
                    "home" -> acc.performGlobal(SystemAction.HOME)
                    "done" -> break
                }
                kotlinx.coroutines.delay(950L)
            }
            aiBusy = false
            updateIsland("JARVIS READY", true)
            showHud(finalSpeech, false)
            hideHud(3500L)
            speakThenResume(finalSpeech)
        }
    }

    private fun performLiveTranslation(text: String) {
        if (prefs.geminiApiKey.isBlank()) {
            val msg = "Add your Gemini API key in Settings for live translation."
            showHud(msg, active = false, forceShow = true)
            hideHud(3000L)
            speakThenResume(msg)
            return
        }
        aiBusy = true
        updateIsland("TRANSLATING...", true)
        showHud("Translating...", active = true, forceShow = true)
        serviceScope.launch {
            val res = GeminiAiClient.translateSiEn(prefs.geminiApiKey, text, prefs.geminiModel)
            aiBusy = false
            val translated = res.getOrElse { it.message ?: "Translation failed." }
            prefs.lastResponse = translated
            updateIsland(if (translatorMode) "SI ↔ EN TRANSLATOR" else "JARVIS READY", true)
            // Always show the translated text in a single clean top bar!
            showHud(translated, active = false, forceShow = true)
            hideHud(5500L)
            speakThenResume(translated)
        }
    }

    private fun sendPcBridgeCommand(action: String, arg: String) {
        updateIsland("PC: ${action.uppercase()}", true)
        serviceScope.launch {
            val res = com.jarvis.assistant.util.PcBridgeClient.sendCommand(
                prefs.pcBridgeUrl, action, arg, prefs.pcBridgePin
            )
            val msg = res.getOrElse { it.message ?: "PC bridge error." }
            prefs.lastResponse = msg
            updateIsland("JARVIS READY", true)
            showHud(msg, false)
            hideHud(3000L)
            speakThenResume(msg)
        }
    }

    companion object {
        const val ACTION_STOP = "com.jarvis.assistant.action.STOP"
        const val ACTION_LISTEN = "com.jarvis.assistant.action.LISTEN"
        const val ACTION_WAKE = "com.jarvis.assistant.action.WAKE"
        const val ACTION_SLEEP = "com.jarvis.assistant.action.SLEEP"
        const val ACTION_HIDE_BALL = "com.jarvis.assistant.action.HIDE_BALL"
        const val ACTION_REFRESH = "com.jarvis.assistant.action.REFRESH"
        const val ACTION_TOGGLE_PANEL = "com.jarvis.assistant.action.TOGGLE_PANEL"
        private const val NOTIFICATION_ID = 1001

        @Volatile
        var instance: FloatingBallService? = null
            private set
    }
}
