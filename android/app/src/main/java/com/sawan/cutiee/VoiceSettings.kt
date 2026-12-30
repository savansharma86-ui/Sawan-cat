package com.sawan.cutiee

import android.content.Context

/**
 * Expressive Indian female Hindi voice style presets.
 * Applies calibrated pitch & speech-rate modifiers on top of the selected Android TTS voice.
 */
enum class VoiceStyle(
    val displayName: String,
    val description: String,
    val defaultPitch: Float,
    val defaultSpeed: Float,
    val sampleLineHi: String
) {
    CUTE(
        displayName = "Cute",
        description = "Playful, bright and slightly bubbly",
        defaultPitch = 1.18f,
        defaultSpeed = 1.04f,
        sampleLineHi = "Hmph! Main Cutiee hoon — bolo na, aaj kya shararat karni hai?"
    ),
    NATURAL(
        displayName = "Natural",
        description = "Balanced everyday conversational tone",
        defaultPitch = 1.02f,
        defaultSpeed = 0.98f,
        sampleLineHi = "Namaste, main Cutiee hoon. Bataiye aaj main aapki kya madad karoon?"
    ),
    SOFT(
        displayName = "Soft",
        description = "Gentle, calm and soothing delivery",
        defaultPitch = 0.98f,
        defaultSpeed = 0.90f,
        sampleLineHi = "Aaram se bolo… main yahin hoon aur dhyan se sun rahi hoon."
    ),
    SWEET(
        displayName = "Sweet",
        description = "Warm, friendly and cheerful vibe",
        defaultPitch = 1.12f,
        defaultSpeed = 0.96f,
        sampleLineHi = "Arey wah, tumse baat karke mujhe bahut achha lagta hai!"
    ),
    MATURE(
        displayName = "Mature",
        description = "Composed, confident and clear",
        defaultPitch = 0.90f,
        defaultSpeed = 0.94f,
        sampleLineHi = "Main samajh gayi. Chaliye is kaam ko sahi tareeke se poora karte hain."
    )
}

data class AvailableVoiceInfo(
    val id: String,
    val label: String,
    val localeTag: String,
    val isOffline: Boolean,
    val isLikelyFemale: Boolean,
    val isHighQuality: Boolean
)

data class VoiceProfile(
    val selectedVoiceId: String = "",
    val style: VoiceStyle = VoiceStyle.CUTE,
    val pitch: Float = VoiceStyle.CUTE.defaultPitch,
    val speechRate: Float = VoiceStyle.CUTE.defaultSpeed
)

/**
 * Permanently persists voice selection, style preset, pitch, and speed in SharedPreferences.
 */
object VoiceSettingsStore {
    private const val PREFS_NAME = "cutiee_voice_settings"
    private const val KEY_VOICE_ID = "selected_voice_id"
    private const val KEY_STYLE = "selected_style"
    private const val KEY_PITCH = "selected_pitch"
    private const val KEY_RATE = "selected_rate"

    fun load(context: Context): VoiceProfile {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val styleName = prefs.getString(KEY_STYLE, VoiceStyle.CUTE.name)
        val style = VoiceStyle.entries.firstOrNull { it.name == styleName } ?: VoiceStyle.CUTE
        val voiceId = prefs.getString(KEY_VOICE_ID, "").orEmpty()
        val pitch = prefs.getFloat(KEY_PITCH, style.defaultPitch).coerceIn(0.70f, 1.45f)
        val rate = prefs.getFloat(KEY_RATE, style.defaultSpeed).coerceIn(0.70f, 1.40f)
        return VoiceProfile(
            selectedVoiceId = voiceId,
            style = style,
            pitch = pitch,
            speechRate = rate
        )
    }

    fun save(context: Context, profile: VoiceProfile) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VOICE_ID, profile.selectedVoiceId)
            .putString(KEY_STYLE, profile.style.name)
            .putFloat(KEY_PITCH, profile.pitch.coerceIn(0.70f, 1.45f))
            .putFloat(KEY_RATE, profile.speechRate.coerceIn(0.70f, 1.40f))
            .apply()
    }

    fun reset(context: Context): VoiceProfile {
        val defaults = VoiceProfile()
        save(context, defaults)
        return defaults
    }
}
