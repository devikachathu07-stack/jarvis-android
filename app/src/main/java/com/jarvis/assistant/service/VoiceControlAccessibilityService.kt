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
                // Scroll content down: finger moves bottom -> top (avoid bottom nav/miniplayer!)
                startX = w * 0.5f
                startY = h * 0.72f
                endX = w * 0.5f
                endY = h * 0.22f
            }
            SwipeDirection.UP -> {
                // Scroll content up: finger moves top -> bottom (avoid status bar/search bar!)
                startX = w * 0.5f
                startY = h * 0.26f
                endX = w * 0.5f
                endY = h * 0.76f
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
        val stroke = GestureDescription.StrokeDescription(path, 0L, 200L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val dispatched = try {
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {
            false
        }
        if (dispatched) return true

        // Fallback: native accessibility scroll on the largest scrollable container (works on YouTube, Chrome, Settings, etc.)
        if (direction == SwipeDirection.DOWN || direction == SwipeDirection.UP) {
            val root = rootInActiveWindow ?: return false
            val scrollable = findLargestScrollable(root) ?: return false
            val action = if (direction == SwipeDirection.DOWN) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            } else {
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            }
            return scrollable.performAction(action)
        }
        return false
    }

    private fun findLargestScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 20) return
            if (node.isVisibleToUser && node.isScrollable) {
                val r = Rect()
                node.getBoundsInScreen(r)
                val area = r.width().coerceAtLeast(0) * r.height().coerceAtLeast(0)
                if (area > bestArea) {
                    bestArea = area
                    best = node
                }
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return best
    }

    /**
     * Scans the current YouTube screen's accessibility tree (including modern Litho/Compose cards)
     * to find visible video cards and taps either the Nth visible video (1-based) or matching keyword.
     */
    fun playVisibleYouTubeVideo(index: Int? = null, keyword: String? = null): String? {
        val root = rootInActiveWindow ?: return null
        val dm = resources.displayMetrics
        val minTop = (dm.heightPixels * 0.08f).toInt()
        val maxBottom = (dm.heightPixels * 0.90f).toInt()
        val minWidth = (dm.widthPixels * 0.28f).toInt()
        val bandPx = (dm.heightPixels * 0.14f).toInt().coerceAtLeast(110)

        data class VideoCandidate(
            val node: AccessibilityNodeInfo,
            val tapRect: Rect,
            val label: String,
            val score: Int
        )

        val candidates = mutableListOf<VideoCandidate>()
        val largeThumbnails = mutableListOf<Rect>()

        val ignoreExact = setOf(
            "home", "shorts", "subscriptions", "you", "library",
            "search", "search youtube", "cast", "notifications", "create", "explore",
            "all", "music", "gaming", "news", "live", "podcasts", "new to you", "watched",
            "more options", "action menu", "navigate up", "back", "menu",
            "close", "share", "like", "dislike", "comment", "comments", "subscribe",
            "subscribed", "remix", "clip", "download", "save", "thanks",
            "miniplayer", "play video", "pause video", "next video", "previous video",
            "voice search", "youtube"
        )

        fun collect(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 34) return
            if (node.isVisibleToUser) {
                val rect = Rect()
                node.getBoundsInScreen(rect)

                // Track large thumbnail/media boxes as a visual fallback
                if (rect.width() >= (dm.widthPixels * 0.65f).toInt() &&
                    rect.height() in 140..(dm.heightPixels * 0.45f).toInt() &&
                    rect.top >= minTop &&
                    rect.bottom <= maxBottom
                ) {
                    val cls = node.className?.toString().orEmpty()
                    if (cls.contains("Image") || cls.contains("ViewGroup") || node.isClickable) {
                        largeThumbnails.add(Rect(rect))
                    }
                }

                val label = (node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                    ?: node.text?.toString().orEmpty()).trim()
                val lower = label.lowercase(Locale.US)

                val isNoise = label.length < 8 ||
                    lower in ignoreExact ||
                    lower.startsWith("search youtube") ||
                    lower.startsWith("go to channel") ||
                    lower.startsWith("action menu") ||
                    lower.startsWith("more options") ||
                    lower == "play" || lower == "pause"

                if (!isNoise &&
                    rect.width() >= minWidth &&
                    rect.height() >= 28 &&
                    rect.top >= minTop &&
                    rect.bottom <= maxBottom
                ) {
                    val card = findClickableCard(node, dm.widthPixels, dm.heightPixels)
                    val cardRect = Rect()
                    card.getBoundsInScreen(cardRect)
                    // Avoid picking giant RecyclerView wrappers or tiny corner icon buttons
                    val tapRect = if (cardRect.height() in 60..(dm.heightPixels * 0.60f).toInt() &&
                        cardRect.width() >= (dm.widthPixels * 0.45f).toInt()
                    ) {
                        cardRect
                    } else {
                        rect
                    }

                    var score = 0
                    if (lower.contains("view")) score += 4
                    if (lower.contains("minute") || lower.contains("second") || lower.contains("hour")) score += 4
                    if (lower.contains("ago") || lower.contains("streamed") || lower.contains("premiered")) score += 3
                    if (lower.contains("play ")) score += 2
                    if (label.length > 26) score += 2
                    if (tapRect.width() >= (dm.widthPixels * 0.70f).toInt()) score += 2
                    if (card.isClickable && cardRect.height() <= (dm.heightPixels * 0.55f).toInt()) score += 2

                    candidates.add(VideoCandidate(card, tapRect, label, score))
                }
            }

            for (i in 0 until node.childCount) {
                collect(node.getChild(i), depth + 1)
            }
        }

        collect(root, 0)

        // Sort by visual top, then highest video-metadata score
        val sorted = candidates.sortedWith(compareBy<VideoCandidate> { it.tapRect.top }.thenByDescending { it.score })

        // Deduplicate nodes belonging to the same video card band
        val uniqueVideos = mutableListOf<VideoCandidate>()
        for (cand in sorted) {
            val existingIdx = uniqueVideos.indexOfFirst {
                kotlin.math.abs(it.tapRect.top - cand.tapRect.top) < bandPx &&
                    kotlin.math.abs(it.tapRect.centerX() - cand.tapRect.centerX()) < (dm.widthPixels * 0.35f).toInt()
            }
            if (existingIdx == -1) {
                uniqueVideos.add(cand)
            } else if (cand.score > uniqueVideos[existingIdx].score) {
                uniqueVideos[existingIdx] = cand
            }
        }

        // Strongly prefer metadata-rich video cards when present
        val richVideos = uniqueVideos.filter { it.score >= 4 }
        val pool = if (richVideos.isNotEmpty()) richVideos else uniqueVideos

        val chosen = if (pool.isNotEmpty()) {
            if (!keyword.isNullOrBlank()) {
                val kw = keyword.lowercase(Locale.US)
                pool.firstOrNull { it.label.lowercase(Locale.US).contains(kw) }
                    ?: uniqueVideos.firstOrNull { it.label.lowercase(Locale.US).contains(kw) }
                    ?: candidates.firstOrNull { it.label.lowercase(Locale.US).contains(kw) }
            } else {
                val targetIdx = ((index ?: 1) - 1).coerceIn(0, pool.lastIndex)
                pool[targetIdx]
            }
        } else {
            null
        }

        if (chosen != null) {
            val r = chosen.tapRect
            // Tap slightly toward upper-center of the card (hits thumbnail/title, avoids bottom-right 3-dot menu!)
            val tapX = r.exactCenterX()
            val tapY = if (r.height() > 220) {
                r.top + (r.height() * 0.40f)
            } else {
                r.exactCenterY()
            }
            val tapped = tapPoint(tapX, tapY) || chosen.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            return if (tapped) chosen.label else null
        }

        // Visual thumbnail fallback if YouTube hid all text labels on the card
        if (keyword.isNullOrBlank() && largeThumbnails.isNotEmpty()) {
            val sortedThumbs = largeThumbnails.distinctBy { it.top / bandPx }.sortedBy { it.top }
            val targetIdx = ((index ?: 1) - 1).coerceIn(0, sortedThumbs.lastIndex)
            val r = sortedThumbs[targetIdx]
            if (tapPoint(r.exactCenterX(), r.exactCenterY())) {
                return "video ${targetIdx + 1}"
            }
        }

        return null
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
        return tapPoint(rect.exactCenterX(), rect.exactCenterY())
    }

    private fun tapPoint(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 55L)
        return try {
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        } catch (_: Exception) {
            false
        }
    }

    private fun findClickableCard(node: AccessibilityNodeInfo, screenW: Int, screenH: Int): AccessibilityNodeInfo {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        var best: AccessibilityNodeInfo = node
        val maxH = (screenH * 0.62f).toInt()
        while (current != null && hops < 10) {
            if (current.isClickable) {
                val r = Rect()
                current.getBoundsInScreen(r)
                if (r.height() <= maxH && r.width() >= (screenW * 0.35f).toInt()) {
                    best = current
                }
            }
            current = current.parent
            hops++
        }
        return best
    }

    private fun findClickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 8) {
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
