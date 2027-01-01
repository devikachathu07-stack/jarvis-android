package com.jarvis.assistant.commands

import java.util.Calendar
import java.util.Locale

object CommandProcessor {

    private val ordinalMap = mapOf(
        "first" to 1, "1st" to 1, "one" to 1, "1" to 1, "top" to 1,
        "second" to 2, "2nd" to 2, "two" to 2, "2" to 2,
        "third" to 3, "3rd" to 3, "three" to 3, "3" to 3,
        "fourth" to 4, "4th" to 4, "four" to 4, "4" to 4,
        "fifth" to 5, "5th" to 5, "five" to 5, "5" to 5
    )

    private val RX_WAKE_PREFIX = Regex("^(?:hey|ok|okay|hi|hello)?\\s*jarvis[,\\s]+")
    private val RX_NORM_CLEAN = Regex("[^a-z0-9\\s:'%+\\-.]")
    private val RX_NORM_SPACE = Regex("\\s+")
    private val RX_SLEEP_QUICK = Regex("\\b(go sleep|go to sleep|sleep mode|jarvis sleep|pause listening|stop listening|take a nap|pause jarvis|go pause|pause mode)\\b")
    private val RX_WAKE_QUICK = Regex("\\b(wake up|show ball|show control ball|come back|jarvis wake|unpause|resume listening)\\b")

    fun parse(rawInput: String): VoiceCommand {
        val original = rawInput.trim()
        val rawNorm = normalize(original)
        if (rawNorm.isEmpty()) return VoiceCommand.Unknown(original)

        // Allow addressing Jarvis directly before any command ("Hey Jarvis call mom")
        val withoutWake = rawNorm.replace(RX_WAKE_PREFIX, "").trim()
        val text = if (withoutWake.isNotEmpty() && withoutWake != rawNorm) withoutWake else rawNorm

        // 1. Help & Ball control
        if (text in listOf("help", "what can you do", "commands", "show commands")) {
            return VoiceCommand.Help
        }
        if (rawNorm in listOf("who are you", "what is your name", "whats your name", "jarvis", "hey jarvis", "hi jarvis", "hello jarvis", "hello", "hi")) {
            return VoiceCommand.Identity
        }
        if (text in listOf("close menu", "hide menu", "close panel", "hide panel", "dismiss")) {
            return VoiceCommand.ClosePanel
        }
        if (text in listOf("hide ball", "hide control ball", "stop assistant", "exit assistant", "close ball")) {
            return VoiceCommand.HideBall
        }
        if (Regex("\\b(go sleep|go to sleep|sleep mode|jarvis sleep|pause listening|stop listening|take a nap|pause jarvis|go pause|pause mode)\\b").containsMatchIn(text) ||
            text == "sleep"
        ) {
            return VoiceCommand.GoSleep
        }
        if (Regex("\\b(wake up|show ball|show control ball|come back|jarvis wake|unpause|resume listening)\\b").containsMatchIn(text) ||
            text == "wake"
        ) {
            return VoiceCommand.WakeUp
        }
        if (Regex("\\b(exit driving mode|stop driving mode|turn off driving mode|disable driving mode|end driving mode|driving mode off)\\b").containsMatchIn(text)) {
            return VoiceCommand.DrivingModeOff
        }
        if (Regex("\\b(driving mode|drive mode|car mode|start driving|enable driving mode|turn on driving mode)\\b").containsMatchIn(text)) {
            return VoiceCommand.DrivingModeOn
        }

        // 1b. Jarvis v2.0.0 Emergency SOS, Guard Mode, Clap Finder & Briefing
        if (Regex("\\b(stop sos|cancel sos|sos off|stop emergency)\\b").containsMatchIn(text)) {
            return VoiceCommand.StopSos
        }
        if (Regex("\\b(emergency sos|trigger sos|help me sos|sos alert|emergency alert|sos)\\b").containsMatchIn(text)) {
            return VoiceCommand.EmergencySos
        }
        if (Regex("\\b(stop guard mode|guard mode off|disable guard mode|disarm guard|turn off guard mode|disarm)\\b").containsMatchIn(text)) {
            return VoiceCommand.GuardModeOff
        }
        if (Regex("\\b(guard mode|start guard mode|arm guard|anti theft|protect my phone|security mode)\\b").containsMatchIn(text)) {
            return VoiceCommand.GuardModeOn
        }
        if (Regex("\\b(stop clap finder|clap finder off|disable clap finder)\\b").containsMatchIn(text)) {
            return VoiceCommand.ClapFinderOff
        }
        if (Regex("\\b(clap finder|find my phone mode|start clap finder|enable clap finder|listen for claps)\\b").containsMatchIn(text)) {
            return VoiceCommand.ClapFinderOn
        }
        if (Regex("\\b(morning briefing|daily briefing|my briefing|status report|full status)\\b").containsMatchIn(text)) {
            return VoiceCommand.MorningBriefing
        }

        // 1c. Themes (Cyan / Crimson / Emerald / Stealth)
        Regex("\\b(?:change|set|switch)?\\s*(?:theme|color|colour)\\s+(?:to\\s+)?(cyan|blue|crimson|red|iron man|emerald|green|matrix|stealth|dark|black)\\b").find(text)?.let {
            val raw = it.groupValues[1]
            val mapped = when (raw) {
                "crimson", "red", "iron man" -> "crimson"
                "emerald", "green", "matrix" -> "emerald"
                "stealth", "dark", "black" -> "stealth"
                else -> "cyan"
            }
            return VoiceCommand.SetTheme(mapped)
        }

        // 1d. Offline Screen Reader, Copy Phone Number & Note from Screen
        if (Regex("\\b(copy phone number|copy number from screen|grab phone number|extract phone number|find phone number)\\b").containsMatchIn(text)) {
            return VoiceCommand.CopyPhoneFromScreen
        }
        if (Regex("\\b(take note of this screen|save this screen|note this screen|bookmark screen)\\b").containsMatchIn(text)) {
            return VoiceCommand.NoteFromScreen
        }
        if (Regex("\\b(read this screen|read screen|read page|read aloud|read what is on screen|whats on screen|what's on screen)\\b").containsMatchIn(text)) {
            return VoiceCommand.ReadScreen
        }

        // 1e. Hands-free Voice Camera & Selfie
        if (Regex("\\b(take a selfie|take selfie|selfie time|open selfie)\\b").containsMatchIn(text)) {
            return VoiceCommand.TakePhoto(selfie = true)
        }
        if (Regex("\\b(take a photo|take photo|take a picture|take picture|cheese|capture photo)\\b").containsMatchIn(text)) {
            return VoiceCommand.TakePhoto(selfie = false)
        }

        // 1f. Auto-Scroller
        if (Regex("\\b(stop scrolling|stop auto scroll|auto scroll off|stop scroll)\\b").containsMatchIn(text)) {
            return VoiceCommand.AutoScrollStop
        }
        if (Regex("\\b(auto scroll|start scrolling|keep scrolling|scroll automatically)\\b").containsMatchIn(text)) {
            val speed = when {
                text.contains("slow") -> "slow"
                text.contains("fast") -> "fast"
                else -> "normal"
            }
            return VoiceCommand.AutoScrollStart(speed)
        }

        // 1g. Offline Voice Notes & Reminders
        if (Regex("\\b(clear notes|delete all notes|clear my notes)\\b").containsMatchIn(text)) {
            return VoiceCommand.ClearNotes
        }
        if (Regex("\\b(delete last note|remove last note)\\b").containsMatchIn(text)) {
            return VoiceCommand.DeleteLastNote
        }
        if (Regex("\\b(read my notes|read notes|show my notes|what are my notes|my notes)\\b").containsMatchIn(text)) {
            return VoiceCommand.ReadNotes
        }
        Regex("^(?:remember that|save memory|store memory)\\s+(.+?)\\s+(?:is|are|was|expires?|at)\\s+(.+)$").find(text)?.let {
            val k = it.groupValues[1].trim()
            val v = it.groupValues[2].trim()
            if (k.isNotEmpty() && v.isNotEmpty()) return VoiceCommand.SaveMemory(k, "$k is $v")
        }
        Regex("^(?:remember\\s+(?:to\\s+|that\\s+)?|add\\s+(?:a\\s+)?note\\s+|take\\s+(?:a\\s+)?note\\s+|save\\s+(?:a\\s+)?note\\s+|note\\s+)(.+)$").find(text)?.let {
            val note = it.groupValues[1].trim()
            if (note.isNotEmpty() && !note.startsWith("of this screen")) {
                return VoiceCommand.AddNote(note)
            }
        }
        Regex("^remind\\s+me\\s+in\\s+(\\d+)\\s*(hour|hours|hr|hrs|minute|minutes|min|mins)\\s+(?:to\\s+)?(.+)$").find(text)?.let {
            val amt = it.groupValues[1].toIntOrNull() ?: return@let
            val unit = it.groupValues[2]
            val task = it.groupValues[3].trim()
            val mins = if (unit.startsWith("h")) amt * 60 else amt
            if (mins > 0 && task.isNotEmpty()) return VoiceCommand.SetReminder(mins, task)
        }

        // 1h. Hands-free WhatsApp Instant Reply (RemoteInput)
        Regex("^reply\\s+to\\s+(.+?)\\s+(?:saying|say|that|:)\\s+(.+)$").find(text)?.let {
            val sender = it.groupValues[1].trim()
            val msg = it.groupValues[2].trim()
            if (sender.isNotEmpty() && msg.isNotEmpty()) return VoiceCommand.ReplyWhatsApp(sender, msg)
        }
        Regex("^(?:reply|quick reply)\\s+(?:saying|say|that|:)?\\s*(.+)$").find(text)?.let {
            val msg = it.groupValues[1].trim()
            if (msg.isNotEmpty()) return VoiceCommand.ReplyWhatsApp(null, msg)
        }

        // 1i. Offline Calculator & Unit Converter
        com.jarvis.assistant.util.OfflineMathHelper.tryEvaluate(text)?.let { ans ->
            return VoiceCommand.Calculate(ans)
        }

        // 1j. Custom Offline Macro / Routine runner
        Regex("^(?:run|execute|start)\\s+(?:macro|routine)\\s+(.+)$").find(text)?.let {
            val name = it.groupValues[1].trim()
            if (name.isNotEmpty()) return VoiceCommand.RunMacro(name)
        }

        // 1k. Jarvis v3.0.0 Vision, Autonomous Screen Agent, Translator, Speedometer, Dynamic Island
        if (Regex("\\b(stop translator|exit translator|translator mode off|translator off)\\b").containsMatchIn(text)) {
            return VoiceCommand.TranslatorModeOff
        }
        if (Regex("\\b(translator mode|start translator|sinhala translator|voice translator)\\b").containsMatchIn(text)) {
            return VoiceCommand.TranslatorModeOn
        }
        if (Regex("\\b(what is on this screen|what's on this screen|whats on this screen|describe this screen|look at this|scan this screen|solve this|eyes of jarvis|vision scan|translate this screen)\\b").containsMatchIn(text)) {
            val p = when {
                text.contains("translate") -> "Translate all important visible text on this screen into natural Sinhala and summarize it in 2 short sentences."
                text.contains("solve") -> "Solve the question or math problem visible on this screen concisely."
                else -> "Briefly describe what is visible on this screen in 2 short spoken sentences."
            }
            return VoiceCommand.VisionScan(p)
        }
        Regex("^(?:translate)\\s+(.+)$").find(text)?.let {
            val phrase = it.groupValues[1].trim()
            if (phrase.isNotEmpty()) return VoiceCommand.TranslateText(phrase)
        }
        Regex("^(?:agent|auto do|do this)\\s+(.+)$").find(text)?.let {
            val goal = it.groupValues[1].trim()
            if (goal.isNotEmpty()) return VoiceCommand.RunAgent(goal)
        }
        if (Regex("\\b(hide speedometer|stop speedometer|speedometer off|close speedometer)\\b").containsMatchIn(text)) {
            return VoiceCommand.SpeedometerOff
        }
        if (Regex("\\b(show speedometer|open speedometer|start speedometer|speedometer|hud speed)\\b").containsMatchIn(text)) {
            return VoiceCommand.SpeedometerOn
        }
        if (Regex("\\b(dynamic island|toggle island|show island|hide island)\\b").containsMatchIn(text)) {
            return VoiceCommand.DynamicIslandToggle
        }

        // 1l. Encrypted Long-Term Memory Vault
        if (Regex("\\b(clear memories|clear memory|wipe vault|delete all memories)\\b").containsMatchIn(text)) {
            return VoiceCommand.ClearMemories
        }
        if (Regex("\\b(list memories|my memories|show memories|what do you remember)\\b").containsMatchIn(text)) {
            return VoiceCommand.ListMemories
        }
        Regex("^(?:recall|what is my|whats my|when is|when is my|where did i)\\s+(.+)$").find(text)?.let {
            val q = it.groupValues[1].trim()
            if (q.isNotEmpty() && !q.contains("time") && !q.contains("date") && !q.contains("name") && !q.contains("battery")) {
                // Only treat as recall if it matches common vault phrasing; executor falls back nicely
                if (Regex("\\b(password|birthday|insurance|parked|pin|code|wifi|remembered|memory|vault|number|address)\\b").containsMatchIn(q)) {
                    return VoiceCommand.RecallMemory(q)
                }
            }
        }

        // 1m. PC / Laptop Remote Control Bridge (Local Wi-Fi)
        when {
            Regex("\\b(lock my laptop|lock laptop|lock my pc|lock pc|lock computer)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("lock")
            Regex("\\b(sleep my laptop|sleep laptop|sleep pc|sleep computer)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("sleep")
            Regex("\\b(shutdown pc|shut down pc|shutdown laptop|shut down laptop|turn off laptop|turn off pc)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("shutdown")
            Regex("\\b(mute pc|mute laptop|mute computer)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("mute")
            Regex("\\b(pause pc|pause laptop|pause video on pc|pause youtube on laptop|play on pc)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("pause")
            Regex("\\b(ping pc|test pc|check laptop)\\b").containsMatchIn(text) ->
                return VoiceCommand.PcCommand("ping")
        }
        Regex("^open\\s+(.+?)\\s+on\\s+(?:my\\s+)?(?:pc|laptop|computer)$").find(text)?.let {
            val app = it.groupValues[1].trim()
            if (app.isNotEmpty()) return VoiceCommand.PcCommand("open_app", app)
        }

        // 2. Time & Date
        if (Regex("\\b(time and date|date and time)\\b").containsMatchIn(text)) {
            return VoiceCommand.TellTimeAndDate
        }
        val asksTime = Regex("\\b(what time|what is the time|current time|tell me the time|what's the time|whats the time|time now)\\b").containsMatchIn(text) || text == "time"
        val asksDate = Regex("\\b(what date|what is the date|what's the date|whats the date|today's date|todays date|what day is it|current date|tell me the date|date today)\\b").containsMatchIn(text) || text == "date" || text == "today"
        if (asksTime && asksDate) return VoiceCommand.TellTimeAndDate
        if (asksTime) return VoiceCommand.TellTime
        if (asksDate) return VoiceCommand.TellDate

        // 3. Alarms & Timers
        parseTimerCommand(text)?.let { return it }
        parseAlarmCommand(text)?.let { return it }
        if (Regex("\\b(show alarms|open alarms|my alarms|open clock|clock app)\\b").containsMatchIn(text)) {
            return VoiceCommand.OpenAlarms
        }

        // 4. WhatsApp reading
        if (Regex("\\b(clear|delete)\\s+(whatsapp\\s+)?messages?\\b").containsMatchIn(text)) {
            return VoiceCommand.ClearWhatsAppMessages
        }
        parseReadWhatsAppCommand(text)?.let { return it }

        // 5. WhatsApp sending / dictating
        parseSendWhatsAppCommand(text)?.let { return it }

        // 6. YouTube search / play visible video / open
        parseYouTubeCommand(text)?.let { return it }

        // 7. Generic screen click / type
        Regex("^(?:click|tap|press|select)\\s+(?:on\\s+)?(?:the\\s+)?(.+)$").find(text)?.let {
            val label = it.groupValues[1].trim()
            if (label.isNotEmpty() && label !in listOf("back", "home")) {
                return VoiceCommand.ClickText(label)
            }
        }
        Regex("^(?:type|write|enter|dictate)\\s+(?:message\\s+|text\\s+)?(.+)$").find(text)?.let {
            val content = it.groupValues[1].trim()
            if (content.isNotEmpty()) return VoiceCommand.TypeText(content)
        }

        // 8. Calling
        Regex("^(?:make\\s+a\\s+call\\s+to|call|phone|dial|ring)\\s+(.+)$").find(text)?.let {
            val target = it.groupValues[1]
                .replace(Regex("^(?:my|the)\\s+"), "")
                .trim()
            if (target.isNotEmpty()) return VoiceCommand.Call(target)
        }

        // 9. Screen navigation & Home screen swipe (Up / Down / Left / Right)
        parseSwipeCommand(text)?.let { return it }

        // 10. System / Global actions
        when {
            Regex("\\b(go back|navigate back|press back)\\b").containsMatchIn(text) || text == "back" ->
                return VoiceCommand.PerformSystem(SystemAction.BACK)
            Regex("\\b(go home|home screen|go to home|press home)\\b").containsMatchIn(text) || text == "home" ->
                return VoiceCommand.PerformSystem(SystemAction.HOME)
            Regex("\\b(recent apps|recents|overview|switch apps|app switcher|open recents)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.RECENTS)
            Regex("\\b(notifications|open notifications|notification shade|show notifications|pull down notifications)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.NOTIFICATIONS)
            Regex("\\b(quick settings|control center|control panel|open quick settings)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.QUICK_SETTINGS)
            Regex("\\b(lock screen|lock phone|lock device|turn off screen|sleep screen|lock)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.LOCK_SCREEN)
            Regex("\\b(take screenshot|take a screenshot|screenshot|screen capture|capture screen)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.SCREENSHOT)
            Regex("\\b(power menu|power dialog|power options|restart menu|shutdown menu)\\b").containsMatchIn(text) ->
                return VoiceCommand.PerformSystem(SystemAction.POWER_DIALOG)
        }

        // 11. Flashlight
        when {
            Regex("\\b(flashlight|torch|flash|light)\\s+(on)\\b").containsMatchIn(text) ||
                Regex("\\b(turn on|switch on|enable)\\s+(the\\s+)?(flashlight|torch|flash|light)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetFlashlight(true)
            Regex("\\b(flashlight|torch|flash|light)\\s+(off)\\b").containsMatchIn(text) ||
                Regex("\\b(turn off|switch off|disable)\\s+(the\\s+)?(flashlight|torch|flash|light)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetFlashlight(false)
            text in listOf("flashlight", "torch", "toggle flashlight", "toggle torch") ->
                return VoiceCommand.SetFlashlight(null)
        }

        // 12. Volume
        Regex("\\b(?:set\\s+)?volume\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:percent|%)?\\b").find(text)?.let {
            val pct = it.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
            if (pct != null) return VoiceCommand.SetVolumePercent(pct)
        }
        when {
            Regex("\\b(max volume|full volume|volume max|volume full)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetVolumePercent(100)
            Regex("\\b(volume up|increase volume|turn up volume|louder|sound up|raise volume)\\b").containsMatchIn(text) ->
                return VoiceCommand.VolumeUp
            Regex("\\b(volume down|decrease volume|turn down volume|quieter|sound down|lower volume|softer)\\b").containsMatchIn(text) ->
                return VoiceCommand.VolumeDown
            Regex("\\b(unmute|sound on|volume on)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetMute(false)
            Regex("\\b(mute|silent|silence|sound off|volume off)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetMute(true)
        }

        // 13. Brightness
        Regex("\\b(?:set\\s+)?brightness\\s+(?:to\\s+)?(\\d{1,3})\\s*(?:percent|%)?\\b").find(text)?.let {
            val pct = it.groupValues[1].toIntOrNull()?.coerceIn(5, 100)
            if (pct != null) return VoiceCommand.SetBrightnessPercent(pct)
        }
        when {
            Regex("\\b(max brightness|full brightness|brightness max)\\b").containsMatchIn(text) ->
                return VoiceCommand.SetBrightnessPercent(100)
            Regex("\\b(brightness up|increase brightness|brighter|raise brightness|screen brighter)\\b").containsMatchIn(text) ->
                return VoiceCommand.BrightnessUp
            Regex("\\b(brightness down|decrease brightness|dimmer|lower brightness|dim screen|screen dimmer)\\b").containsMatchIn(text) ->
                return VoiceCommand.BrightnessDown
        }

        // 14. Settings panels & Battery
        when {
            Regex("\\b(wifi|wi-fi|wi fi|wireless)\\b").containsMatchIn(text) ->
                return VoiceCommand.OpenWifi
            Regex("\\b(bluetooth)\\b").containsMatchIn(text) ->
                return VoiceCommand.OpenBluetooth
            Regex("\\b(battery|battery level|battery percentage|how much battery|charge level)\\b").containsMatchIn(text) ->
                return VoiceCommand.BatteryStatus
            text in listOf("settings", "open settings", "device settings", "phone settings") ->
                return VoiceCommand.OpenSettings
        }

        // 15. Media Controls (placed before generic open/play so "stop video" / "pause video" always win)
        when {
            Regex("\\b(stop video|stop the video|stop playing|stop playback|stop music|stop song|stop media|pause video|pause the video|pause music|pause song|pause playback|pause media|post video|pose video|hold video)\\b").containsMatchIn(text) ||
                text in listOf("pause", "stop") ->
                return VoiceCommand.Media(MediaAction.PAUSE)
            Regex("\\b(resume video|resume the video|resume music|resume playback|continue video|continue playing|unpause video|unpause|play again|start video)\\b").containsMatchIn(text) ||
                text in listOf("resume", "continue") ->
                return VoiceCommand.Media(MediaAction.PLAY)
            text in listOf("play pause", "toggle playback", "play or pause") ->
                return VoiceCommand.Media(MediaAction.PLAY_PAUSE)
            text in listOf("next song", "next track", "next video", "skip", "skip video") ->
                return VoiceCommand.Media(MediaAction.NEXT)
            text in listOf("previous song", "previous track", "previous video", "last song") ->
                return VoiceCommand.Media(MediaAction.PREVIOUS)
        }

        // 16. Direct app open commands (WhatsApp, YouTube, or any installed app)
        Regex("^(?:open|launch|start|run)\\s+(?:the\\s+)?(.+?)(?:\\s+app)?$").find(text)?.let {
            val app = it.groupValues[1].trim()
            return when (app) {
                "whatsapp", "whats app", "wa" -> VoiceCommand.OpenWhatsApp
                "youtube", "you tube", "yt" -> VoiceCommand.OpenYouTube
                "settings" -> VoiceCommand.OpenSettings
                "clock", "alarm", "alarms" -> VoiceCommand.OpenAlarms
                else -> VoiceCommand.OpenApp(app)
            }
        }

        // Short exact app names
        when (text) {
            "whatsapp", "whats app" -> return VoiceCommand.OpenWhatsApp
            "youtube", "you tube" -> return VoiceCommand.OpenYouTube
        }

        return VoiceCommand.Unknown(original)
    }

    private fun normalize(input: String): String {
        return input
            .lowercase(Locale.US)
            .replace(RX_NORM_CLEAN, " ")
            .replace(RX_NORM_SPACE, " ")
            .trim()
    }

    private fun parseReadWhatsAppCommand(text: String): VoiceCommand? {
        val isRead = Regex("\\b(read|check|tell me|what are|any new|show)\\b").containsMatchIn(text)
        val mentionsMsg = Regex("\\b(whatsapp|whats app|message|messages|msg|msgs|texts?)\\b").containsMatchIn(text)
        if (!isRead || !mentionsMsg) return null

        // "read whatsapp message from john"
        Regex("\\bfrom\\s+([a-z0-9\\s]+)$").find(text)?.let {
            val sender = it.groupValues[1].trim()
            if (sender.isNotEmpty()) {
                return VoiceCommand.ReadWhatsAppMessages(senderFilter = sender, latestOnly = false)
            }
        }
        val latestOnly = Regex("\\b(last|latest|newest)\\b").containsMatchIn(text)
        return VoiceCommand.ReadWhatsAppMessages(senderFilter = null, latestOnly = latestOnly)
    }

    private fun parseSendWhatsAppCommand(text: String): VoiceCommand? {
        // Pattern A: "send whatsapp message to <name> saying/that/message <msg>"
        val patterns = listOf(
            Regex("^(?:send\\s+)?(?:a\\s+)?(?:whatsapp|whats app)\\s+(?:message\\s+)?to\\s+(.+?)\\s+(?:saying|say|that|message|text|:)\\s+(.+)$"),
            Regex("^(?:send\\s+)?(?:a\\s+)?message\\s+to\\s+(.+?)\\s+(?:on|in|via)\\s+(?:whatsapp|whats app)\\s+(?:saying|say|that|:)?\\s*(.+)$"),
            Regex("^(?:message|text|tell|whatsapp|whats app)\\s+(.+?)\\s+(?:on|in|via)\\s+(?:whatsapp|whats app)\\s+(?:saying|say|that|:)?\\s*(.+)$"),
            Regex("^(?:send\\s+)?(?:a\\s+)?message\\s+(?:on|in|via)\\s+(?:whatsapp|whats app)\\s+to\\s+(.+?)\\s+(?:saying|say|that|:)?\\s*(.+)$"),
            Regex("^(?:whatsapp|whats app)\\s+([a-z0-9]+)\\s+(?:saying|say|that)?\\s*(.+)$"),
            Regex("^send\\s+(?:a\\s+)?message\\s+to\\s+(.+?)\\s+(?:saying|say|that)\\s+(.+)$")
        )
        for (regex in patterns) {
            val match = regex.find(text)
            if (match != null) {
                val recipient = match.groupValues[1].trim()
                val message = match.groupValues[2].trim()
                if (recipient.isNotEmpty() && message.isNotEmpty()) {
                    return VoiceCommand.SendWhatsAppMessage(recipient, message)
                }
            }
        }
        return null
    }

    private fun parseYouTubeCommand(text: String): VoiceCommand? {
        // Search YouTube
        val searchPatterns = listOf(
            Regex("^search\\s+(?:on\\s+)?(?:youtube|you tube)\\s+(?:for\\s+)?(.+)$"),
            Regex("^(?:youtube|you tube)\\s+search\\s+(?:for\\s+)?(.+)$"),
            Regex("^play\\s+(.+?)\\s+on\\s+(?:youtube|you tube)$")
        )
        for (pattern in searchPatterns) {
            pattern.find(text)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.isNotEmpty()) return VoiceCommand.SearchYouTube(query)
            }
        }

        // Play visible video on YouTube menu/feed (including natural phrasing & "on screen")
        if (Regex("^(?:play|open|watch|start)\\s+(?:a\\s+|the\\s+|this\\s+|that\\s+|top\\s+|first\\s+)?(?:youtube\\s+|visible\\s+)?(?:video|one)(?:\\s+(?:on|here|from)\\s+(?:the\\s+)?(?:screen|menu|home|feed))?$").matches(text) ||
            Regex("^play\\s+(?:the\\s+)?first\\s+(?:youtube\\s+)?video$").containsMatchIn(text) ||
            text in listOf("play this", "play that", "watch this", "open video", "click video", "play the video", "play visible video")
        ) {
            return VoiceCommand.PlayVisibleYouTubeVideo(index = 1)
        }

        // "play second video", "play video 3", "open 2nd video", "play number 2"
        Regex("^(?:play|open|watch|click)\\s+(?:the\\s+)?(first|1st|one|1|second|2nd|two|2|third|3rd|three|3|fourth|4th|four|4|fifth|5th|five|5)\\s+(?:youtube\\s+)?(?:video|one)$").find(text)?.let {
            val idx = ordinalMap[it.groupValues[1]] ?: 1
            return VoiceCommand.PlayVisibleYouTubeVideo(index = idx)
        }
        Regex("^(?:play|open|watch|click)\\s+(?:the\\s+)?(?:video\\s+)?(?:number\\s+)?(\\d|one|two|three|four|five)$").find(text)?.let {
            val idx = ordinalMap[it.groupValues[1]] ?: it.groupValues[1].toIntOrNull() ?: 1
            return VoiceCommand.PlayVisibleYouTubeVideo(index = idx)
        }

        // "play video about cricket" / "play cricket video"
        Regex("^(?:play|watch)\\s+(?:the\\s+)?video\\s+(?:called|titled|about|with)\\s+(.+)$").find(text)?.let {
            val kw = it.groupValues[1].trim()
            if (kw.isNotEmpty() && !kw.endsWith("screen")) {
                return VoiceCommand.PlayVisibleYouTubeVideo(keyword = kw)
            }
        }
        Regex("^(?:play|watch)\\s+(?:the\\s+)?(.+?)\\s+video$").find(text)?.let {
            val kw = it.groupValues[1].trim()
            if (kw in listOf("this", "that", "a", "the", "visible", "current", "top", "stop", "pause", "post", "pose", "resume", "next", "previous", "last")) {
                return if (kw in listOf("this", "that", "a", "the", "visible", "current", "top")) {
                    VoiceCommand.PlayVisibleYouTubeVideo(index = 1)
                } else {
                    null
                }
            }
            val ordinal = ordinalMap[kw]
            return if (ordinal != null) {
                VoiceCommand.PlayVisibleYouTubeVideo(index = ordinal)
            } else {
                VoiceCommand.PlayVisibleYouTubeVideo(keyword = kw)
            }
        }

        return null
    }

    private fun parseSwipeCommand(text: String): VoiceCommand? {
        // Guard against volume/brightness/shutdown/power words containing "up"/"down"
        val isHardwareWord = Regex("\\b(volume|sound|brightness|shut\\s*down|turn\\s+down|turn\\s+up|call|alarm|timer)\\b").containsMatchIn(text)
        if (isHardwareWord) return null

        val scrollWord = "(?:scroll|scall|scrol|scrawl|school)"
        return when {
            Regex("\\b($scrollWord\\s+(?:to\\s+|a\\s+bit\\s+|screen\\s+|page\\s+|the\\s+)?down|move\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?down|page\\s+down|swipe\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?up|go\\s+down)\\b").containsMatchIn(text) ||
                text == "down" ->
                VoiceCommand.Swipe(SwipeDirection.DOWN)

            Regex("\\b($scrollWord\\s+(?:to\\s+|a\\s+bit\\s+|screen\\s+|page\\s+|the\\s+)?up|move\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?up|page\\s+up|swipe\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?down|go\\s+up)\\b").containsMatchIn(text) ||
                text == "up" ->
                VoiceCommand.Swipe(SwipeDirection.UP)

            Regex("\\b(?:swipe|scroll|move|go)\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?left\\b").containsMatchIn(text) ||
                text in listOf("left", "next page", "page right") ->
                VoiceCommand.Swipe(SwipeDirection.LEFT)

            Regex("\\b(?:swipe|scroll|move|go)\\s+(?:the\\s+)?(?:home\\s+)?(?:screen\\s+)?right\\b").containsMatchIn(text) ||
                text in listOf("right", "previous page", "page left") ->
                VoiceCommand.Swipe(SwipeDirection.RIGHT)

            else -> null
        }
    }

    private fun parseAlarmCommand(text: String): VoiceCommand? {
        if (!Regex("\\b(alarm|wake me up)\\b").containsMatchIn(text)) return null

        // Relative alarm: "set alarm in 20 minutes" / "alarm in 1 hour"
        Regex("\\bin\\s+(\\d+)\\s*(hour|hours|hr|hrs|minute|minutes|min|mins)\\b").find(text)?.let {
            val amount = it.groupValues[1].toIntOrNull() ?: return null
            val unit = it.groupValues[2]
            val cal = Calendar.getInstance()
            if (unit.startsWith("h")) cal.add(Calendar.HOUR_OF_DAY, amount)
            else cal.add(Calendar.MINUTE, amount)
            return VoiceCommand.SetAlarm(
                hour24 = cal.get(Calendar.HOUR_OF_DAY),
                minute = cal.get(Calendar.MINUTE),
                label = "Jarvis Alarm"
            )
        }

        // Absolute alarm: "set alarm for 7:30 am", "alarm 6 pm", "wake me up at 08 15"
        val timeRegex = Regex("(?:for|at)?\\s*(\\d{1,2})(?:[:.\\s](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)?\\b")
        // Search after alarm / wake me up keyword
        val afterKeyword = text.substringAfter("alarm", text.substringAfter("wake me up", text))
        val match = timeRegex.find(afterKeyword.trim()) ?: return null
        val rawHour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: 0
        val meridiem = match.groupValues[3].replace(".", "")

        if (rawHour !in 0..23 || minute !in 0..59) return null

        val hour24 = when {
            meridiem == "pm" && rawHour in 1..11 -> rawHour + 12
            meridiem == "am" && rawHour == 12 -> 0
            meridiem.isEmpty() && rawHour in 1..23 -> rawHour
            else -> rawHour
        }

        return VoiceCommand.SetAlarm(
            hour24 = hour24,
            minute = minute,
            label = "Jarvis Alarm"
        )
    }

    private fun parseTimerCommand(text: String): VoiceCommand? {
        if (!text.contains("timer")) return null
        var totalSeconds = 0
        Regex("(\\d+)\\s*(hour|hours|hr|hrs)").find(text)?.let {
            totalSeconds += (it.groupValues[1].toIntOrNull() ?: 0) * 3600
        }
        Regex("(\\d+)\\s*(minute|minutes|min|mins)").find(text)?.let {
            totalSeconds += (it.groupValues[1].toIntOrNull() ?: 0) * 60
        }
        Regex("(\\d+)\\s*(second|seconds|sec|secs)").find(text)?.let {
            totalSeconds += it.groupValues[1].toIntOrNull() ?: 0
        }
        return if (totalSeconds > 0) {
            VoiceCommand.SetTimer(seconds = totalSeconds, label = "Jarvis Timer")
        } else null
    }
}
