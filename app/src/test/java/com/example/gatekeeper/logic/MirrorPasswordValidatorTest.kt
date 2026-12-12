package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class MirrorPasswordValidatorTest {

    private val validator = MirrorPasswordValidator()

    @Test
    fun expectedPassword_reversesHHmm() {
        assertEquals("6341", validator.expectedPasswordFor(LocalTime.of(14, 36)))
        assertEquals("5070", validator.expectedPasswordFor(LocalTime.of(7, 5)))
        assertEquals("0000", validator.expectedPasswordFor(LocalTime.of(0, 0)))
    }

    @Test
    fun currentMinute_isAccepted() {
        assertTrue(validator.isValid("6341", LocalTime.of(14, 36)))
        assertTrue(validator.isValid(" 6341 ", LocalTime.of(14, 36)))
    }

    @Test
    fun previousMinute_isAccepted() {
        assertTrue(validator.isValid("5341", LocalTime.of(14, 36)))
    }

    @Test
    fun midnightRollover_accepts2359() {
        assertTrue(validator.isValid("9532", LocalTime.of(0, 0)))
        assertTrue(validator.isValid("0000", LocalTime.of(0, 0)))
    }

    @Test
    fun twoMinutesAgoOrWrongInput_isRejected() {
        assertFalse(validator.isValid("4341", LocalTime.of(14, 36)))
        assertFalse(validator.isValid("1436", LocalTime.of(14, 36)))
        assertFalse(validator.isValid("", LocalTime.of(14, 36)))
        assertFalse(validator.isValid("634", LocalTime.of(14, 36)))
        assertFalse(validator.isValid("634a", LocalTime.of(14, 36)))
    }
}
