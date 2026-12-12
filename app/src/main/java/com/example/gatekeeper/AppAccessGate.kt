package com.example.gatekeeper

import com.example.gatekeeper.logic.AccessTokenStore

/**
 * Process-scoped holder for the single-use access token gate between MainActivity and SuccessActivity.
 */
object AppAccessGate {
    val tokenStore: AccessTokenStore = AccessTokenStore()
}
