package com.example.voicecontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Locale

class VoiceForegroundService : Service(), TextToSpeech.OnInitListener {

    companion object {
        const val CHANNEL_ID = "voice_control_channel"
        const val NOTIFICATION_ID = 101
        const val ACTION_START_LOOP = "com.example.voicecontrol.ACTION_START_LOOP"
        const val ACTION_LISTEN_ONCE = "com.example.voicecontrol.ACTION_LISTEN_ONCE"
        const val ACTION_STOP_SERVICE = "com.example.voicecontrol.ACTION_STOP_SERVICE"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val confirmationManager = ConfirmationManager()
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var continuousLoop = true
    private var wakeWordArmed = false
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Say \"Hey Phone\"..."))
        tts = TextToSpeech(this, this)
        initRecognizer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                continuousLoop = false
                speak("Stopped")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_LISTEN_ONCE -> {
                wakeWordArmed = true
                startListening()
            }
            else -> {
                continuousLoop = true
                startListening()
            }
        }
        return START_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            ttsReady = true
        }
    }

    private fun initRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    releaseSpeechAudioFocus()
                    val heard = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    handleUtterance(heard)
                    scheduleNextCycle(450L)
                }

                override fun onError(error: Int) {
                    releaseSpeechAudioFocus()
                    val info = SpeechErrorMapper.describe(error)
                    if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                        error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    ) {
                        updateNotification(info.message)
                    }
                    if (error == SpeechRecognizer.ERROR_CLIENT ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                    ) {
                        initRecognizer()
                    }
                    scheduleNextCycle(info.retryDelayMs ?: 500L)
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }
    }

    private fun scheduleNextCycle(delayMs: Long) {
        if (!continuousLoop) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = Runnable { startListening() }

    private fun startListening() {
        val recognizer = speechRecognizer ?: run {
            initRecognizer()
            speechRecognizer
        } ?: return

        requestSpeechAudioFocus()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
        mainHandler.post { runCatching { recognizer.startListening(intent) } }
    }

    private fun handleUtterance(heard: String) {
        val normalized = heard.lowercase(Locale.ROOT).trim()
        if (normalized.isEmpty()) return

        if (normalized == "stop" || normalized.contains("रुको") || normalized.contains("बंद करो")) {
            continuousLoop = false
            wakeWordArmed = false
            confirmationManager.cancel()
            speak("Stopped")
            stopSelf()
            return
        }

        if (confirmationManager.hasPending()) {
            executeCommand(normalized)
            return
        }

        val wakeRegex = Regex("""\b(hey phone|hi phone|हे फोन)\b""")
        if (wakeRegex.containsMatchIn(normalized)) {
            val commandPart = normalized.replace(wakeRegex, "").trim()
            if (commandPart.isNotEmpty()) {
                wakeWordArmed = false
                executeCommand(commandPart)
            } else {
                wakeWordArmed = true
                speak("Yes")
                updateNotification("Listening for command...")
            }
            return
        }

        if (wakeWordArmed) {
            wakeWordArmed = false
            executeCommand(normalized)
        }
    }

    private fun executeCommand(text: String) {
        val service = PhoneAccessibilityService.instance
        val action = CommandParser.parse(text)

        if (confirmationManager.hasPending()) {
            when (action) {
                CommandParser.Action.Confirm -> {
                    val pending = confirmationManager.consumeConfirmed() ?: return
                    runConfirmedAction(pending, service)
                }
                CommandParser.Action.Cancel, CommandParser.Action.Stop -> {
                    confirmationManager.cancel()
                    speak("Cancelled")
                    updateNotification("Say \"Hey Phone\"... ")
                }
                else -> speak("Please say yes or no")
            }
            return
        }

        when (action) {
            CommandParser.Action.Stop -> {
                continuousLoop = false
                speak("Stopped")
                stopSelf()
            }
            CommandParser.Action.Back -> {
                service?.performBack()
                speak("Back")
            }
            CommandParser.Action.Home -> {
                service?.performHome()
                speak("Home")
            }
            CommandParser.Action.Recents -> {
                service?.performRecents()
                speak("Recent apps")
            }
            CommandParser.Action.ScrollDown -> {
                service?.scrollVertical(down = true)
                speak("Scrolling down")
            }
            CommandParser.Action.ScrollUp -> {
                service?.scrollVertical(down = false)
                speak("Scrolling up")
            }
            CommandParser.Action.ShowNumbers -> {
                val count = service?.showNumberedOverlays() ?: 0
                speak(if (count > 0) "$count items numbered" else "Nothing clickable found")
            }
            CommandParser.Action.HideNumbers -> service?.hideOverlays()
            is CommandParser.Action.TapNumber -> {
                val ok = service?.tapNumber(action.index) == true
                speak(if (ok) "Tapped ${action.index}" else "Number not found")
            }
            is CommandParser.Action.TapLabel -> {
                if (CommandParser.isHighRiskLabel(action.label)) {
                    val prompt = confirmationManager.request(
                        PendingAction.HighRiskScreenAction("tap ${action.label}", action)
                    ) { updateNotification("Say \"Hey Phone\"... ") }
                    speak(prompt)
                    return
                }
                val ok = service?.tapByName(action.label) == true
                speak(if (ok) "Tapped ${action.label}" else "Button not found")
            }
            is CommandParser.Action.OpenApp -> {
                val ok = service?.openAppByName(action.appName) == true
                speak(if (ok) "Opening ${action.appName}" else "App not found")
            }
            is CommandParser.Action.Call -> {
                val resolved = ContactResolver.resolveNumber(this, action.target)
                if (resolved == null) {
                    speak("Contact not found")
                    return
                }
                val prompt = confirmationManager.request(
                    PendingAction.PlaceCall("${action.target} ($resolved)")
                ) { updateNotification("Say \"Hey Phone\"... ") }
                speak("Confirm call to ${action.target}. Say yes or no.")
                updateNotification(prompt)
            }
            is CommandParser.Action.SendSms -> {
                val resolved = ContactResolver.resolveNumber(this, action.recipient)
                if (resolved == null) {
                    speak("Contact not found")
                    return
                }
                val prompt = confirmationManager.request(
                    PendingAction.SendSms(resolved, action.message)
                ) { updateNotification("Say \"Hey Phone\"... ") }
                speak("Confirm message to ${action.recipient}: ${action.message}. Say yes or no.")
                updateNotification(prompt)
            }
            CommandParser.Action.VolumeUp -> speak(SystemControlsHelper.adjustVolume(this, true))
            CommandParser.Action.VolumeDown -> speak(SystemControlsHelper.adjustVolume(this, false))
            is CommandParser.Action.SetBrightness -> speak(SystemControlsHelper.setBrightness(this, action.percent))
            is CommandParser.Action.Torch -> {
                val msg = action.enabled?.let { SystemControlsHelper.setTorch(this, it) }
                    ?: SystemControlsHelper.toggleTorch(this)
                speak(msg)
            }
            CommandParser.Action.OpenWifiSettings -> speak(SystemControlsHelper.openWifiSettings(this))
            else -> updateNotification("Heard: $text")
        }
    }

    private fun runConfirmedAction(pending: PendingAction, service: PhoneAccessibilityService?) {
        when (pending) {
            is PendingAction.PlaceCall -> {
                val number = pending.phoneOrName.substringAfterLast("(").removeSuffix(")")
                val ok = DeviceActionsHelper.placeCall(this, number)
                speak(if (ok) "Calling" else "Call permission missing")
            }
            is PendingAction.SendSms -> {
                val ok = DeviceActionsHelper.sendSms(this, pending.recipient, pending.message)
                speak(if (ok) "Message sent" else "SMS permission missing")
            }
            is PendingAction.HighRiskScreenAction -> {
                val tap = pending.action as? CommandParser.Action.TapLabel ?: return
                val ok = service?.tapByName(tap.label) == true
                speak(if (ok) "Confirmed and tapped ${tap.label}" else "Button not found")
            }
        }
        updateNotification("Say \"Hey Phone\"... ")
    }

    private fun requestSpeechAudioFocus(): Boolean {
        val am = getSystemService(AudioManager::class.java) ?: return false
        audioManager = am
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { }
            .build()
        audioFocusRequest = req
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun releaseSpeechAudioFocus() {
        audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun speak(message: String) {
        if (ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "vc_utt")
        }
    }

    private fun buildNotification(content: String): Notification {
        val listenPending = PendingIntent.getService(
            this, 1,
            Intent(this, VoiceForegroundService::class.java).apply { action = ACTION_LISTEN_ONCE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this, 2,
            Intent(this, VoiceForegroundService::class.java).apply { action = ACTION_STOP_SERVICE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Voice Control")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .addAction(0, "Listen Now", listenPending)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    private fun updateNotification(content: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Voice Control Service", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        continuousLoop = false
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        releaseSpeechAudioFocus()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
