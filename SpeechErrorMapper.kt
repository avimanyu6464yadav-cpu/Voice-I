package com.example.voicecontrol

import android.speech.SpeechRecognizer

object SpeechErrorMapper {

    data class ErrorInfo(val message: String, val retryDelayMs: Long?)

    fun describe(errorCode: Int): ErrorInfo = when (errorCode) {
        SpeechRecognizer.ERROR_AUDIO -> ErrorInfo("Mic recording error.", 1500L)
        SpeechRecognizer.ERROR_CLIENT -> ErrorInfo("Client error. Recreating recognizer.", 1000L)
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ErrorInfo("Microphone permission missing.", null)
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> ErrorInfo("Network error. Offline pack needed.", 2000L)
        SpeechRecognizer.ERROR_NO_MATCH -> ErrorInfo("No speech matched.", null)
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> ErrorInfo("Speech service busy.", 2000L)
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> ErrorInfo("Speech service disconnected.", 2000L)
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ErrorInfo("Timed out waiting for speech.", null)
        12 -> ErrorInfo("Language not supported.", null)
        13 -> ErrorInfo("Offline language pack missing.", null)
        else -> ErrorInfo("Speech error ($errorCode).", 1500L)
    }
}
