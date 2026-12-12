package com.example.gatekeeper.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class GatekeeperEngineTest {

    private fun createEngine(): GatekeeperEngine {
        return GatekeeperEngine(
            lockoutManager = LockoutManager(InMemoryLockoutStorage()),
            accessTokenStore = AccessTokenStore()
        )
    }

    private fun satisfyAllConditions(engine: GatekeeperEngine, nowMs: Long, time: LocalTime) {
        // 1. Mirror password
        engine.passwordInput = engine.mirrorPasswordValidator.expectedPasswordFor(time)
        // 2. Charging
        engine.isCharging = true
        // 3. Vibrate mode
        engine.isVibrateMode = true
        // 4. Required app installed (Facebook)
        engine.requiredAppValidator.isAppInstalled = true
        // 5. Steering wheel (L -> R -> L)
        val lx = Config.STEERING_TILT_THRESHOLD_MS2 + 1f
        val rx = -lx
        engine.steeringWheelDetector.onAccelerometerX(lx, nowMs - 2_500L)
        engine.steeringWheelDetector.onAccelerometerX(lx, nowMs - 2_000L)
        engine.steeringWheelDetector.onAccelerometerX(rx, nowMs - 1_800L)
        engine.steeringWheelDetector.onAccelerometerX(rx, nowMs - 1_300L)
        engine.steeringWheelDetector.onAccelerometerX(lx, nowMs - 1_100L)
        engine.steeringWheelDetector.onAccelerometerX(lx, nowMs - 600L)
        // 6. Secret contact message ("Test" -> "papaya")
        engine.contactMessageDetector.onIncomingMessage("Test", "papaya", nowMs - 500L)
        // 7. Voice word
        engine.voiceWordValidator.onRecognitionResults(listOf("watermelon"), nowMs - 500L)
        // 8. Decibel meter (high dB held for >= 2.5s)
        val loudDb = Config.DECIBEL_THRESHOLD_DB + 8f
        engine.decibelMeterDetector.onDecibelReading(loudDb, nowMs - 3_500L)
        engine.decibelMeterDetector.onDecibelReading(loudDb, nowMs - 500L)
    }

    @Test
    fun allConditionsMet_grantsSingleUseTokenAndResetsTimedConditions() {
        val engine = createEngine()
        val nowMs = 10_000L
        val epochMs = 1_700_000_000_000L
        val time = LocalTime.of(14, 36)

        satisfyAllConditions(engine, nowMs, time)

        val result = engine.attemptLogin(nowMs, epochMs, time)
        assertTrue(result is LoginResult.Success)
        val token = (result as LoginResult.Success).accessToken

        // Token works exactly once
        assertTrue(engine.accessTokenStore.consumeToken(token, nowMs + 100L))
        assertFalse(engine.accessTokenStore.consumeToken(token, nowMs + 200L))

        // Timed conditions must be reset after successful login
        assertFalse(engine.steeringWheelDetector.isSatisfied(nowMs + 100L))
        assertFalse(engine.contactMessageDetector.isSatisfied(nowMs + 100L))
        assertFalse(engine.voiceWordValidator.isSatisfied(nowMs + 100L))
        assertFalse(engine.decibelMeterDetector.isSatisfied(nowMs + 100L))
    }

    @Test
    fun anySingleConditionFailing_returnsGenericDeniedAndLocksOn3rdAttempt() {
        val engine = createEngine()
        val nowMs = 10_000L
        val epochMs = 1_700_000_000_000L
        val time = LocalTime.of(14, 36)

        satisfyAllConditions(engine, nowMs, time)
        engine.requiredAppValidator.isAppInstalled = false // fail only condition 4

        assertTrue(engine.attemptLogin(nowMs, epochMs, time) is LoginResult.Denied)
        assertTrue(engine.attemptLogin(nowMs, epochMs + 1_000L, time) is LoginResult.Denied)
        val third = engine.attemptLogin(nowMs, epochMs + 2_000L, time)
        assertTrue(third is LoginResult.Locked)

        // Even if all conditions now pass, lockout still blocks login
        engine.requiredAppValidator.isAppInstalled = true
        val whileLocked = engine.attemptLogin(nowMs, epochMs + 5_000L, time)
        assertTrue(whileLocked is LoginResult.Locked)
    }

    @Test
    fun expiredToken_isRejected() {
        val store = AccessTokenStore()
        val token = store.issueToken(1_000L)
        assertFalse(store.consumeToken(token, 1_000L + Config.ACCESS_TOKEN_TTL_MS + 1L))
    }
}
