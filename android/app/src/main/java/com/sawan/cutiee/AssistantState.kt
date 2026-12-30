package com.sawan.cutiee

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Explicit high-level conversation mode:
 * - SLEEP: Offline wake-word only mode. Ignores all speech except "Dalal".
 * - WAKE: Transient wake state triggered when "Dalal" is detected inside SLEEP mode.
 * - ACTIVE: Persistent multi-turn conversation mode. Keeps listening for normal
 *   Hindi/Hinglish commands without requiring "Dalal" again until "So jao" is spoken.
 */
enum class ConversationMode {
    SLEEP,
    WAKE,
    ACTIVE
}

enum class AssistantStatus {
    STOPPED,
    LOADING_MODEL,
    MODEL_MISSING,
    SLEEPING,
    WAKE_DETECTED,
    ACTIVE_LISTENING,
    SPEAKING,
    PAUSED_BY_USER,
    ERROR
}

enum class SensitiveActionType {
    CALL,
    SMS,
    ALARM
}

data class PendingSensitiveAction(
    val id: Long = System.currentTimeMillis(),
    val type: SensitiveActionType,
    val title: String,
    val targetLabel: String,
    val payload: String = "",
    val confirmationPromptHi: String
)

data class ChatMessage(
    val id: Long = System.nanoTime(),
    val fromUser: Boolean,
    val text: String,
    val tag: String? = null
)

data class AssistantSnapshot(
    val mode: ConversationMode = ConversationMode.SLEEP,
    val status: AssistantStatus = AssistantStatus.STOPPED,
    val statusDetail: String = "Offline engine band hai. Start button dabao.",
    val livePartialTranscript: String = "",
    val lastDetectedText: String = "",
    val selectedVoiceName: String = "Checking Hindi TTS...",
    val voiceStatusNotice: String = "Checking installed Android Hindi voices…",
    val availableVoices: List<AvailableVoiceInfo> = emptyList(),
    val voiceProfile: VoiceProfile = VoiceProfile(),
    val serviceRunning: Boolean = false,
    val micPausedByUser: Boolean = false,
    val overlayPermissionGranted: Boolean = false,
    val overlayVisible: Boolean = false,
    val speakingMouthLevel: Float = 0f,
    val lastReplyLatencyMs: Long? = null,
    val lastTtsStartMs: Long? = null,
    val pendingAction: PendingSensitiveAction? = null,
    val messages: List<ChatMessage> = listOf(
        ChatMessage(
            fromUser = false,
            text = "Hmph! Main Cutiee hoon. Offline listener start karo aur ek baar “Dalal” bolo — phir main ACTIVE mode mein lagatar sunungi jab tak “So jao” na bolo!",
            tag = "READY"
        )
    )
)

/**
 * Shared in-process state hub connecting CutieeForegroundService and MainActivity.
 */
object CutieeRuntimeState {
    private val _state = MutableStateFlow(AssistantSnapshot())
    val state: StateFlow<AssistantSnapshot> = _state.asStateFlow()

    fun update(transform: (AssistantSnapshot) -> AssistantSnapshot) {
        _state.update(transform)
    }

    fun appendMessage(fromUser: Boolean, text: String, tag: String? = null) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        _state.update { current ->
            val updated = (current.messages + ChatMessage(fromUser = fromUser, text = trimmed, tag = tag))
                .takeLast(60)
            current.copy(messages = updated)
        }
    }

    fun clearPendingAction() {
        _state.update { it.copy(pendingAction = null) }
    }
}
