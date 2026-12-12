package com.example.gatekeeper.logic

/**
 * Centralized configuration for all detection thresholds, timers, and security parameters.
 */
object Config {
    // Timed validity window for action-based conditions (conditions 5-8: 90 seconds)
    const val TIMED_CONDITION_TTL_MS = 90_000L

    // Condition 1: Mirror password (current minute and previous minute accepted)
    const val MIRROR_ACCEPTED_PREVIOUS_MINUTES = 1

    // Condition 4: Required installed app
    const val REQUIRED_APP_PACKAGE = "com.facebook.katana"
    const val REQUIRED_APP_DISPLAY_NAME = "Facebook"

    // Condition 5: Steering wheel (accelerometer X-axis in portrait mode)
    // Tilting top-left produces +X; tilting top-right produces -X.
    const val STEERING_TILT_THRESHOLD_MS2 = 4.2f
    const val STEERING_HOLD_DURATION_MS = 400L
    const val STEERING_STEP_TIMEOUT_MS = 4_000L

    // Condition 6: Secret message from a specific contact (NotificationListenerService)
    const val MESSAGE_REQUIRED_CONTACT = "Test"
    const val MESSAGE_REQUIRED_KEYWORD = "papaya"

    // Condition 7: Voice word
    const val VOICE_LOCALE = "en-US"
    const val VOICE_TARGET_WORD = "watermelon"

    // Condition 8: Decibel meter (high sound level sustained for a few seconds)
    const val DECIBEL_THRESHOLD_DB = 70.0f
    const val DECIBEL_HOLD_DURATION_MS = 2_500L
    const val DECIBEL_DROP_GRACE_MS = 300L
    const val DECIBEL_SAMPLE_RATE_HZ = 16_000

    // Security: exponential lockout after consecutive failures
    const val LOCKOUT_FAILURE_THRESHOLD = 3
    const val LOCKOUT_BASE_DURATION_MS = 30_000L
    const val LOCKOUT_MAX_EXPONENT = 10

    // Security: one-time access token TTL for opening SuccessActivity
    const val ACCESS_TOKEN_TTL_MS = 10_000L

    // Foreground ticker interval for timers and countdowns
    const val FOREGROUND_TICK_INTERVAL_MS = 100L
}
