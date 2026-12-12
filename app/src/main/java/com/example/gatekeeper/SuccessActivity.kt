package com.example.gatekeeper

import android.os.Bundle
import android.os.SystemClock
import android.widget.Button
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class SuccessActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)

        // Defense in depth: verify and consume single-use token even though exported="false".
        val token = intent.getStringExtra(EXTRA_ACCESS_TOKEN)
        val authorized = AppAccessGate.tokenStore.consumeToken(
            token = token,
            nowMs = SystemClock.elapsedRealtime()
        )
        if (!authorized) {
            finish()
            return
        }

        enableEdgeToEdge()
        setContentView(R.layout.activity_success)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<android.view.View>(R.id.successRoot)
        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                initialLeft + bars.left,
                initialTop + bars.top,
                initialRight + bars.right,
                initialBottom + bars.bottom
            )
            insets
        }

        val formattedTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US))
        findViewById<TextView>(R.id.tvSuccessTime).text =
            getString(R.string.success_time_format, formattedTime)

        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            finish()
        }
    }

    companion object {
        const val EXTRA_ACCESS_TOKEN = "com.example.gatekeeper.EXTRA_ACCESS_TOKEN"
    }
}
