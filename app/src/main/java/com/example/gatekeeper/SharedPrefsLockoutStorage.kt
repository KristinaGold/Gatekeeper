package com.example.gatekeeper

import android.content.Context
import com.example.gatekeeper.logic.LockoutStorage

class SharedPrefsLockoutStorage(context: Context) : LockoutStorage {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override var consecutiveFailures: Int
        get() = prefs.getInt(KEY_FAILURES, 0)
        set(value) {
            prefs.edit().putInt(KEY_FAILURES, value).commit()
        }

    override var lockoutUntilEpochMs: Long
        get() = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LOCKOUT_UNTIL, value).commit()
        }

    companion object {
        private const val PREFS_NAME = "gatekeeper_security_prefs"
        private const val KEY_FAILURES = "consecutive_failures"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until_epoch_ms"
    }
}
