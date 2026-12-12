package com.example.gatekeeper.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockoutManagerTest {

    @Test
    fun locksAfter3FailuresFor30sAndDoublesEachTime() {
        val storage = InMemoryLockoutStorage()
        val manager = LockoutManager(storage)
        var t = 10_000L

        // Failures 1 & 2: no lockout
        assertEquals(0L, manager.recordFailure(t))
        assertFalse(manager.isLocked(t))
        assertEquals(0L, manager.recordFailure(t + 1_000L))
        assertFalse(manager.isLocked(t + 1_000L))

        // Failure 3: 30s lockout
        t = 20_000L
        assertEquals(30_000L, manager.recordFailure(t))
        assertTrue(manager.isLocked(t))
        assertEquals(30L, manager.remainingLockoutSeconds(t))
        assertFalse(manager.isLocked(t + 30_000L))

        // Failure 4 after unlock: 60s lockout
        t = 55_000L
        assertEquals(60_000L, manager.recordFailure(t))
        assertTrue(manager.isLocked(t))
        assertEquals(60L, manager.remainingLockoutSeconds(t))

        // Failure 5 after unlock: 120s lockout
        t = 120_000L
        assertEquals(120_000L, manager.recordFailure(t))
        assertEquals(120L, manager.remainingLockoutSeconds(t))
    }

    @Test
    fun persistsAcrossAppRestartsAndResetsOnSuccess() {
        val sharedStorage = InMemoryLockoutStorage()
        val beforeRestart = LockoutManager(sharedStorage)

        beforeRestart.recordFailure(1_000L)
        beforeRestart.recordFailure(2_000L)
        beforeRestart.recordFailure(3_000L)

        // Simulate app restart with a new LockoutManager backed by the same persisted storage
        val afterRestart = LockoutManager(sharedStorage)
        assertTrue(afterRestart.isLocked(10_000L))
        assertEquals(23L, afterRestart.remainingLockoutSeconds(10_000L))

        afterRestart.recordSuccess()
        assertFalse(afterRestart.isLocked(10_000L))
        assertEquals(0, afterRestart.consecutiveFailures)
    }
}
