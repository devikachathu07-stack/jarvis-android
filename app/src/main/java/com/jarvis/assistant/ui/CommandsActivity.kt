package com.jarvis.assistant.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.jarvis.assistant.databinding.ActivityCommandsBinding

class CommandsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCommandsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCommandsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.toolbarCommands.setNavigationOnClickListener { finish() }

        binding.tvCommandsContent.text = buildString {
            appendLine("PHONE CALLS")
            appendLine("• \"Call Mom\"")
            appendLine("• \"Make a call to John\"")
            appendLine("• \"Phone 0771234567\"")
            appendLine()
            appendLine("WHATSAPP")
            appendLine("• \"Open WhatsApp\"")
            appendLine("• \"Send WhatsApp message to John saying hello\"")
            appendLine("• \"Message Mom on WhatsApp I am home\"")
            appendLine("• \"Read WhatsApp messages\"")
            appendLine("• \"Read last message\"")
            appendLine("• \"Read message from John\"")
            appendLine("• \"Clear WhatsApp messages\"")
            appendLine()
            appendLine("YOUTUBE & SCREEN VIDEO CONTROL")
            appendLine("• \"Open YouTube\"")
            appendLine("• \"Search YouTube for music\"")
            appendLine("• \"Play first video\" / \"Play second video\" / \"Play video 3\"")
            appendLine("• \"Play cricket video\"")
            appendLine("• \"Click Subscribe\" / \"Tap Settings\"")
            appendLine("• \"Type hello everyone\"")
            appendLine()
            appendLine("HOME SCREEN & NAVIGATION (4-WAY)")
            appendLine("• \"Swipe left\" / \"Next page\"")
            appendLine("• \"Swipe right\" / \"Previous page\"")
            appendLine("• \"Scroll down\" / \"Move down\"")
            appendLine("• \"Scroll up\" / \"Move up\"")
            appendLine()
            appendLine("TIME, DATE, ALARMS & TIMERS")
            appendLine("• \"What time is it?\"")
            appendLine("• \"What is the date?\"")
            appendLine("• \"Time and date\"")
            appendLine("• \"Set alarm for 7 AM\"")
            appendLine("• \"Set alarm for 6:30 PM\"")
            appendLine("• \"Set alarm in 20 minutes\"")
            appendLine("• \"Set timer for 5 minutes\"")
            appendLine("• \"Show alarms\"")
            appendLine()
            appendLine("SYSTEM, SLEEP & CONTROL BALL")
            appendLine("• \"Go sleep\" / \"Sleep mode\" / \"Pause listening\"")
            appendLine("• \"Wake up\" (shows bubble & resumes listening)")
            appendLine("• \"Hide ball\" (hidden standby; say \"wake up\" to return)")
            appendLine("• \"Go back\" / \"Go home\" / \"Recent apps\"")
            appendLine("• \"Notifications\" / \"Quick settings\"")
            appendLine("• \"Lock screen\" / \"Take screenshot\" / \"Power menu\"")
            appendLine("• \"Close panel\"")
            appendLine()
            appendLine("DRIVING MODE & SMART ROUTINES")
            appendLine("• \"Driving mode\" (Vol 95%, WA auto-read, Car BT, Maps)")
            appendLine("• \"Exit driving mode\"")
            appendLine()
            appendLine("DEVICE & MEDIA CONTROLS")
            appendLine("• \"Stop video\" / \"Pause video\" / \"Resume video\"")
            appendLine("• \"Next video\" / \"Previous video\"")
            appendLine("• \"Flashlight on\" / \"Flashlight off\"")
            appendLine("• \"Volume up\" / \"Volume down\" / \"Set volume to 50\"")
            appendLine("• \"Mute\" / \"Unmute\"")
            appendLine("• \"Brightness up\" / \"Brightness down\" / \"Set brightness to 80\"")
            appendLine("• \"Wi-Fi\" / \"Bluetooth\" / \"Battery level\"")
            appendLine("• \"Open <any installed app>\"")
            appendLine()
            appendLine("HYBRID AI BRAIN (OPTIONAL ONLINE GEMINI)")
            appendLine("• \"Jarvis, explain gravity simply\"")
            appendLine("• \"Jarvis, write a birthday wish for my friend\"")
        }
    }
}
