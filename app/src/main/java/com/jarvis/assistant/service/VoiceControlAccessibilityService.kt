package com.jarvis.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.commands.SwipeDirection
import com.jarvis.assistant.commands.SystemAction
import java.util.Locale

class VoiceControlAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    @Volatile
    private var pendingWhatsAppSendUntil: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() {
        // Required override
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Handle pending WhatsApp auto-send when chat screen opens
        if (pendingWhatsAppSendUntil > System.currentTimeMillis() &&
            (pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b")
        ) {
            handler.postDelayed({ tryClickWhatsAppSend() }, 650L)
        }
    }

    fun scheduleWhatsAppAutoSend(windowMs: Long = 10_000L) {
        pendingWhatsAppSendUntil = System.currentTimeMillis() + windowMs
        // Also schedule retries in case window event already fired
        handler.postDelayed({ tryClickWhatsAppSend() }, 1200L)
        handler.postDelayed({ tryClickWhatsAppSend() }, 2400L)
    }

    private fun tryClickWhatsAppSend() {
        if (pendingWhatsAppSendUntil < System.currentTimeMillis()) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return

        // Look for WhatsApp Send button by view ID or contentDescription
        val idMatches = listOf(
            "com.whatsapp:id/send",
            "com.whatsapp.w4b:id/send"
        )
        for (id in idMatches) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            val sendBtn = nodes?.firstOrNull { it.isClickable && it.isVisibleToUser }
            if (sendBtn != null) {
                val clicked = sendBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (clicked) {
                    pendingWhatsAppSendUntil = 0L
                    return
                }
            }
        }

        // Fallback: search by content description "Send"
        val sendNode = findNode(root) { node ->
            val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US)
            node.isVisibleToUser && node.isClickable && desc == "send"
        }
        if (sendNode != null && sendNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            pendingWhatsAppSendUntil = 0L
        }
    }

    fun performGlobal(action: SystemAction): Boolean {
        return when (action) {
            SystemAction.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            SystemAction.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            SystemAction.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            SystemAction.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            SystemAction.QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            SystemAction.POWER_DIALOG -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            SystemAction.LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                } else {
                    false
                }
            }
            SystemAction.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                } else {
                    false
                }
            }
        }
    }

    fun performSwipe(direction: SwipeDirection): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()

        val startX: Float
        val startY: Float
        val endX: Float
        val endY: Float

        when (direction) {
            SwipeDirection.DOWN -> {
                // Scroll content down: finger moves bottom -> top
                startX = w * 0.5f
                startY = h * 0.78f
                endX = w * 0.5f
                endY = h * 0.24f
            }
            SwipeDirection.UP -> {
                // Scroll content up: finger moves top -> bottom
                startX = w * 0.5f
                startY = h * 0.24f
                endX = w * 0.5f
                endY = h * 0.78f
            }
            SwipeDirection.LEFT -> {
                // Swipe left (next home screen page): finger moves right -> left
                startX = w * 0.85f
                startY = h * 0.5f
                endX = w * 0.15f
                endY = h * 0.5f
            }
            SwipeDirection.RIGHT -> {
                // Swipe right (previous home screen page): finger moves left -> right
                startX = w * 0.15f
                startY = h * 0.5f
                endX = w * 0.85f
                endY = h * 0.5f
            }
        }

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    /**
     * Scans the current YouTube screen's accessibility tree to find visible video cards
     * and clicks either the Nth visible video (1-based) or the first matching keyword.
     */
    fun playVisibleYouTubeVideo(index: Int? = null, keyword: String? = null): String? {
        val root = rootInActiveWindow ?: return null
        val dm = resources.displayMetrics
        val minTop = (dm.heightPixels * 0.10f).toInt()
        val maxBottom = (dm.heightPixels * 0.92f).toInt()
        val minWidth = (dm.widthPixels * 0.40f).toInt()

        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, String>>()
        val seenRects = mutableSetOf<String>()

        val ignoreExact = setOf(
            "home", "shorts", "subscriptions", "you", "library",
            "search", "cast", "notifications", "create", "explore",
            "all", "music", "gaming", "news", "live", "podcasts",
            "more options", "action menu", "navigate up", "back",
            "close", "share", "like", "dislike", "comment", "subscribe",
            "miniplayer", "play video", "pause video", "next video", "previous video"
        )

        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28) return
            if (node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val label = (node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.text?.toString().orEmpty()).trim()
                val lower = label.lowercase(Locale.US)

                val looksLikeVideoCard = label.length >= 10 &&
                    lower !in ignoreExact &&
                    rect.width() >= minWidth &&
                    rect.height() >= 70 &&
                    rect.top >= minTop &&
                    rect.bottom <= maxBottom &&
                    !lower.startsWith("search youtube") &&
                    !lower.startsWith("go to channel")

                val clickableTarget = findClickableSelfOrParent(node)
                if (looksLikeVideoCard && clickableTarget != null) {
                    val key = "${rect.top / 40}_${rect.left / 40}"
                    if (seenRects.add(key)) {
                        // Prefer cards containing typical YouTube video metadata or wide clickable bounds
                        candidates.add(Pair(clickableTarget, label))
                    }
                }
            }

            for (i in 0 until node.childCount) {
                collect(node.getChild(i), depth + 1)
            }
        }

        collect(root, 0)

        // Sort top-to-bottom visually
        candidates.sortBy { (node, _) ->
            val r = Rect()
            node.getBoundsInScreen(r)
            r.top
        }

        // Strongly prioritize items whose descriptions mention views/minutes/ago/hours/seconds
        val richVideos = candidates.filter { (_, label) ->
            val l = label.lowercase(Locale.US)
            l.contains("view") || l.contains("minute") || l.contains("second") ||
                l.contains("hour") || l.contains("ago") || l.contains("play ") ||
                l.contains("short") || l.length > 28
        }
        val pool = if (richVideos.isNotEmpty()) richVideos else candidates

        if (pool.isEmpty()) return null

        val chosen = if (!keyword.isNullOrBlank()) {
            val kw = keyword.lowercase(Locale.US)
            pool.firstOrNull { (_, label) -> label.lowercase(Locale.US).contains(kw) }
                ?: candidates.firstOrNull { (_, label) -> label.lowercase(Locale.US).contains(kw) }
        } else {
            val targetIdx = ((index ?: 1) - 1).coerceIn(0, pool.lastIndex)
            pool[targetIdx]
        } ?: return null

        val (node, title) = chosen
        val clicked = node.performAction(AccessibilityNodeInfo.ACTION_CLICK) || tapNodeCenter(node)
        return if (clicked) title else null
    }

    fun clickNodeByText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return false

        val exact = findNode(root) { node ->
            node.isVisibleToUser && matchesLabel(node, q, exact = true)
        }
        val target = exact ?: findNode(root) { node ->
            node.isVisibleToUser && matchesLabel(node, q, exact = false)
        } ?: return false

        val clickable = findClickableSelfOrParent(target) ?: target
        return clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) || tapNodeCenter(clickable)
    }

    fun typeIntoFocusedField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findNode(root) { it.isEditable && it.isVisibleToUser }
            ?: return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun tapNodeCenter(node: AccessibilityNodeInfo): Boolean {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false
        val path = Path().apply {
            moveTo(rect.exactCenterX(), rect.exactCenterY())
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun findClickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 5) {
            if (current.isClickable) return current
            current = current.parent
            hops++
        }
        return node
    }

    private fun matchesLabel(node: AccessibilityNodeInfo, queryLower: String, exact: Boolean): Boolean {
        val t = node.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        val d = node.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
        return if (exact) {
            t == queryLower || d == queryLower
        } else {
            (t.isNotEmpty() && t.contains(queryLower)) || (d.isNotEmpty() && d.contains(queryLower))
        }
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        if (predicate(root)) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val match = findNode(child, predicate)
            if (match != null) return match
        }
        return null
    }

    fun extractVisibleScreenText(maxChars: Int = 900): String {
        val root = rootInActiveWindow ?: return ""
        val seen = LinkedHashSet<String>()

        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 25) return
            if (node.isVisibleToUser) {
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()
                if (t.length >= 2) seen.add(t)
                else if (d.length >= 3) seen.add(d)
            }
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), depth + 1)
            }
        }
        collect(root, 0)
        return seen.joinToString(". ").take(maxChars).trim()
    }

    fun clickCameraShutter(): Boolean {
        val root = rootInActiveWindow ?: return false
        val shutterLabels = listOf("shutter", "take photo", "take picture", "capture", "photo")
        val node = findNode(root) { n ->
            val desc = n.contentDescription?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
            val text = n.text?.toString()?.trim()?.lowercase(Locale.US).orEmpty()
            n.isVisibleToUser && n.isClickable && shutterLabels.any { lbl -> desc.contains(lbl) || text == lbl }
        }
        return if (node != null) {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK) || tapNodeCenter(node)
        } else {
            // Fallback: tap standard bottom-center shutter area
            val dm = resources.displayMetrics
            val path = Path().apply {
                moveTo(dm.widthPixels * 0.5f, dm.heightPixels * 0.86f)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
    }

    fun getCompactUiTree(maxItems: Int = 30): String {
        val root = rootInActiveWindow ?: return "[]"
        val items = mutableListOf<String>()
        val seen = HashSet<String>()

        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 22 || items.size >= maxItems) return
            if (node.isVisibleToUser) {
                val label = (node.text?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.contentDescription?.toString().orEmpty()).trim().take(60)
                if (label.isNotEmpty() && (node.isClickable || node.isEditable) && seen.add(label)) {
                    val role = if (node.isEditable) "input" else "btn"
                    items.add("{\"$role\":\"${label.replace("\"", "'")}\"}")
                }
            }
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), depth + 1)
            }
        }
        collect(root, 0)
        return "[${items.joinToString(",")}]"
    }

    fun captureScreenBase64(callback: (String?) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            callback(null)
            return
        }
        try {
            takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        try {
                            val hw = android.graphics.Bitmap.wrapHardwareBuffer(
                                result.hardwareBuffer,
                                result.colorSpace
                            )
                            val soft = hw?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                            result.hardwareBuffer.close()
                            if (soft == null) {
                                callback(null)
                                return
                            }
                            // Scale down cleanly to keep upload super fast on mobile data & 4GB RAM
                            val targetW = 720
                            val targetH = ((soft.height.toFloat() / soft.width.toFloat()) * targetW)
                                .toInt().coerceAtLeast(1)
                            val scaled = android.graphics.Bitmap.createScaledBitmap(soft, targetW, targetH, true)
                            val out = java.io.ByteArrayOutputStream()
                            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, out)
                            val b64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
                            callback(b64)
                        } catch (_: Exception) {
                            callback(null)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        callback(null)
                    }
                }
            )
        } catch (_: Exception) {
            callback(null)
        }
    }

    companion object {
        @Volatile
        var instance: VoiceControlAccessibilityService? = null
            private set
    }
}
