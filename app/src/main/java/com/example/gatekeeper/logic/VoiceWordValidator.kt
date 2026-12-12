package com.example.gatekeeper.logic

import java.util.Locale

/**
 * Condition 7: Voice word.
 * Validates speech recognition candidates against [Config.VOICE_TARGET_WORD] ("watermelon").
 */
class VoiceWordValidator(
    val recognizerAvailable: Boolean = true
) {
    var lastHeardWord: String? = null
        private set

    private var validUntilMs: Long = 0L

    fun normalize(text: String): String {
        val cleaned = NON_WORD_REGEX.replace(text, " ")
        return WHITESPACE_REGEX.replace(cleaned.trim(), " ").lowercase(Locale.ROOT)
    }

    fun onRecognitionResults(results: List<String>, nowMs: Long): Boolean {
        if (!recognizerAvailable) return false

        val firstNonBlank = results.firstOrNull { it.isNotBlank() }?.trim()
        if (firstNonBlank != null) {
            lastHeardWord = firstNonBlank
        }

        val target = normalize(Config.VOICE_TARGET_WORD)
        val matched = results.any { candidate ->
            val normalized = normalize(candidate)
            normalized == target || normalized.split(' ').any { it == target }
        }

        if (matched) {
            validUntilMs = nowMs + Config.TIMED_CONDITION_TTL_MS
        }
        return matched
    }

    fun isSatisfied(nowMs: Long): Boolean = recognizerAvailable && nowMs < validUntilMs

    fun remainingValidMs(nowMs: Long): Long =
        if (isSatisfied(nowMs)) (validUntilMs - nowMs).coerceAtLeast(0L) else 0L

    fun resetAll() {
        lastHeardWord = null
        validUntilMs = 0L
    }

    companion object {
        private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
