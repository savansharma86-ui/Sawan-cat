package com.sawan.cutiee

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android Foreground Service (type="microphone") coordinating:
 *   1. Offline Vosk wake-word detection for "Dalal"
 *   2. Persistent 3-state conversation loop (SLEEP -> WAKE -> ACTIVE -> SLEEP on "So jao")
 *   3. System-wide animated FloatingCatOverlayManager (SYSTEM_ALERT_WINDOW)
 *   4. Indian female Hindi TTS with word-boundary lip-sync & mic echo suppression
 */
class CutieeForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var wakeEngine: VoskWakeWordEngine? = null
    private var voiceEngine: HindiVoiceEngine? = null
    private var overlayManager: FloatingCatOverlayManager? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var mode: ConversationMode = ConversationMode.SLEEP
    private var isPausedByUser = false
    private var isSpeaking = false
    private var isPreviewingVoice = false
    private var lastWakeTriggerAtMs = 0L
    private var lastSleepTriggerAtMs = 0L
    private var lastFinalUtterance = ""
    private var lastFinalAtMs = 0L
    private var currentTurnStartedAtMs = 0L

    companion object {
        private const val TAG = "CutieeService"
        private const val CHANNEL_ID = "cutiee_listening_channel"
        private const val NOTIFICATION_ID = 2002
        private const val WAKE_DEBOUNCE_MS = 2200L
        private const val DUPLICATE_FINAL_MS = 1800L

        const val ACTION_START = "com.sawan.cutiee.action.START"
        const val ACTION_STOP = "com.sawan.cutiee.action.STOP"
        const val ACTION_PAUSE_MIC = "com.sawan.cutiee.action.PAUSE_MIC"
        const val ACTION_RESUME_MIC = "com.sawan.cutiee.action.RESUME_MIC"
        const val ACTION_TEXT_COMMAND = "com.sawan.cutiee.action.TEXT_COMMAND"
        const val ACTION_CONFIRM_ACTION = "com.sawan.cutiee.action.CONFIRM_ACTION"
        const val ACTION_CANCEL_ACTION = "com.sawan.cutiee.action.CANCEL_ACTION"
        const val ACTION_SHOW_OVERLAY_PREVIEW = "com.sawan.cutiee.action.SHOW_OVERLAY_PREVIEW"
        const val ACTION_APPLY_VOICE_PROFILE = "com.sawan.cutiee.action.APPLY_VOICE_PROFILE"
        const val ACTION_PREVIEW_VOICE = "com.sawan.cutiee.action.PREVIEW_VOICE"
        const val ACTION_REFRESH_VOICES = "com.sawan.cutiee.action.REFRESH_VOICES"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_VOICE_ID = "extra_voice_id"
        const val EXTRA_STYLE = "extra_style"
        const val EXTRA_PITCH = "extra_pitch"
        const val EXTRA_RATE = "extra_rate"
        const val EXTRA_PREVIEW_TEXT = "extra_preview_text"

        fun start(context: Context) {
            val intent = Intent(context, CutieeForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun sendCommand(context: Context, action: String, text: String? = null) {
            val intent = Intent(context, CutieeForegroundService::class.java).apply {
                this.action = action
                if (text != null) putExtra(EXTRA_TEXT, text)
            }
            context.startService(intent)
        }

        fun sendVoiceCommand(
            context: Context,
            action: String,
            profile: VoiceProfile? = null,
            previewText: String? = null
        ) {
            val intent = Intent(context, CutieeForegroundService::class.java).apply {
                this.action = action
                if (profile != null) {
                    putExtra(EXTRA_VOICE_ID, profile.selectedVoiceId)
                    putExtra(EXTRA_STYLE, profile.style.name)
                    putExtra(EXTRA_PITCH, profile.pitch)
                    putExtra(EXTRA_RATE, profile.speechRate)
                }
                if (previewText != null) putExtra(EXTRA_PREVIEW_TEXT, previewText)
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        overlayManager = FloatingCatOverlayManager(
            context = this,
            onLongPressSleep = { enterSleepMode("Long-press sleep") }
        )
        val savedProfile = VoiceSettingsStore.load(this)
        CutieeRuntimeState.update {
            it.copy(
                overlayPermissionGranted = overlayManager?.canDrawOverlays() == true,
                voiceProfile = savedProfile
            )
        }

        voiceEngine = HindiVoiceEngine(
            context = this,
            onSpeechStart = {
                isSpeaking = true
                // Temporarily pause Vosk mic during TTS playback solely to avoid self-echo.
                wakeEngine?.setPaused(true)
                if (!isPreviewingVoice) {
                    val ttsStartMs = if (currentTurnStartedAtMs > 0L) {
                        (SystemClock.elapsedRealtime() - currentTurnStartedAtMs).coerceAtLeast(0L)
                    } else null
                    overlayManager?.updateMood(FloatingCatView.CatMood.SPEAKING)
                    CutieeRuntimeState.update {
                        it.copy(
                            status = AssistantStatus.SPEAKING,
                            mode = mode,
                            lastTtsStartMs = ttsStartMs ?: it.lastTtsStartMs
                        )
                    }
                }
            },
            onSpeechDone = {
                val wasPreview = isPreviewingVoice
                isPreviewingVoice = false
                isSpeaking = false
                overlayManager?.pulseMouth(0f)
                if (!wasPreview) {
                    if (mode == ConversationMode.SLEEP) {
                        // Goodbye utterance after "So jao" finished — animate sleep & dismiss overlay
                        overlayManager?.sleepAndDismiss()
                    } else {
                        overlayManager?.updateMood(FloatingCatView.CatMood.LISTENING)
                    }
                }
                if (!isPausedByUser) {
                    wakeEngine?.setPaused(false)
                }
                syncStatusState()
            },
            onVoiceStateUpdated = { selectedLabel, available, statusNotice ->
                CutieeRuntimeState.update {
                    it.copy(
                        selectedVoiceName = selectedLabel,
                        availableVoices = available,
                        voiceStatusNotice = statusNotice
                    )
                }
            },
            onSpeechMouthPulse = { intensity ->
                if (!isPreviewingVoice) {
                    overlayManager?.pulseMouth(intensity)
                }
                CutieeRuntimeState.update { it.copy(speakingMouthLevel = intensity) }
            }
        )

        wakeEngine = VoskWakeWordEngine(
            context = this,
            onPartialText = { partial -> handlePartialTranscript(partial) },
            onFinalText = { finalText -> handleFinalTranscript(finalText) },
            onReady = {
                if (!isPausedByUser && hasMicPermission()) {
                    mode = ConversationMode.SLEEP
                    wakeEngine?.startListening()
                    syncStatusState()
                    updateNotification("SLEEP · Listening offline for “Dalal”")
                }
            },
            onModelMissing = { message ->
                CutieeRuntimeState.update {
                    it.copy(
                        mode = ConversationMode.SLEEP,
                        status = AssistantStatus.MODEL_MISSING,
                        statusDetail = message,
                        serviceRunning = true
                    )
                }
                updateNotification("Offline model missing — add vosk-model-small-hi-0.22")
            },
            onError = { err ->
                CutieeRuntimeState.update {
                    it.copy(status = AssistantStatus.ERROR, statusDetail = err)
                }
                updateNotification("Listener error — open app for details")
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAndShutdown()
                return START_NOT_STICKY
            }

            ACTION_PAUSE_MIC -> {
                isPausedByUser = true
                wakeEngine?.setPaused(true)
                overlayManager?.sleepAndDismiss()
                CutieeRuntimeState.update {
                    it.copy(
                        mode = mode,
                        micPausedByUser = true,
                        status = AssistantStatus.PAUSED_BY_USER,
                        statusDetail = "Microphone paused hai. Resume dabao."
                    )
                }
                updateNotification("Paused — tap Resume to listen")
                return START_STICKY
            }

            ACTION_RESUME_MIC -> {
                isPausedByUser = false
                if (hasMicPermission()) {
                    wakeEngine?.startListening()
                    wakeEngine?.setPaused(false)
                }
                CutieeRuntimeState.update { it.copy(micPausedByUser = false) }
                if (mode == ConversationMode.ACTIVE) {
                    overlayManager?.show(FloatingCatView.CatMood.LISTENING)
                }
                syncStatusState()
                updateNotification(notificationTextForCurrentMode())
                return START_STICKY
            }

            ACTION_SHOW_OVERLAY_PREVIEW -> {
                val shown = overlayManager?.show(FloatingCatView.CatMood.WAKE) == true
                if (!shown) {
                    CutieeRuntimeState.update {
                        it.copy(statusDetail = "Overlay permission missing — Settings mein ‘Display over other apps’ allow karo.")
                    }
                }
                return START_STICKY
            }

            ACTION_TEXT_COMMAND -> {
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                if (text.isNotBlank()) handleTextCommand(text)
                return START_STICKY
            }

            ACTION_CONFIRM_ACTION -> {
                val pending = CutieeRuntimeState.state.value.pendingAction
                CutieeRuntimeState.clearPendingAction()
                if (pending != null) {
                    val result = ActionSafetyGuard.executeConfirmedAction(this, pending)
                    CutieeRuntimeState.appendMessage(fromUser = false, text = result, tag = "CONFIRMED")
                    speakReply(result)
                }
                return START_STICKY
            }

            ACTION_CANCEL_ACTION -> {
                CutieeRuntimeState.clearPendingAction()
                val msg = "Theek hai, action cancel kar diya. Kuch aur bolo?"
                CutieeRuntimeState.appendMessage(fromUser = false, text = msg, tag = "CANCELLED")
                speakReply(msg)
                return START_STICKY
            }

            ACTION_APPLY_VOICE_PROFILE -> {
                val profile = readVoiceProfileFromIntent(intent)
                CutieeRuntimeState.update { it.copy(voiceProfile = profile) }
                voiceEngine?.applyProfile(profile)
                return START_STICKY
            }

            ACTION_PREVIEW_VOICE -> {
                val profile = readVoiceProfileFromIntent(intent)
                val previewText = intent.getStringExtra(EXTRA_PREVIEW_TEXT)
                    ?.takeIf { it.isNotBlank() }
                    ?: profile.style.sampleLineHi
                isPreviewingVoice = true
                voiceEngine?.preview(previewText, profile)
                return START_STICKY
            }

            ACTION_REFRESH_VOICES -> {
                voiceEngine?.refreshVoicesAndApply(CutieeRuntimeState.state.value.voiceProfile)
                return START_STICKY
            }

            else -> {
                if (!promoteToForegroundSafely()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                acquireCpuWakeLock()
                mode = ConversationMode.SLEEP
                CutieeRuntimeState.update {
                    it.copy(
                        mode = ConversationMode.SLEEP,
                        status = AssistantStatus.LOADING_MODEL,
                        statusDetail = "Offline Vosk Hindi model load ho raha hai...",
                        serviceRunning = true,
                        micPausedByUser = false,
                        overlayPermissionGranted = overlayManager?.canDrawOverlays() == true
                    )
                }
                serviceScope.launch {
                    wakeEngine?.initializeModel()
                }
            }
        }
        return START_STICKY
    }

    private fun promoteToForegroundSafely(): Boolean {
        if (!hasMicPermission()) {
            CutieeRuntimeState.update {
                it.copy(
                    status = AssistantStatus.ERROR,
                    statusDetail = "RECORD_AUDIO permission ke bina background listener start nahi ho sakta.",
                    serviceRunning = false
                )
            }
            return false
        }

        val notification = buildNotification("Starting offline wake-word listener…")
        return try {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            true
        } catch (se: SecurityException) {
            Log.e(TAG, "Foreground service start denied by Android OS", se)
            CutieeRuntimeState.update {
                it.copy(
                    status = AssistantStatus.ERROR,
                    statusDetail = "Android ne microphone foreground service block ki. Permission check karo.",
                    serviceRunning = false
                )
            }
            false
        }
    }

    private fun handlePartialTranscript(partial: String) {
        if (isPausedByUser || isSpeaking) return
        CutieeRuntimeState.update { it.copy(livePartialTranscript = partial) }

        val detection = WakeWordMatcher.inspect(partial)
        val now = System.currentTimeMillis()

        when (mode) {
            ConversationMode.SLEEP -> {
                if (detection.wakeDetected && now - lastWakeTriggerAtMs > WAKE_DEBOUNCE_MS) {
                    lastWakeTriggerAtMs = now
                    mode = ConversationMode.WAKE
                    // Immediately pop floating animated cat overlay on wake word (if permission granted)
                    overlayManager?.show(FloatingCatView.CatMood.WAKE)
                    CutieeRuntimeState.update {
                        it.copy(
                            mode = ConversationMode.WAKE,
                            status = AssistantStatus.WAKE_DETECTED,
                            statusDetail = "Wake word “Dalal” detected — entering ACTIVE mode!",
                            lastDetectedText = partial
                        )
                    }
                    updateNotification("WAKE · Entering ACTIVE conversation mode")
                }
            }

            ConversationMode.ACTIVE -> {
                if (detection.sleepDetected && now - lastSleepTriggerAtMs > WAKE_DEBOUNCE_MS) {
                    lastSleepTriggerAtMs = now
                    enterSleepMode(partial)
                }
            }

            ConversationMode.WAKE -> Unit
        }
    }

    private fun handleFinalTranscript(finalText: String) {
        if (isPausedByUser || isSpeaking) return
        val now = System.currentTimeMillis()
        if (finalText.equals(lastFinalUtterance, ignoreCase = true) && now - lastFinalAtMs < DUPLICATE_FINAL_MS) {
            return
        }
        lastFinalUtterance = finalText
        lastFinalAtMs = now

        CutieeRuntimeState.update {
            it.copy(livePartialTranscript = "", lastDetectedText = finalText)
        }

        val detection = WakeWordMatcher.inspect(finalText)

        when (mode) {
            ConversationMode.SLEEP -> {
                if (detection.wakeDetected) {
                    enterWakeThenActive(
                        sourceText = finalText,
                        trailingCommand = detection.commandAfterWake,
                        speakWakeGreeting = detection.commandAfterWake.length < 2
                    )
                }
            }

            ConversationMode.WAKE -> {
                mode = ConversationMode.ACTIVE
                overlayManager?.show(FloatingCatView.CatMood.LISTENING)
                updateNotification(notificationTextForCurrentMode())
                if (detection.sleepDetected) {
                    enterSleepMode(finalText)
                } else if (detection.wakeDetected && detection.commandAfterWake.length >= 2) {
                    CutieeRuntimeState.appendMessage(fromUser = true, text = finalText, tag = "WAKE")
                    syncStatusState()
                    processUserUtterance(detection.commandAfterWake)
                } else if (detection.wakeDetected) {
                    CutieeRuntimeState.appendMessage(fromUser = true, text = finalText, tag = "WAKE")
                    val reply = "Haan bolo! Active mode chalu hai — ab bina “Dalal” bole baat karo, jab sulaana ho toh “So jao” bol dena!"
                    CutieeRuntimeState.appendMessage(fromUser = false, text = reply, tag = "ACTIVE")
                    syncStatusState()
                    speakReply(reply)
                } else {
                    CutieeRuntimeState.appendMessage(fromUser = true, text = finalText, tag = "ACTIVE")
                    syncStatusState()
                    processUserUtterance(finalText)
                }
            }

            ConversationMode.ACTIVE -> {
                if (detection.sleepDetected) {
                    enterSleepMode(finalText)
                    return
                }
                overlayManager?.show(FloatingCatView.CatMood.LISTENING)
                val effectiveCommand = if (detection.wakeDetected && detection.commandAfterWake.isNotBlank()) {
                    detection.commandAfterWake
                } else {
                    finalText
                }
                CutieeRuntimeState.appendMessage(fromUser = true, text = finalText, tag = "ACTIVE")
                processUserUtterance(effectiveCommand)
            }
        }
    }

    private fun handleTextCommand(text: String) {
        val detection = WakeWordMatcher.inspect(text)
        when (mode) {
            ConversationMode.SLEEP -> {
                if (detection.wakeDetected) {
                    enterWakeThenActive(
                        sourceText = text,
                        trailingCommand = detection.commandAfterWake,
                        speakWakeGreeting = detection.commandAfterWake.length < 2
                    )
                } else {
                    CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "SLEEP")
                    CutieeRuntimeState.appendMessage(
                        fromUser = false,
                        text = "Zzz… SLEEP mode mein hoon. Ek baar “Dalal” bolo, phir ACTIVE mode shuru hoga!",
                        tag = "SLEEP"
                    )
                }
            }

            ConversationMode.WAKE, ConversationMode.ACTIVE -> {
                if (detection.sleepDetected) {
                    enterSleepMode(text)
                    return
                }
                mode = ConversationMode.ACTIVE
                overlayManager?.show(FloatingCatView.CatMood.LISTENING)
                syncStatusState()
                updateNotification(notificationTextForCurrentMode())
                val cmd = if (detection.wakeDetected && detection.commandAfterWake.isNotBlank()) {
                    detection.commandAfterWake
                } else {
                    text
                }
                CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "ACTIVE")
                processUserUtterance(cmd)
            }
        }
    }

    private fun enterWakeThenActive(
        sourceText: String,
        trailingCommand: String,
        speakWakeGreeting: Boolean
    ) {
        mode = ConversationMode.WAKE
        overlayManager?.show(FloatingCatView.CatMood.WAKE)
        CutieeRuntimeState.update {
            it.copy(
                mode = ConversationMode.WAKE,
                status = AssistantStatus.WAKE_DETECTED,
                statusDetail = "Wake word “Dalal” detected — switching to ACTIVE listening!",
                lastDetectedText = sourceText
            )
        }
        updateNotification("WAKE · Entering ACTIVE conversation mode")
        CutieeRuntimeState.appendMessage(fromUser = true, text = sourceText, tag = "WAKE")

        serviceScope.launch {
            delay(140)
            if (isPausedByUser) return@launch
            mode = ConversationMode.ACTIVE
            overlayManager?.updateMood(FloatingCatView.CatMood.LISTENING)
            updateNotification(notificationTextForCurrentMode())

            if (trailingCommand.length >= 2) {
                processUserUtterance(trailingCommand)
            } else if (speakWakeGreeting) {
                val reply = "Haan bolo! Active hoon — seedha baat karo."
                CutieeRuntimeState.appendMessage(fromUser = false, text = reply, tag = "ACTIVE")
                speakReply(reply)
            } else {
                syncStatusState()
            }
        }
    }

    private fun enterSleepMode(sourceText: String) {
        mode = ConversationMode.SLEEP
        CutieeRuntimeState.appendMessage(fromUser = true, text = sourceText, tag = "SLEEP")
        val reply = "Theek hai, so gayi. Jagane ke liye “Dalal” bolo!"
        CutieeRuntimeState.appendMessage(fromUser = false, text = reply, tag = "SLEEP")
        CutieeRuntimeState.update {
            it.copy(
                mode = ConversationMode.SLEEP,
                status = AssistantStatus.SLEEPING,
                statusDetail = "SLEEP mode — offline sirf “Dalal” wake-word sun rahi hoon."
            )
        }
        updateNotification(notificationTextForCurrentMode())
        // Play sleep animation immediately; if TTS isn't active, dismiss after animation completes
        if (!isSpeaking) {
            overlayManager?.sleepAndDismiss()
        }
        speakReply(reply)
    }

    private fun processUserUtterance(command: String) {
        val turnStart = SystemClock.elapsedRealtime()
        currentTurnStartedAtMs = turnStart

        when (val decision = ActionSafetyGuard.evaluate(command)) {
            is SafetyDecision.BlockedFinancial -> {
                val replyMs = (SystemClock.elapsedRealtime() - turnStart).coerceAtLeast(0L)
                overlayManager?.updateMood(FloatingCatView.CatMood.GRUMPY_ALERT)
                CutieeRuntimeState.update { it.copy(lastReplyLatencyMs = replyMs) }
                CutieeRuntimeState.appendMessage(fromUser = false, text = decision.replyHi, tag = "BLOCKED")
                speakReply(decision.replyHi)
            }

            is SafetyDecision.RequiresConfirmation -> {
                val replyMs = (SystemClock.elapsedRealtime() - turnStart).coerceAtLeast(0L)
                overlayManager?.updateMood(FloatingCatView.CatMood.LISTENING)
                CutieeRuntimeState.update { it.copy(pendingAction = decision.action, lastReplyLatencyMs = replyMs) }
                CutieeRuntimeState.appendMessage(fromUser = false, text = decision.replyHi, tag = "CONFIRM")
                speakReply(decision.replyHi)
            }

            is SafetyDecision.SafeConversation -> {
                val reply = CutieeBrain.respond(command)
                val replyMs = (SystemClock.elapsedRealtime() - turnStart).coerceAtLeast(0L)
                CutieeRuntimeState.update { it.copy(lastReplyLatencyMs = replyMs) }
                CutieeRuntimeState.appendMessage(fromUser = false, text = reply, tag = "ACTIVE")
                speakReply(reply)
            }
        }
    }

    private fun speakReply(text: String) {
        isPreviewingVoice = false
        voiceEngine?.speak(text)
    }

    private fun readVoiceProfileFromIntent(intent: Intent): VoiceProfile {
        val current = VoiceSettingsStore.load(this)
        val voiceId = intent.getStringExtra(EXTRA_VOICE_ID) ?: current.selectedVoiceId
        val styleName = intent.getStringExtra(EXTRA_STYLE)
        val style = VoiceStyle.entries.firstOrNull { it.name == styleName } ?: current.style
        val pitch = intent.getFloatExtra(EXTRA_PITCH, current.pitch).coerceIn(0.70f, 1.45f)
        val rate = intent.getFloatExtra(EXTRA_RATE, current.speechRate).coerceIn(0.70f, 1.40f)
        return VoiceProfile(
            selectedVoiceId = voiceId,
            style = style,
            pitch = pitch,
            speechRate = rate
        )
    }

    private fun notificationTextForCurrentMode(): String {
        return when {
            isPausedByUser -> "Paused — tap Resume to listen"
            mode == ConversationMode.SLEEP -> "SLEEP · Listening offline for “Dalal”"
            mode == ConversationMode.WAKE -> "WAKE · Entering ACTIVE conversation mode"
            else -> "ACTIVE · Listening continuously (say “So jao” to pause)"
        }
    }

    private fun syncStatusState() {
        CutieeRuntimeState.update { current ->
            when {
                isPausedByUser -> current.copy(
                    mode = mode,
                    status = AssistantStatus.PAUSED_BY_USER,
                    statusDetail = "Mic paused hai. Notification ya button se Resume karo."
                )
                current.status == AssistantStatus.MODEL_MISSING -> current
                mode == ConversationMode.SLEEP -> current.copy(
                    mode = ConversationMode.SLEEP,
                    status = AssistantStatus.SLEEPING,
                    statusDetail = "SLEEP mode — sirf “Dalal” wake-word sun rahi hoon."
                )
                mode == ConversationMode.WAKE -> current.copy(
                    mode = ConversationMode.WAKE,
                    status = AssistantStatus.WAKE_DETECTED,
                    statusDetail = "WAKE detected — ACTIVE mode chalu ho raha hai!"
                )
                current.serviceRunning -> current.copy(
                    mode = ConversationMode.ACTIVE,
                    status = AssistantStatus.ACTIVE_LISTENING,
                    statusDetail = "ACTIVE mode — seedha bolo, “Dalal” dubara zaroori nahi! (“So jao” to sleep)"
                )
                else -> current.copy(
                    mode = ConversationMode.SLEEP,
                    status = AssistantStatus.STOPPED,
                    statusDetail = "Service band hai."
                )
            }
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun acquireCpuWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (wakeLock?.isHeld != true) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SAWAN-CUTIEE::WakeWordLock").apply {
                    setReferenceCounted(false)
                    acquire(60 * 60 * 1000L) // Safety cap: 1h auto-release
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(subtitle: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isPausedByUser) {
            val resumeIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, CutieeForegroundService::class.java).apply { action = ACTION_RESUME_MIC },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(0, "Resume", resumeIntent).build()
        } else {
            val pauseIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, CutieeForegroundService::class.java).apply { action = ACTION_PAUSE_MIC },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(0, "Pause", pauseIntent).build()
        }

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, CutieeForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_cutiee)
            .setContentTitle("SAWAN – CUTIEE")
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(toggleAction)
            .addAction(NotificationCompat.Action.Builder(0, "Stop", stopIntent).build())
            .build()
    }

    private fun updateNotification(subtitle: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification(subtitle))
        } catch (se: SecurityException) {
            Log.w(TAG, "Notification update skipped (POST_NOTIFICATIONS denied): ${se.message}")
        }
    }

    private fun stopAndShutdown() {
        wakeEngine?.stopListening()
        voiceEngine?.stop()
        overlayManager?.removeImmediately()
        mode = ConversationMode.SLEEP
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        CutieeRuntimeState.update {
            it.copy(
                mode = ConversationMode.SLEEP,
                status = AssistantStatus.STOPPED,
                statusDetail = "Background listening band kar di gayi.",
                serviceRunning = false,
                micPausedByUser = false,
                overlayVisible = false,
                livePartialTranscript = ""
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        overlayManager?.removeImmediately()
        wakeEngine?.release()
        voiceEngine?.shutdown()
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
