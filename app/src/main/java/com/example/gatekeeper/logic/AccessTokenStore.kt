package com.example.gatekeeper.logic

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Single-use, short-lived in-memory access token gate to ensure SuccessActivity cannot be
 * opened directly without passing authentication.
 */
class AccessTokenStore(
    private val secureRandom: SecureRandom = SecureRandom()
) {
    private var pendingTokenBytes: ByteArray? = null
    private var expiresAtMs: Long = 0L

    @Synchronized
    fun issueToken(nowMs: Long): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString(separator = "") { "%02x".format(it) }
        pendingTokenBytes = hex.toByteArray(Charsets.UTF_8)
        expiresAtMs = nowMs + Config.ACCESS_TOKEN_TTL_MS
        return hex
    }

    @Synchronized
    fun consumeToken(token: String?, nowMs: Long): Boolean {
        val expected = pendingTokenBytes ?: return false
        val expired = nowMs > expiresAtMs
        // Always invalidate on first attempt (single-use)
        pendingTokenBytes = null
        expiresAtMs = 0L

        if (expired || token.isNullOrEmpty()) {
            return false
        }
        val provided = token.toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(expected, provided)
    }

    @Synchronized
    fun clear() {
        pendingTokenBytes = null
        expiresAtMs = 0L
    }
}
