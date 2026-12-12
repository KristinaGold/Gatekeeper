package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecibelMeterDetectorTest {

    @Test
    fun sustainedHighDecibels_validatesFor90s() {
        val detector = DecibelMeterDetector(permissionGranted = true, micAvailable = true)
        val loudDb = Config.DECIBEL_THRESHOLD_DB + 5f

        detector.onDecibelReading(loudDb, 1_000L)
        detector.onDecibelReading(loudDb, 1_000L + Config.DECIBEL_HOLD_DURATION_MS - 100L)
        assertFalse(detector.isSatisfied(1_000L + Config.DECIBEL_HOLD_DURATION_MS - 100L))

        val passTime = 1_000L + Config.DECIBEL_HOLD_DURATION_MS
        detector.onDecibelReading(loudDb, passTime)
        assertTrue(detector.isSatisfied(passTime))
        assertTrue(detector.isSatisfied(passTime + Config.TIMED_CONDITION_TTL_MS - 1L))
        assertFalse(detector.isSatisfied(passTime + Config.TIMED_CONDITION_TTL_MS))
    }

    @Test
    fun briefDipWithinGracePeriod_doesNotResetHold() {
        val detector = DecibelMeterDetector(permissionGranted = true, micAvailable = true)
        val loudDb = Config.DECIBEL_THRESHOLD_DB + 4f

        detector.onDecibelReading(loudDb, 1_000L)
        detector.onDecibelReading(loudDb, 2_000L)
        // Brief dip of 200ms (< 300ms grace)
        detector.onDecibelReading(45f, 2_100L)
        detector.onDecibelReading(loudDb, 2_250L)
        detector.onDecibelReading(loudDb, 1_000L + Config.DECIBEL_HOLD_DURATION_MS)
        assertTrue(detector.isSatisfied(1_000L + Config.DECIBEL_HOLD_DURATION_MS))
    }

    @Test
    fun prolongedDropBelowThreshold_resetsHold() {
        val detector = DecibelMeterDetector(permissionGranted = true, micAvailable = true)
        val loudDb = Config.DECIBEL_THRESHOLD_DB + 4f

        detector.onDecibelReading(loudDb, 1_000L)
        detector.onDecibelReading(40f, 1_000L + Config.DECIBEL_DROP_GRACE_MS + 100L)
        assertFalse(detector.isHoldingLoud())
        assertEquals(0L, detector.currentHoldDurationMs(2_000L))
    }

    @Test
    fun pcmToDecibels_computesExpectedRange() {
        val silence = ShortArray(256) { 0 }
        assertEquals(0f, DecibelMeterDetector.computeDecibelsFromPcm(silence, silence.size), 0.1f)

        val loud = ShortArray(256) { 10_000 }
        // 20 * log10(10000) == 80 dB
        assertEquals(80f, DecibelMeterDetector.computeDecibelsFromPcm(loud, loud.size), 0.1f)
    }

    @Test
    fun missingPermissionOrMic_alwaysFails() {
        val noPerm = DecibelMeterDetector(permissionGranted = false, micAvailable = true)
        noPerm.onDecibelReading(85f, 1_000L)
        noPerm.onDecibelReading(85f, 5_000L)
        assertFalse(noPerm.isSatisfied(5_000L))

        val noMic = DecibelMeterDetector(permissionGranted = true, micAvailable = false)
        noMic.onDecibelReading(85f, 1_000L)
        noMic.onDecibelReading(85f, 5_000L)
        assertFalse(noMic.isSatisfied(5_000L))
    }
}
