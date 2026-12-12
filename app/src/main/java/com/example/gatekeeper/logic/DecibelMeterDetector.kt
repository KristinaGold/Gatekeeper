package com.example.gatekeeper.logic

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Condition 8: Decibel meter.
 * Requires sustained loud sound (>= [Config.DECIBEL_THRESHOLD_DB]) for at least
 * [Config.DECIBEL_HOLD_DURATION_MS], allowing brief natural dips up to [Config.DECIBEL_DROP_GRACE_MS].
 * Fails closed when microphone permission is denied or audio recording is unavailable.
 */
class DecibelMeterDetector(
    var permissionGranted: Boolean = true,
    var micAvailable: Boolean = true
) {
    var currentDb: Float? = null
        private set

    private var loudStartMs: Long? = null
    private var lastAboveThresholdMs: Long? = null
    private var validUntilMs: Long = 0L

    fun onDecibelReading(db: Float, nowMs: Long) {
        if (!permissionGranted || !micAvailable) return

        val clampedDb = db.coerceIn(0f, 100f)
        currentDb = clampedDb

        if (clampedDb >= Config.DECIBEL_THRESHOLD_DB) {
            if (loudStartMs == null) {
                loudStartMs = nowMs
            }
            lastAboveThresholdMs = nowMs
            if (nowMs - loudStartMs!! >= Config.DECIBEL_HOLD_DURATION_MS) {
                validUntilMs = nowMs + Config.TIMED_CONDITION_TTL_MS
            }
        } else {
            val lastLoud = lastAboveThresholdMs
            if (lastLoud == null || nowMs - lastLoud > Config.DECIBEL_DROP_GRACE_MS) {
                loudStartMs = null
                lastAboveThresholdMs = null
            }
        }
    }

    fun onTick(nowMs: Long) {
        if (!permissionGranted || !micAvailable) return
        val lastLoud = lastAboveThresholdMs ?: return
        if (nowMs - lastLoud > Config.DECIBEL_DROP_GRACE_MS) {
            loudStartMs = null
            lastAboveThresholdMs = null
        }
    }

    fun currentHoldDurationMs(nowMs: Long): Long {
        val start = loudStartMs ?: return 0L
        return (nowMs - start).coerceAtLeast(0L)
    }

    fun isHoldingLoud(): Boolean = permissionGranted && micAvailable && loudStartMs != null

    fun isSatisfied(nowMs: Long): Boolean =
        permissionGranted && micAvailable && nowMs < validUntilMs

    fun remainingValidMs(nowMs: Long): Long =
        if (isSatisfied(nowMs)) (validUntilMs - nowMs).coerceAtLeast(0L) else 0L

    fun resetInProgress() {
        loudStartMs = null
        lastAboveThresholdMs = null
        currentDb = null
    }

    fun resetAll() {
        resetInProgress()
        validUntilMs = 0L
    }

    companion object {
        /**
         * Converts 16-bit signed PCM audio samples into a 0..90.3 dB scale (20 * log10(RMS)).
         */
        fun computeDecibelsFromPcm(samples: ShortArray, sampleCount: Int): Float {
            if (sampleCount <= 0) return 0f
            val limit = sampleCount.coerceAtMost(samples.size)
            var sumSquares = 0.0
            for (i in 0 until limit) {
                val v = samples[i].toDouble()
                sumSquares += v * v
            }
            val rms = sqrt(sumSquares / limit)
            if (rms < 1.0) return 0f
            return (20.0 * log10(rms)).toFloat().coerceIn(0f, 100f)
        }
    }
}
