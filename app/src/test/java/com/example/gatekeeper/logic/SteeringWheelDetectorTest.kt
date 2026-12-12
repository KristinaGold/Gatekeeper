package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteeringWheelDetectorTest {

    @Test
    fun leftRightLeftWith04sHolds_validatesFor90s() {
        val detector = SteeringWheelDetector()
        val leftX = Config.STEERING_TILT_THRESHOLD_MS2 + 1.0f
        val rightX = -(Config.STEERING_TILT_THRESHOLD_MS2 + 1.0f)

        // Hold LEFT for 400ms
        detector.onAccelerometerX(leftX, 1_000L)
        detector.onAccelerometerX(leftX, 1_399L)
        assertEquals(0, detector.completedSteps)
        detector.onAccelerometerX(leftX, 1_400L)
        assertEquals(1, detector.completedSteps)

        // Hold RIGHT for 400ms
        detector.onAccelerometerX(rightX, 1_600L)
        detector.onAccelerometerX(rightX, 2_000L)
        assertEquals(2, detector.completedSteps)

        // Hold LEFT again for 400ms
        detector.onAccelerometerX(leftX, 2_200L)
        detector.onAccelerometerX(leftX, 2_600L)
        assertTrue(detector.isSatisfied(2_600L))
        assertTrue(detector.isSatisfied(2_600L + Config.TIMED_CONDITION_TTL_MS - 1L))
        assertFalse(detector.isSatisfied(2_600L + Config.TIMED_CONDITION_TTL_MS))
    }

    @Test
    fun holdTooShort_doesNotAdvanceStep() {
        val detector = SteeringWheelDetector()
        val leftX = Config.STEERING_TILT_THRESHOLD_MS2 + 1.0f

        detector.onAccelerometerX(leftX, 1_000L)
        detector.onAccelerometerX(leftX, 1_300L) // only 300ms
        detector.onAccelerometerX(0f, 1_350L)
        assertEquals(0, detector.completedSteps)
    }

    @Test
    fun stepTimeout_resetsPartialSequence() {
        val detector = SteeringWheelDetector()
        val leftX = Config.STEERING_TILT_THRESHOLD_MS2 + 1.0f

        detector.onAccelerometerX(leftX, 1_000L)
        detector.onAccelerometerX(leftX, 1_400L)
        assertEquals(1, detector.completedSteps)

        detector.onAccelerometerX(0f, 1_500L)
        detector.onTick(1_400L + Config.STEERING_STEP_TIMEOUT_MS + 1L)
        assertEquals(0, detector.completedSteps)
    }

    @Test
    fun missingSensor_alwaysFails() {
        val detector = SteeringWheelDetector(sensorAvailable = false)
        val leftX = Config.STEERING_TILT_THRESHOLD_MS2 + 2.0f
        val rightX = -leftX

        detector.onAccelerometerX(leftX, 1_000L)
        detector.onAccelerometerX(leftX, 1_500L)
        detector.onAccelerometerX(rightX, 1_600L)
        detector.onAccelerometerX(rightX, 2_100L)
        detector.onAccelerometerX(leftX, 2_200L)
        detector.onAccelerometerX(leftX, 2_700L)
        assertFalse(detector.isSatisfied(2_700L))
    }
}
