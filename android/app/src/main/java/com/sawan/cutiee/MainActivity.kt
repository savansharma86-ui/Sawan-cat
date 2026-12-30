package com.sawan.cutiee

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val Pink = Color(0xFFFF4FA3)
private val PinkSoft = Color(0xFFFF8BC2)
private val Bg = Color(0xFF09070B)
private val Panel = Color(0xFF15101B)
private val PanelElevated = Color(0xFF201928)

private enum class MainTab {
    ASSISTANT,
    VOICE
}

class MainActivity : ComponentActivity() {

    private var localPreviewVoiceEngine: HindiVoiceEngine? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true || hasMicPermission()
        if (micGranted) {
            localPreviewVoiceEngine?.stop()
            CutieeForegroundService.start(this)
        } else {
            CutieeRuntimeState.update {
                it.copy(
                    status = AssistantStatus.ERROR,
                    statusDetail = "Microphone permission ke bina offline Dalal listener nahi chal sakta."
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 15 (targetSdk 35) enforces edge-to-edge; apply proper insets below.
        enableEdgeToEdge()

        val savedProfile = VoiceSettingsStore.load(this)
        CutieeRuntimeState.update { it.copy(voiceProfile = savedProfile) }

        // Local preview TTS engine lets users browse/preview installed Android Hindi voices
        // even before starting the background microphone Foreground Service.
        localPreviewVoiceEngine = HindiVoiceEngine(
            context = this,
            onSpeechStart = {},
            onSpeechDone = {
                if (!CutieeRuntimeState.state.value.serviceRunning) {
                    CutieeRuntimeState.update { it.copy(speakingMouthLevel = 0f) }
                }
            },
            onVoiceStateUpdated = { selectedLabel, available, statusNotice ->
                if (!CutieeRuntimeState.state.value.serviceRunning) {
                    CutieeRuntimeState.update {
                        it.copy(
                            selectedVoiceName = selectedLabel,
                            availableVoices = available,
                            voiceStatusNotice = statusNotice
                        )
                    }
                }
            },
            onSpeechMouthPulse = { level ->
                if (!CutieeRuntimeState.state.value.serviceRunning) {
                    CutieeRuntimeState.update { it.copy(speakingMouthLevel = level) }
                }
            }
        )

        setContent {
            val snapshot by CutieeRuntimeState.state.collectAsStateWithLifecycle()
            var draftText by remember { mutableStateOf("") }
            var activeTab by remember { mutableStateOf(MainTab.ASSISTANT) }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Pink,
                    secondary = PinkSoft,
                    background = Bg,
                    surface = Panel,
                    onPrimary = Color.White,
                    onBackground = Color.White,
                    onSurface = Color.White
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "SAWAN – CUTIEE",
                            color = Pink,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Offline wake word: “Dalal” · Pause: “So jao”",
                            color = Color(0xFFC0B6C9),
                            fontSize = 12.sp
                        )

                        Spacer(Modifier.height(10.dp))

                        // Black & neon-pink segmented switcher: Assistant | Voice
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Panel, RoundedCornerShape(14.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                MainTab.ASSISTANT to "Assistant",
                                MainTab.VOICE to "Voice Settings"
                            ).forEach { (tab, label) ->
                                val selected = activeTab == tab
                                Button(
                                    onClick = { activeTab = tab },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selected) Pink else Color.Transparent,
                                        contentColor = if (selected) Bg else Color(0xFFC0B6C9)
                                    )
                                ) {
                                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            when (activeTab) {
                                MainTab.ASSISTANT -> CutieeScreen(
                                    state = snapshot,
                                    draftText = draftText,
                                    onDraftChange = { draftText = it },
                                    onStartService = { requestPermissionsAndStart() },
                                    onTogglePause = {
                                        if (!snapshot.serviceRunning) return@CutieeScreen
                                        val action = if (snapshot.micPausedByUser) {
                                            CutieeForegroundService.ACTION_RESUME_MIC
                                        } else {
                                            CutieeForegroundService.ACTION_PAUSE_MIC
                                        }
                                        CutieeForegroundService.sendCommand(this@MainActivity, action)
                                    },
                                    onStopService = {
                                        if (!snapshot.serviceRunning) return@CutieeScreen
                                        CutieeForegroundService.sendCommand(this@MainActivity, CutieeForegroundService.ACTION_STOP)
                                    },
                                    onSendText = {
                                        val text = draftText.trim()
                                        if (text.isNotEmpty()) {
                                            draftText = ""
                                            if (snapshot.serviceRunning) {
                                                CutieeForegroundService.sendCommand(
                                                    this@MainActivity,
                                                    CutieeForegroundService.ACTION_TEXT_COMMAND,
                                                    text
                                                )
                                            } else {
                                                handleLocalTextCommand(text)
                                            }
                                        }
                                    },
                                    onRequestBatteryExemption = { openBatteryExemptionSettings() },
                                    onRequestOverlayPermission = { openOverlayPermissionSettings() },
                                    onPreviewOverlay = {
                                        if (snapshot.serviceRunning && Settings.canDrawOverlays(this@MainActivity)) {
                                            CutieeForegroundService.sendCommand(
                                                this@MainActivity,
                                                CutieeForegroundService.ACTION_SHOW_OVERLAY_PREVIEW
                                            )
                                        } else if (!Settings.canDrawOverlays(this@MainActivity)) {
                                            openOverlayPermissionSettings()
                                        } else {
                                            CutieeRuntimeState.update {
                                                it.copy(statusDetail = "Pehle Start Listener dabao taaki background overlay service chal sake.")
                                            }
                                        }
                                    },
                                    onConfirmPending = {
                                        val pending = snapshot.pendingAction
                                        if (snapshot.serviceRunning) {
                                            CutieeForegroundService.sendCommand(
                                                this@MainActivity,
                                                CutieeForegroundService.ACTION_CONFIRM_ACTION
                                            )
                                        } else if (pending != null) {
                                            CutieeRuntimeState.clearPendingAction()
                                            val result = ActionSafetyGuard.executeConfirmedAction(this@MainActivity, pending)
                                            CutieeRuntimeState.appendMessage(fromUser = false, text = result, tag = "CONFIRMED")
                                        }
                                    },
                                    onCancelPending = {
                                        if (snapshot.serviceRunning) {
                                            CutieeForegroundService.sendCommand(
                                                this@MainActivity,
                                                CutieeForegroundService.ACTION_CANCEL_ACTION
                                            )
                                        } else {
                                            CutieeRuntimeState.clearPendingAction()
                                            CutieeRuntimeState.appendMessage(
                                                fromUser = false,
                                                text = "Theek hai, action cancel kar diya.",
                                                tag = "CANCELLED"
                                            )
                                        }
                                    }
                                )

                                MainTab.VOICE -> VoiceSettingsPanel(
                                    profile = snapshot.voiceProfile,
                                    availableVoices = snapshot.availableVoices,
                                    statusNotice = snapshot.voiceStatusNotice,
                                    onProfileChanged = { updated ->
                                        applyVoiceProfile(updated)
                                    },
                                    onPreviewProfile = { previewProfile, sampleText ->
                                        previewVoiceProfile(previewProfile, sampleText)
                                    },
                                    onResetDefaults = {
                                        val defaults = VoiceSettingsStore.reset(this@MainActivity)
                                        applyVoiceProfile(defaults)
                                    },
                                    onRefreshVoices = {
                                        if (CutieeRuntimeState.state.value.serviceRunning) {
                                            CutieeForegroundService.sendVoiceCommand(
                                                this@MainActivity,
                                                CutieeForegroundService.ACTION_REFRESH_VOICES
                                            )
                                        } else {
                                            localPreviewVoiceEngine?.refreshVoicesAndApply(CutieeRuntimeState.state.value.voiceProfile)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyVoiceProfile(profile: VoiceProfile) {
        VoiceSettingsStore.save(this, profile)
        CutieeRuntimeState.update { it.copy(voiceProfile = profile) }
        if (CutieeRuntimeState.state.value.serviceRunning) {
            CutieeForegroundService.sendVoiceCommand(
                this,
                CutieeForegroundService.ACTION_APPLY_VOICE_PROFILE,
                profile
            )
        } else {
            localPreviewVoiceEngine?.applyProfile(profile)
        }
    }

    private fun previewVoiceProfile(profile: VoiceProfile, text: String) {
        if (CutieeRuntimeState.state.value.serviceRunning) {
            CutieeForegroundService.sendVoiceCommand(
                this,
                CutieeForegroundService.ACTION_PREVIEW_VOICE,
                profile,
                text
            )
        } else {
            localPreviewVoiceEngine?.preview(text, profile)
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = Settings.canDrawOverlays(this)
        CutieeRuntimeState.update { it.copy(overlayPermissionGranted = granted) }
    }

    override fun onDestroy() {
        localPreviewVoiceEngine?.shutdown()
        localPreviewVoiceEngine = null
        super.onDestroy()
    }

    private fun openOverlayPermissionSettings() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            try {
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            }
        }
    }

    /**
     * Mirrors the exact SLEEP -> WAKE -> ACTIVE persistent conversation loop
     * for local text testing before the Foreground Service is started.
     */
    private fun handleLocalTextCommand(text: String) {
        val detection = WakeWordMatcher.inspect(text)
        val currentMode = CutieeRuntimeState.state.value.mode

        if (currentMode == ConversationMode.SLEEP) {
            if (!detection.wakeDetected) {
                CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "SLEEP")
                CutieeRuntimeState.appendMessage(
                    fromUser = false,
                    text = "Zzz… SLEEP mode mein hoon. Ek baar “Dalal” bolo, phir ACTIVE mode shuru hoga!",
                    tag = "SLEEP"
                )
                return
            }

            // Transition SLEEP -> WAKE -> ACTIVE
            CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "WAKE")
            CutieeRuntimeState.update {
                it.copy(
                    mode = ConversationMode.ACTIVE,
                    status = AssistantStatus.ACTIVE_LISTENING,
                    statusDetail = "ACTIVE mode — ab seedha bolo, “Dalal” dubara zaroori nahi! (“So jao” to sleep)"
                )
            }
            if (detection.commandAfterWake.length < 2) {
                CutieeRuntimeState.appendMessage(
                    fromUser = false,
                    text = "Haan bolo! Active mode chalu hai — ab bina “Dalal” bole baat karo!",
                    tag = "ACTIVE"
                )
                return
            }
        } else {
            if (detection.sleepDetected) {
                CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "SLEEP")
                CutieeRuntimeState.appendMessage(
                    fromUser = false,
                    text = "Theek hai, main so gayi. Dobara jagane ke liye “Dalal” bol dena!",
                    tag = "SLEEP"
                )
                CutieeRuntimeState.update {
                    it.copy(
                        mode = ConversationMode.SLEEP,
                        status = AssistantStatus.SLEEPING,
                        statusDetail = "SLEEP mode — sirf “Dalal” wake-word sun rahi hoon."
                    )
                }
                return
            }
            CutieeRuntimeState.appendMessage(fromUser = true, text = text, tag = "ACTIVE")
        }

        val effectiveCommand = if (detection.wakeDetected && detection.commandAfterWake.isNotBlank()) {
            detection.commandAfterWake
        } else {
            text
        }

        when (val decision = ActionSafetyGuard.evaluate(effectiveCommand)) {
            is SafetyDecision.BlockedFinancial -> {
                CutieeRuntimeState.appendMessage(fromUser = false, text = decision.replyHi, tag = "BLOCKED")
            }
            is SafetyDecision.RequiresConfirmation -> {
                CutieeRuntimeState.update { it.copy(pendingAction = decision.action) }
                CutieeRuntimeState.appendMessage(fromUser = false, text = decision.replyHi, tag = "CONFIRM")
            }
            is SafetyDecision.SafeConversation -> {
                val reply = CutieeBrain.respond(effectiveCommand)
                CutieeRuntimeState.appendMessage(fromUser = false, text = reply, tag = "ACTIVE")
            }
        }
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestPermissionsAndStart() {
        val required = mutableListOf<String>()
        if (!hasMicPermission()) {
            required += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                required += Manifest.permission.POST_NOTIFICATIONS
            }
        }

        if (required.isEmpty()) {
            localPreviewVoiceEngine?.stop()
            CutieeForegroundService.start(this)
        } else {
            permissionLauncher.launch(required.toTypedArray())
        }
    }

    private fun openBatteryExemptionSettings() {
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }
}

@Composable
private fun CutieeScreen(
    state: AssistantSnapshot,
    draftText: String,
    onDraftChange: (String) -> Unit,
    onStartService: () -> Unit,
    onTogglePause: () -> Unit,
    onStopService: () -> Unit,
    onSendText: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onPreviewOverlay: () -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CutieeMascot(status = state.status, modifier = Modifier.size(160.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        ConversationMode.SLEEP to "SLEEP",
                        ConversationMode.WAKE to "WAKE",
                        ConversationMode.ACTIVE to "ACTIVE"
                    ).forEach { (m, label) ->
                        val active = state.mode == m
                        Surface(
                            color = if (active) Pink.copy(alpha = 0.24f) else PanelElevated,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) PinkSoft else Color(0xFF7F738C),
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = state.statusDetail,
                    color = Color(0xFFDDD5E4),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                if (state.livePartialTranscript.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Sun rahi hoon: ${state.livePartialTranscript}",
                        color = Pink,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!state.serviceRunning) {
                        Button(
                            onClick = onStartService,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Start Listener")
                        }
                    } else {
                        Button(
                            onClick = onTogglePause,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                if (state.micPausedByUser) Icons.Filled.Mic else Icons.Filled.MicOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.micPausedByUser) "Resume" else "Pause")
                        }
                        OutlinedButton(
                            onClick = onStopService,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }
                    IconButton(onClick = onRequestBatteryExemption) {
                        Icon(
                            Icons.Filled.BatteryChargingFull,
                            contentDescription = "Allow background battery usage",
                            tint = PinkSoft
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.overlayPermissionGranted) {
                            if (state.overlayVisible) "Floating cat: Visible" else "Floating cat: Ready (wakes on “Dalal”)"
                        } else {
                            "Floating cat: Permission required"
                        },
                        color = if (state.overlayPermissionGranted) Color(0xFFB7AAC4) else Color(0xFFFFB4C4),
                        fontSize = 11.sp
                    )
                    TextButton(
                        onClick = if (state.overlayPermissionGranted) onPreviewOverlay else onRequestOverlayPermission,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (state.overlayPermissionGranted) "Test Cat" else "Allow Overlay",
                            color = PinkSoft,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Panel, RoundedCornerShape(18.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (msg.fromUser) Pink.copy(alpha = 0.22f) else PanelElevated,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = msg.text,
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draftText,
                onValueChange = onDraftChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Hindi / Hinglish message ya “Dalal...”", fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            FilledIconButton(onClick = onSendText) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }

        Spacer(Modifier.height(6.dp))
        val perfSuffix = buildString {
            state.lastReplyLatencyMs?.let { append(" · Reply: ${it}ms") }
            state.lastTtsStartMs?.let { append(" · Voice: ${it}ms") }
        }
        Text(
            text = "TTS: ${state.selectedVoiceName}$perfSuffix",
            color = Color(0xFF9C91A8),
            fontSize = 11.sp
        )
    }

    // Explicit confirmation dialog before calls, messages, or alarms
    val pending = state.pendingAction
    if (pending != null) {
        AlertDialog(
            onDismissRequest = onCancelPending,
            containerColor = PanelElevated,
            title = { Text(pending.title, color = Pink, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "${pending.confirmationPromptHi}\n\nTarget: ${pending.targetLabel}",
                    color = Color.White
                )
            },
            confirmButton = {
                Button(onClick = onConfirmPending) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = onCancelPending) { Text("Cancel", color = PinkSoft) }
            }
        )
    }
}
