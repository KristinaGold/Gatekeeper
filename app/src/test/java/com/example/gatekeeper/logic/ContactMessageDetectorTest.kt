package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMessageDetectorTest {

    @Test
    fun exactContactAndKeyword_validatesFor90s() {
        val detector = ContactMessageDetector(permissionGranted = true)

        assertTrue(detector.onIncomingMessage("Test", "papaya", 1_000L))
        assertEquals("Test", detector.lastSender)
        assertEquals("papaya", detector.lastMessagePreview)
        assertTrue(detector.isSatisfied(1_000L))
        assertTrue(detector.isSatisfied(1_000L + Config.TIMED_CONDITION_TTL_MS - 1L))
        assertFalse(detector.isSatisfied(1_000L + Config.TIMED_CONDITION_TTL_MS))
    }

    @Test
    fun caseInsensitiveBidiAndUnreadCountSuffix_areAccepted() {
        val detector = ContactMessageDetector(permissionGranted = true)

        // BiDi markers + WhatsApp unread count suffix + punctuation in message
        assertTrue(
            detector.onIncomingMessage(
                sender = "\u200ETest (2 messages)\u200F",
                body = "Hey, PAPAYA!",
                nowMs = 2_000L
            )
        )
        assertTrue(detector.isSatisfied(2_000L))
    }

    @Test
    fun wrongContactOrWrongKeyword_fails() {
        val detector = ContactMessageDetector(permissionGranted = true)

        assertFalse(detector.onIncomingMessage("Alice", "papaya", 1_000L))
        assertFalse(detector.isSatisfied(1_000L))

        assertFalse(detector.onIncomingMessage("Test", "banana", 2_000L))
        assertFalse(detector.isSatisfied(2_000L))

        // Partial word should not match
        assertFalse(detector.onIncomingMessage("Test", "papayajuice", 3_000L))
        assertFalse(detector.isSatisfied(3_000L))
    }

    @Test
    fun missingPermission_alwaysFails() {
        val detector = ContactMessageDetector(permissionGranted = false)
        assertFalse(detector.onIncomingMessage("Test", "papaya", 1_000L))
        assertFalse(detector.isSatisfied(1_000L))
    }
}
