package com.sawan.cutiee

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

/**
 * Manages installed Android Hindi female TTS voices, persistent VoiceProfile application,
 * live voice previews, and real onRangeStart word-boundary lip-sync callbacks.
 */
class HindiVoiceEngine(
    context: Context,
    private val onSpeechStart: () -> Unit,
    private val onSpeechDone: () -> Unit,
    private val onVoiceStateUpdated: (selectedLabel: String, available: List<AvailableVoiceInfo>, statusNotice: String) -> Unit,
    private val onSpeechMouthPulse: (Float) -> Unit = {}
) : TextToSpeech.OnInitListener {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = TextToSpeech(appContext, this)
    private var ready = false
    private var currentProfile: VoiceProfile = VoiceSettingsStore.load(appContext)
    private var installedVoiceMap: Map<String, Voice> = emptyMap()

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            ready = false
            mainHandler.post {
                onVoiceStateUpdated(
                    "Hindi TTS unavailable",
                    emptyList(),
                    "Android TTS engine initialize nahi ho paaya. Device TTS settings check karo."
                )
            }
            return
        }

        val engine = tts ?: return
        val hiIndia = Locale.forLanguageTag("hi-IN")
        val langResult = engine.setLanguage(hiIndia)

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post {
                    onSpeechMouthPulse(0.65f)
                    onSpeechStart()
                }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val span = (end - start).coerceIn(1, 10)
                val intensity = (0.38f + (span / 10f) * 0.58f).coerceIn(0.35f, 1.0f)
                mainHandler.post { onSpeechMouthPulse(intensity) }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    onSpeechMouthPulse(0f)
                    onSpeechDone()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    onSpeechMouthPulse(0f)
                    onSpeechDone()
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    onSpeechMouthPulse(0f)
                    onSpeechDone()
                }
            }
        })

        ready = true
        refreshVoicesAndApply(currentProfile, langMissing = langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED)
    }

    fun applyProfile(profile: VoiceProfile) {
        currentProfile = profile
        VoiceSettingsStore.save(appContext, profile)
        if (ready) {
            refreshVoicesAndApply(profile, langMissing = false)
        }
    }

    fun refreshVoicesAndApply(profile: VoiceProfile = currentProfile, langMissing: Boolean = false) {
        val engine = tts ?: return
        val allVoices = try {
            engine.voices ?: emptySet()
        } catch (_: Exception) {
            emptySet()
        }

        // Collect all Hindi voices (preferring hi-IN, offline, high-quality, female heuristics)
        val hindiVoices = allVoices
            .filter { it.locale.language.equals("hi", ignoreCase = true) }
            .sortedByDescending { scoreVoice(it) }

        installedVoiceMap = hindiVoices.associateBy { it.name }

        val infoList = hindiVoices.map { voice ->
            val female = isLikelyFemale(voice.name)
            val modeLabel = if (voice.isNetworkConnectionRequired) "Online" else "Offline"
            val tag = if (female) "Female · $modeLabel" else modeLabel
            AvailableVoiceInfo(
                id = voice.name,
                label = "${friendlyVoiceName(voice)} ($tag)",
                localeTag = voice.locale.toLanguageTag(),
                isOffline = !voice.isNetworkConnectionRequired,
                isLikelyFemale = female,
                isHighQuality = voice.quality >= Voice.QUALITY_HIGH
            )
        }

        if (langMissing || hindiVoices.isEmpty()) {
            Log.w("HindiVoiceEngine", "No installed Hindi voices found on device TTS engine")
            engine.setPitch(profile.pitch.coerceIn(0.70f, 1.45f))
            engine.setSpeechRate(profile.speechRate.coerceIn(0.70f, 1.40f))
            mainHandler.post {
                onVoiceStateUpdated(
                    "No hi-IN voice installed",
                    emptyList(),
                    "Is phone ke TTS engine mein Hindi (hi-IN) voice pack installed nahi hai. Settings > Speech Services by Google > Hindi install karo."
                )
            }
            return
        }

        // Resolve requested voice honestly; report unavailable if missing instead of faking it
        val requested = if (profile.selectedVoiceId.isNotBlank()) installedVoiceMap[profile.selectedVoiceId] else null
        val chosen: Voice
        val notice: String

        when {
            requested != null -> {
                chosen = requested
                notice = "Active: ${friendlyVoiceName(chosen)} · ${profile.style.displayName} style"
            }
            profile.selectedVoiceId.isNotBlank() -> {
                chosen = hindiVoices.first()
                notice = "Saved voice unavailable on this device. Using fallback: ${friendlyVoiceName(chosen)}."
            }
            else -> {
                chosen = hindiVoices.first()
                notice = "Auto-selected: ${friendlyVoiceName(chosen)} · ${profile.style.displayName} style"
            }
        }

        try {
            engine.voice = chosen
        } catch (e: Exception) {
            Log.w("HindiVoiceEngine", "Unable to assign voice ${chosen.name}: ${e.message}")
        }

        engine.setPitch(profile.pitch.coerceIn(0.70f, 1.45f))
        engine.setSpeechRate(profile.speechRate.coerceIn(0.70f, 1.40f))

        val selectedLabel = "${friendlyVoiceName(chosen)} (${if (chosen.isNetworkConnectionRequired) "Online" else "Offline"})"
        mainHandler.post {
            onVoiceStateUpdated(selectedLabel, infoList, notice)
        }
    }

    fun preview(text: String, profile: VoiceProfile) {
        val engine = tts
        if (!ready || engine == null) {
            mainHandler.post {
                onVoiceStateUpdated(
                    "Hindi TTS unavailable",
                    emptyList(),
                    "TTS ready nahi hai. Device TTS settings check karo."
                )
            }
            return
        }
        val targetVoice = if (profile.selectedVoiceId.isNotBlank()) installedVoiceMap[profile.selectedVoiceId] else null
        if (profile.selectedVoiceId.isNotBlank() && targetVoice == null) {
            mainHandler.post {
                onVoiceStateUpdated(
                    "Voice unavailable",
                    installedVoiceMap.values.map {
                        AvailableVoiceInfo(
                            id = it.name,
                            label = "${friendlyVoiceName(it)} (${if (it.isNetworkConnectionRequired) "Online" else "Offline"})",
                            localeTag = it.locale.toLanguageTag(),
                            isOffline = !it.isNetworkConnectionRequired,
                            isLikelyFemale = isLikelyFemale(it.name),
                            isHighQuality = it.quality >= Voice.QUALITY_HIGH
                        )
                    },
                    "Selected voice unavailable on this device. Koi aur Hindi voice choose karo."
                )
            }
            return
        }

        try {
            if (targetVoice != null) engine.voice = targetVoice
            engine.setPitch(profile.pitch.coerceIn(0.70f, 1.45f))
            engine.setSpeechRate(profile.speechRate.coerceIn(0.70f, 1.40f))
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cutiee_preview_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.e("HindiVoiceEngine", "Preview playback failed", e)
        }
    }

    private fun isLikelyFemale(rawName: String): Boolean {
        val n = rawName.lowercase(Locale.ROOT)
        return n.contains("female") || n.contains("hia") || n.contains("hie") || n.contains("hic") || n.contains("lekha")
    }

    private fun scoreVoice(voice: Voice): Int {
        var score = 0
        if (voice.locale.country.equals("IN", ignoreCase = true)) score += 30
        if (!voice.isNetworkConnectionRequired) score += 25
        if (voice.quality >= Voice.QUALITY_HIGH) score += 20
        if (isLikelyFemale(voice.name)) score += 35
        val lower = voice.name.lowercase(Locale.ROOT)
        if (lower.contains("male") || lower.contains("hid") || lower.contains("hif")) score -= 12
        return score
    }

    private fun friendlyVoiceName(voice: Voice): String {
        val raw = voice.name.lowercase(Locale.ROOT)
        return when {
            raw.contains("hia") -> "Hindi Voice A (hi-IN)"
            raw.contains("hie") -> "Hindi Voice E (hi-IN)"
            raw.contains("hic") -> "Hindi Voice C (hi-IN)"
            raw.contains("hid") -> "Hindi Voice D (hi-IN)"
            raw.contains("hif") -> "Hindi Voice F (hi-IN)"
            else -> voice.name.take(28)
        }
    }

    fun speak(text: String) {
        val engine = tts
        if (!ready || engine == null || text.isBlank()) {
            onSpeechDone()
            return
        }
        // Always ensure current saved pitch & speed are applied before every utterance
        engine.setPitch(currentProfile.pitch.coerceIn(0.70f, 1.45f))
        engine.setSpeechRate(currentProfile.speechRate.coerceIn(0.70f, 1.40f))
        val utteranceId = "cutiee_${System.currentTimeMillis()}"
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        ready = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
