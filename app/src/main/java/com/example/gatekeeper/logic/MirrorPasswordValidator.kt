package com.example.gatekeeper.logic

import java.time.LocalTime
import java.util.Locale

/**
 * Condition 1: Mirror password.
 * Accepts the current 24h time formatted as HHmm reversed (e.g. 14:36 -> "6341"),
 * or the previous minute (handling midnight rollover 00:00 -> 23:59 -> "9532").
 */
class MirrorPasswordValidator {

    fun expectedPasswordFor(time: LocalTime): String {
        val hhmm = String.format(Locale.US, "%02d%02d", time.hour, time.minute)
        return hhmm.reversed()
    }

    fun isValid(input: String, now: LocalTime): Boolean {
        val trimmed = input.trim()
        if (trimmed.length != 4 || !trimmed.all { it.isDigit() }) {
            return false
        }
        for (minutesBack in 0..Config.MIRROR_ACCEPTED_PREVIOUS_MINUTES) {
            val candidateTime = now.minusMinutes(minutesBack.toLong())
            if (trimmed == expectedPasswordFor(candidateTime)) {
                return true
            }
        }
        return false
    }
}
