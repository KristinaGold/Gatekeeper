package com.example.gatekeeper.logic

/**
 * Condition 5: Steering wheel.
 * Tilt left -> right -> left like a steering wheel, holding each side for at least
 * [Config.STEERING_HOLD_DURATION_MS] using accelerometer X-axis readings.
 */
class SteeringWheelDetector(
    val sensorAvailable: Boolean = true
) {
    enum class TiltSide {
        LEFT,
        CENTER,
        RIGHT
    }

    var lastTiltX: Float = 0f
        private set

    var currentSide: TiltSide = TiltSide.CENTER
        private set

    var completedSteps: Int = 0
        private set

    private var holdStartMs: Long? = null
    private var lastStepCompletedMs: Long? = null
    private var validUntilMs: Long = 0L

    fun classifyTilt(ax: Float): TiltSide {
        return when {
            ax >= Config.STEERING_TILT_THRESHOLD_MS2 -> TiltSide.LEFT
            ax <= -Config.STEERING_TILT_THRESHOLD_MS2 -> TiltSide.RIGHT
            else -> TiltSide.CENTER
        }
    }

    fun onAccelerometerX(ax: Float, nowMs: Long) {
        if (!sensorAvailable) return
        lastTiltX = ax
        currentSide = classifyTilt(ax)
        evaluateState(nowMs)
    }

    fun onTick(nowMs: Long) {
        if (!sensorAvailable) return
        evaluateState(nowMs)
    }

    private fun evaluateState(nowMs: Long) {
        // Expire partial sequence if the user paused too long between steps.
        val lastStep = lastStepCompletedMs
        if (completedSteps > 0 && holdStartMs == null && lastStep != null &&
            nowMs - lastStep > Config.STEERING_STEP_TIMEOUT_MS
        ) {
            completedSteps = 0
            lastStepCompletedMs = null
        }

        val requiredSide = when (completedSteps) {
            0 -> TiltSide.LEFT
            1 -> TiltSide.RIGHT
            else -> TiltSide.LEFT
        }

        if (currentSide == requiredSide) {
            val start = holdStartMs
            if (start == null) {
                holdStartMs = nowMs
            } else if (nowMs - start >= Config.STEERING_HOLD_DURATION_MS) {
                completedSteps++
                holdStartMs = null
                lastStepCompletedMs = nowMs
                if (completedSteps >= 3) {
                    validUntilMs = nowMs + Config.TIMED_CONDITION_TTL_MS
                    completedSteps = 0
                    lastStepCompletedMs = null
                }
            }
        } else {
            holdStartMs = null
        }
    }

    fun isSatisfied(nowMs: Long): Boolean = sensorAvailable && nowMs < validUntilMs

    fun remainingValidMs(nowMs: Long): Long =
        if (isSatisfied(nowMs)) (validUntilMs - nowMs).coerceAtLeast(0L) else 0L

    fun resetInProgress() {
        completedSteps = 0
        holdStartMs = null
        lastStepCompletedMs = null
        currentSide = TiltSide.CENTER
    }

    fun resetAll() {
        resetInProgress()
        validUntilMs = 0L
    }
}
