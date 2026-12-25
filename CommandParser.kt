package com.example.voicecontrol

import java.util.Locale

object CommandParser {

    sealed class Action {
        data object Confirm : Action()
        data object Cancel : Action()
        data object Back : Action()
        data object Home : Action()
        data object Recents : Action()
        data object ScrollDown : Action()
        data object ScrollUp : Action()
        data object ShowNumbers : Action()
        data object HideNumbers : Action()
        data class TapNumber(val index: Int) : Action()
        data class TapLabel(val label: String) : Action()
        data class OpenApp(val appName: String) : Action()
        data class Call(val target: String) : Action()
        data class SendSms(val recipient: String, val message: String) : Action()
        data object VolumeUp : Action()
        data object VolumeDown : Action()
        data class SetBrightness(val percent: Int) : Action()
        data class Torch(val enabled: Boolean?) : Action()
        data object OpenWifiSettings : Action()
        data object Stop : Action()
        data object Unknown : Action()
    }

    private val hindiDigits = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9'
    )

    private val highRiskKeywords = listOf(
        "delete", "remove", "uninstall", "pay", "payment", "send money", "transfer",
        "upi", "purchase", "buy", "मिटाओ", "हटाओ", "भुगतान", "पैसे भेजो"
    )

    fun isHighRiskLabel(label: String): Boolean {
        val lower = label.lowercase(Locale.ROOT)
        return highRiskKeywords.any { lower.contains(it) }
    }

    fun parse(rawText: String): Action {
        val text = normalizeDigits(rawText.lowercase(Locale.ROOT).trim())

        if (text in setOf("yes", "yeah", "yep", "confirm", "haan", "ha", "हाँ", "ठीक है", "करो")) {
            return Action.Confirm
        }
        if (text in setOf("no", "nope", "cancel", "nahi", "nahin", "नहीं", "रद्द")) {
            return Action.Cancel
        }
        if (text == "stop" || text.endsWith(" stop") || text.contains("रुको") || text.contains("बंद करो")) {
            return Action.Stop
        }
        if (text.contains("back") || text.contains("पीछे")) return Action.Back
        if (text.contains("home") || text.contains("होम")) return Action.Home
        if (text.contains("recent") || text.contains("रीसेंट")) return Action.Recents
        if (text.contains("scroll down") || text.contains("नीचे")) return Action.ScrollDown
        if (text.contains("scroll up") || text.contains("ऊपर")) return Action.ScrollUp
        if (text.contains("show numbers") || text.contains("numbers") || text.contains("नंबर")) return Action.ShowNumbers
        if (text.contains("hide numbers") || text.contains("clear numbers")) return Action.HideNumbers

        if (text.contains("volume up") || text.contains("louder") || text.contains("आवाज बढ़ाओ")) return Action.VolumeUp
        if (text.contains("volume down") || text.contains("quieter") || text.contains("आवाज कम करो")) return Action.VolumeDown

        val brightnessMatch = Regex("""(?:brightness|ब्राइटनेस)\s*(?:to\s*)?(\d{1,3})""").find(text)
        if (brightnessMatch != null) {
            return Action.SetBrightness(brightnessMatch.groupValues[1].toIntOrNull() ?: 50)
        }
        if (text.contains("brightness up") || text.contains("brighter")) return Action.SetBrightness(90)
        if (text.contains("brightness down") || text.contains("dim")) return Action.SetBrightness(25)

        if (text.contains("torch on") || text.contains("flashlight on") || text.contains("टॉर्च चालू")) return Action.Torch(true)
        if (text.contains("torch off") || text.contains("flashlight off") || text.contains("टॉर्च बंद")) return Action.Torch(false)
        if (text.contains("torch") || text.contains("flashlight") || text.contains("टॉर्च")) return Action.Torch(null)
        if (text.contains("wifi") || text.contains("wi-fi") || text.contains("वाईफाई")) return Action.OpenWifiSettings

        val smsMatch = Regex("""(?:send message|text|sms)\s+to\s+(.+?)\s+(?:saying|message)\s+(.+)$""").find(text)
        if (smsMatch != null) {
            return Action.SendSms(smsMatch.groupValues[1].trim(), smsMatch.groupValues[2].trim())
        }

        val callMatch = Regex("""\b(?:call|कॉल)\s+(.+)$""").find(text)
        if (callMatch != null) return Action.Call(callMatch.groupValues[1].trim())

        val tapMatch = Regex("""\b(?:tap|click|press|दबाओ|क्लिक)\s+(.+)$""").find(text)
        if (tapMatch != null) {
            val target = tapMatch.groupValues[1].trim()
            val number = target.toIntOrNull()
            return if (number != null) Action.TapNumber(number) else Action.TapLabel(target)
        }

        val appName = extractAppName(text)
        if (appName != null) return Action.OpenApp(appName)

        return Action.Unknown
    }

    private fun normalizeDigits(input: String): String =
        input.map { hindiDigits[it] ?: it }.joinToString("")

    private fun extractAppName(text: String): String? {
        val prefixes = listOf("open ", "launch ", "खोलो ", "ओपन ")
        for (prefix in prefixes) {
            val idx = text.indexOf(prefix)
            if (idx >= 0) {
                val candidate = text.substring(idx + prefix.length).trim()
                if (candidate.isNotEmpty()) return candidate
            }
        }
        return null
    }
}
