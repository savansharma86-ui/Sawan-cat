package com.sawan.cutiee

import java.util.Locale

data class WakeDetectionResult(
    val wakeDetected: Boolean,
    val sleepDetected: Boolean,
    val matchedToken: String? = null,
    val commandAfterWake: String = ""
)

/**
 * High-speed offline keyword matcher for Vosk Hindi (Devanagari) and Latin/Hinglish transcripts.
 * All Regex patterns are pre-compiled ONCE at startup to eliminate per-partial allocation & GC overhead.
 */
object WakeWordMatcher {

    // Devanagari & Hinglish phonetic variants produced by vosk-model-small-hi-0.22
    private val wakeTokens = listOf(
        "दलाल",
        "दलल",
        "डलाल",
        "द लाला",
        "द लाल",
        "dalal",
        "dalaal",
        "dallaal",
        "delal"
    )

    private val sleepPhrases = listOf(
        "सो जाओ",
        "सो जा",
        "सो जाइए",
        "सोजाओ",
        "सोजा",
        "चुप हो जाओ",
        "so jao",
        "so jaa",
        "so ja",
        "sojao",
        "so jaiye",
        "chup ho jao",
        "sleep mode"
    )

    private val punctuationRegex = Regex("""[^\p{L}\p{M}\p{N}\s]+""")
    private val multiSpaceRegex = Regex("""\s+""")

    // Pre-compiled boundary patterns — zero Regex allocation inside hot audio callback path
    private val compiledWakeMatchers: List<Pair<String, Regex>> = wakeTokens.map { token ->
        token to Regex("(^|\\s)${Regex.escape(token)}(\\s|$)")
    }

    private val compiledSleepMatchers: List<Pair<String, Regex>> = sleepPhrases.map { phrase ->
        phrase to Regex("(^|\\s)${Regex.escape(phrase)}(\\s|$)")
    }

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        return raw
            .lowercase(Locale.ROOT)
            .replace(punctuationRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    /**
     * Checks a partial or final utterance for wake/sleep keywords anywhere in the sentence.
     * Example: "arey yaar suno dalal mummy ko call karo" -> wakeDetected=true, commandAfterWake="mummy ko call karo"
     */
    fun inspect(rawTranscript: String): WakeDetectionResult {
        val normalized = normalize(rawTranscript)
        if (normalized.isEmpty()) {
            return WakeDetectionResult(wakeDetected = false, sleepDetected = false)
        }

        // Check wake word first so "so jao ... dalal" can wake back up cleanly.
        for ((token, regex) in compiledWakeMatchers) {
            val match = regex.find(normalized)
            if (match != null) {
                val after = normalized.substring(match.range.last + 1).trim()
                return WakeDetectionResult(
                    wakeDetected = true,
                    sleepDetected = false,
                    matchedToken = token,
                    commandAfterWake = after
                )
            }
        }

        for ((phrase, regex) in compiledSleepMatchers) {
            if (regex.containsMatchIn(normalized)) {
                return WakeDetectionResult(
                    wakeDetected = false,
                    sleepDetected = true,
                    matchedToken = phrase
                )
            }
        }

        return WakeDetectionResult(wakeDetected = false, sleepDetected = false)
    }
}
