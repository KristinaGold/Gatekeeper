package com.example.gatekeeper.logic

import java.util.Locale

/**
 * Condition 6: Secret message from a specific contact.
 * Validates incoming notification messages (SMS, WhatsApp, RCS, Telegram, etc.) while in the
 * foreground, checking that the sender matches [Config.MESSAGE_REQUIRED_CONTACT] ("Test")
 * and the message body contains [Config.MESSAGE_REQUIRED_KEYWORD] ("papaya").
 */
class ContactMessageDetector(
    var permissionGranted: Boolean = true
) {
    var lastSender: String? = null
        private set

    var lastMessagePreview: String? = null
        private set

    private var validUntilMs: Long = 0L

    fun normalizeContactName(raw: String): String {
        val withoutFormat = FORMAT_CHARS_REGEX.replace(raw, "")
        // Strip trailing unread-count suffix like "Test (2 messages)"
        val withoutCount = TRAILING_PARENS_REGEX.replace(withoutFormat.trim(), "")
        return WHITESPACE_REGEX.replace(withoutCount.trim(), " ").lowercase(Locale.ROOT)
    }

    fun normalizeMessageBody(raw: String): String {
        val withoutFormat = FORMAT_CHARS_REGEX.replace(raw, "")
        val cleaned = NON_WORD_REGEX.replace(withoutFormat, " ")
        return WHITESPACE_REGEX.replace(cleaned.trim(), " ").lowercase(Locale.ROOT)
    }

    fun onIncomingMessage(sender: String, body: String, nowMs: Long): Boolean {
        if (!permissionGranted) return false
        val cleanSender = FORMAT_CHARS_REGEX.replace(sender, "").trim()
        val cleanBody = FORMAT_CHARS_REGEX.replace(body, "").trim()
        if (cleanSender.isEmpty() || cleanBody.isEmpty()) return false

        lastSender = cleanSender
        lastMessagePreview = if (cleanBody.length > 18) cleanBody.take(18) + "…" else cleanBody

        val requiredContact = normalizeContactName(Config.MESSAGE_REQUIRED_CONTACT)
        val requiredKeyword = normalizeMessageBody(Config.MESSAGE_REQUIRED_KEYWORD)

        val normalizedSender = normalizeContactName(cleanSender)
        // Accept exact match or group-style "Group: Test" suffix match
        val senderMatches = normalizedSender == requiredContact ||
            normalizedSender.endsWith(": $requiredContact") ||
            normalizedSender.startsWith("$requiredContact:")

        val normalizedBody = normalizeMessageBody(cleanBody)
        val keywordMatches = normalizedBody == requiredKeyword ||
            normalizedBody.split(' ').any { it == requiredKeyword }

        if (senderMatches && keywordMatches) {
            validUntilMs = nowMs + Config.TIMED_CONDITION_TTL_MS
            return true
        }
        return false
    }

    fun isSatisfied(nowMs: Long): Boolean = permissionGranted && nowMs < validUntilMs

    fun remainingValidMs(nowMs: Long): Long =
        if (isSatisfied(nowMs)) (validUntilMs - nowMs).coerceAtLeast(0L) else 0L

    fun resetAll() {
        lastSender = null
        lastMessagePreview = null
        validUntilMs = 0L
    }

    companion object {
        private val FORMAT_CHARS_REGEX = Regex("\\p{Cf}")
        private val TRAILING_PARENS_REGEX = Regex("\\s*\\(\\d+[^)]*\\)$")
        private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
