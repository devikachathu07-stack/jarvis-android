package com.jarvis.assistant.util

import java.text.DecimalFormat
import java.util.Locale

object OfflineMathHelper {

    private val fmt = DecimalFormat("#.##")

    fun tryEvaluate(rawText: String): String? {
        val text = rawText.lowercase(Locale.US)
            .replace(Regex("^(?:what is|what's|whats|calculate|compute|convert)\\s+"), "")
            .replace("?", "")
            .trim()

        // 1. Percentage: "15 percent of 8500" / "20% of 500"
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(?:percent|%)\\s+of\\s+(\\d+(?:\\.\\d+)?)$").find(text)?.let {
            val p = it.groupValues[1].toDoubleOrNull() ?: return null
            val v = it.groupValues[2].toDoubleOrNull() ?: return null
            val ans = (p / 100.0) * v
            return "${fmt.format(p)} percent of ${fmt.format(v)} is ${fmt.format(ans)}."
        }

        // 2. Unit conversions
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(km|kilometers?|kilometres?)\\s+(?:to|in)\\s+(miles?|mi)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} kilometers is ${fmt.format(v * 0.621371)} miles."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(miles?|mi)\\s+(?:to|in)\\s+(km|kilometers?|kilometres?)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} miles is ${fmt.format(v * 1.60934)} kilometers."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(cm|centimeters?|centimetres?)\\s+(?:to|in)\\s+(inches?|in)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} centimeters is ${fmt.format(v / 2.54)} inches."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(inches?|in)\\s+(?:to|in)\\s+(cm|centimeters?|centimetres?)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} inches is ${fmt.format(v * 2.54)} centimeters."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(kg|kilos?|kilograms?)\\s+(?:to|in)\\s+(pounds?|lbs?)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} kilograms is ${fmt.format(v * 2.20462)} pounds."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(pounds?|lbs?)\\s+(?:to|in)\\s+(kg|kilos?|kilograms?)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} pounds is ${fmt.format(v * 0.453592)} kilograms."
        }
        Regex("^(-?\\d+(?:\\.\\d+)?)\\s*(?:degrees?\\s*)?(celsius|c)\\s+(?:to|in)\\s+(fahrenheit|f)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} degrees Celsius is ${fmt.format((v * 9.0 / 5.0) + 32.0)} degrees Fahrenheit."
        }
        Regex("^(-?\\d+(?:\\.\\d+)?)\\s*(?:degrees?\\s*)?(fahrenheit|f)\\s+(?:to|in)\\s+(celsius|c)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} degrees Fahrenheit is ${fmt.format((v - 32.0) * 5.0 / 9.0)} degrees Celsius."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(meters?|metres?|m)\\s+(?:to|in)\\s+(feet|foot|ft)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} meters is ${fmt.format(v * 3.28084)} feet."
        }
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(feet|foot|ft)\\s+(?:to|in)\\s+(meters?|metres?|m)$").find(text)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: return null
            return "${fmt.format(v)} feet is ${fmt.format(v * 0.3048)} meters."
        }

        // 3. Basic arithmetic: "1250 times 18", "100 + 250", "50 divided by 4", "90 minus 12"
        val arithRegex = Regex(
            "^(\\d+(?:\\.\\d+)?)\\s*(plus|\\+|minus|-|times|multiplied by|\\*|x|divided by|over|/)\\s*(\\d+(?:\\.\\d+)?)$"
        )
        arithRegex.find(text)?.let { match ->
            val a = match.groupValues[1].toDoubleOrNull() ?: return null
            val op = match.groupValues[2]
            val b = match.groupValues[3].toDoubleOrNull() ?: return null
            val ans = when (op) {
                "plus", "+" -> a + b
                "minus", "-" -> a - b
                "times", "multiplied by", "*", "x" -> a * b
                "divided by", "over", "/" -> {
                    if (b == 0.0) return "Cannot divide by zero."
                    a / b
                }
                else -> return null
            }
            return "The answer is ${fmt.format(ans)}."
        }

        return null
    }
}
