package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceWordValidatorTest {

    @Test
    fun exactEnglishWord_validatesFor90s() {
        val validator = VoiceWordValidator()
        val matched = validator.onRecognitionResults(listOf("watermelon"), 1_000L)
        assertTrue(matched)
        assertEquals("watermelon", validator.lastHeardWord)
        assertTrue(validator.isSatisfied(1_000L))
        assertTrue(validator.isSatisfied(1_000L + Config.TIMED_CONDITION_TTL_MS - 1L))
        assertFalse(validator.isSatisfied(1_000L + Config.TIMED_CONDITION_TTL_MS))
    }

    @Test
    fun mixedCasePunctuationAndSecondaryCandidate_areAccepted() {
        val validator = VoiceWordValidator()
        assertTrue(validator.onRecognitionResults(listOf("Watermelon!"), 1_000L))

        val validator2 = VoiceWordValidator()
        assertTrue(validator2.onRecognitionResults(listOf("watermelons", "WATERMELON"), 2_000L))
        assertEquals("watermelons", validator2.lastHeardWord)
    }

    @Test
    fun wrongWord_failsAndStoresLastHeard() {
        val validator = VoiceWordValidator()
        val matched = validator.onRecognitionResults(listOf("melon"), 1_000L)
        assertFalse(matched)
        assertEquals("melon", validator.lastHeardWord)
        assertFalse(validator.isSatisfied(1_000L))
    }

    @Test
    fun missingRecognizer_alwaysFails() {
        val validator = VoiceWordValidator(recognizerAvailable = false)
        assertFalse(validator.onRecognitionResults(listOf("watermelon"), 1_000L))
        assertFalse(validator.isSatisfied(1_000L))
    }
}
