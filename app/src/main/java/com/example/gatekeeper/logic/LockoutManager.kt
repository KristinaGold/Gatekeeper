package com.example.gatekeeper.logic

interface LockoutStorage {
    var consecutiveFailures: Int
    var lockoutUntilEpochMs: Long
}

class InMemoryLockoutStorage(
    override var consecutiveFailures: Int = 0,
    override var lockoutUntilEpochMs: Long = 0L
) : LockoutStorage

/**
 * Exponential lockout manager:
 * Locks for [Config.LOCKOUT_BASE_DURATION_MS] (30s) starting at failure #3,
 * doubling on each subsequent failure (60s, 120s, ...) until a successful login resets it.
 */
class LockoutManager(
    private val storage: LockoutStorage
) {
    val consecutiveFailures: Int
        get() = storage.consecutiveFailures

    fun isLocked(nowEpochMs: Long): Boolean = nowEpochMs < storage.lockoutUntilEpochMs

    fun remainingLockoutMs(nowEpochMs: Long): Long =
        (storage.lockoutUntilEpochMs - nowEpochMs).coerceAtLeast(0L)

    fun remainingLockoutSeconds(nowEpochMs: Long): Long {
        val remainingMs = remainingLockoutMs(nowEpochMs)
        if (remainingMs <= 0L) return 0L
        return (remainingMs + 999L) / 1000L
    }

    /**
     * Records a failed login attempt and returns the applied lockout duration in ms (0 if not locked).
     */
    fun recordFailure(nowEpochMs: Long): Long {
        val failures = storage.consecutiveFailures + 1
        storage.consecutiveFailures = failures
        if (failures >= Config.LOCKOUT_FAILURE_THRESHOLD) {
            val exponent = (failures - Config.LOCKOUT_FAILURE_THRESHOLD)
                .coerceAtMost(Config.LOCKOUT_MAX_EXPONENT)
            val durationMs = Config.LOCKOUT_BASE_DURATION_MS shl exponent
            storage.lockoutUntilEpochMs = nowEpochMs + durationMs
            return durationMs
        }
        return 0L
    }

    fun recordSuccess() {
        storage.consecutiveFailures = 0
        storage.lockoutUntilEpochMs = 0L
    }
}
