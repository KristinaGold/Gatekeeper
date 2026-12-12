package com.example.gatekeeper

import android.os.Handler
import android.os.Looper

/**
 * In-memory bridge that delivers incoming notification messages ONLY while MainActivity is in the
 * foreground. Messages arriving while the app is paused/backgrounded are discarded.
 */
object ForegroundMessageBus {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var foregroundListener: ((sender: String, body: String) -> Unit)? = null

    fun setForegroundListener(listener: ((sender: String, body: String) -> Unit)?) {
        foregroundListener = listener
    }

    fun dispatchIfForeground(sender: String, body: String) {
        val listener = foregroundListener ?: return
        mainHandler.post {
            // Re-check on main thread so paused activity never receives late dispatches
            foregroundListener?.invoke(sender, body)
        }
    }
}
