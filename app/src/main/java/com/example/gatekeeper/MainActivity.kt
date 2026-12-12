package com.example.gatekeeper

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.example.gatekeeper.logic.ConditionId
import com.example.gatekeeper.logic.Config
import com.example.gatekeeper.logic.ContactMessageDetector
import com.example.gatekeeper.logic.DecibelMeterDetector
import com.example.gatekeeper.logic.GatekeeperEngine
import com.example.gatekeeper.logic.LockoutManager
import com.example.gatekeeper.logic.LoginResult
import com.example.gatekeeper.logic.RequiredAppValidator
import com.example.gatekeeper.logic.SteeringWheelDetector
import com.example.gatekeeper.logic.VoiceWordValidator
import java.time.LocalTime

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private var audioManager: AudioManager? = null
    private var speechRecognizerAvailable: Boolean = false

    private lateinit var engine: GatekeeperEngine
    private lateinit var decibelMonitor: ForegroundAudioDecibelMonitor

    private lateinit var switchDemoMode: SwitchCompat
    private lateinit var etPassword: EditText
    private lateinit var btnVoice: ImageButton
    private lateinit var tvErrorBanner: TextView
    private lateinit var btnLogin: Button
    private lateinit var sealsContainer: LinearLayout

    private lateinit var sealViews: Map<ConditionId, SealViewHolder>

    private var receiversRegistered = false
    private var showGenericDeniedMessage = false

    private val handler = Handler(Looper.getMainLooper())
    private val foregroundTicker = object : Runnable {
        override fun run() {
            val nowMs = SystemClock.elapsedRealtime()
            engine.steeringWheelDetector.onTick(nowMs)
            engine.decibelMeterDetector.onTick(nowMs)

            refreshDeviceStates()
            updateUi()
            handler.postDelayed(this, Config.FOREGROUND_TICK_INTERVAL_MS)
        }
    }

    private val deviceStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshDeviceStates(
                batteryIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) intent else null
            )
            updateUi()
        }
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        engine.decibelMeterDetector.permissionGranted = granted
        if (granted) {
            engine.decibelMeterDetector.micAvailable = true
            decibelMonitor.start()
        } else {
            decibelMonitor.stop()
        }
        updateUi()
    }

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!matches.isNullOrEmpty()) {
                engine.voiceWordValidator.onRecognitionResults(
                    results = matches,
                    nowMs = SystemClock.elapsedRealtime()
                )
            }
        }
        updateUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        val root = findViewById<View>(R.id.main)
        val initialLeft = root.paddingLeft
        val initialTop = root.paddingTop
        val initialRight = root.paddingRight
        val initialBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(
                initialLeft + systemBars.left,
                initialTop + systemBars.top,
                initialRight + systemBars.right,
                initialBottom + systemBars.bottom
            )
            insets
        }

        initHardwareAndEngine()
        bindViews()
        setupInteractions()
        refreshDeviceStates()
        updateUi()

        if (!hasAudioPermission()) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun initHardwareAndEngine() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        val speechIntent = buildSpeechIntent()
        speechRecognizerAvailable = speechIntent.resolveActivity(packageManager) != null

        val hasMicHardware = packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val lockoutStorage = SharedPrefsLockoutStorage(this)
        engine = GatekeeperEngine(
            lockoutManager = LockoutManager(lockoutStorage),
            accessTokenStore = AppAccessGate.tokenStore,
            requiredAppValidator = RequiredAppValidator(),
            steeringWheelDetector = SteeringWheelDetector(sensorAvailable = accelerometer != null),
            contactMessageDetector = ContactMessageDetector(
                permissionGranted = hasNotificationAccess()
            ),
            voiceWordValidator = VoiceWordValidator(recognizerAvailable = speechRecognizerAvailable),
            decibelMeterDetector = DecibelMeterDetector(
                permissionGranted = hasAudioPermission(),
                micAvailable = hasMicHardware
            )
        )
        engine.audioAvailable = audioManager != null

        decibelMonitor = ForegroundAudioDecibelMonitor(
            onDecibel = { db, nowMs ->
                engine.decibelMeterDetector.onDecibelReading(db, nowMs)
                updateUi()
            },
            onUnavailable = {
                engine.decibelMeterDetector.micAvailable = false
                updateUi()
            }
        )
    }

    private fun bindViews() {
        switchDemoMode = findViewById(R.id.switchDemoMode)
        etPassword = findViewById(R.id.etPassword)
        btnVoice = findViewById(R.id.btnVoice)
        tvErrorBanner = findViewById(R.id.tvErrorBanner)
        btnLogin = findViewById(R.id.btnLogin)
        sealsContainer = findViewById(R.id.sealsContainer)

        sealViews = mapOf(
            ConditionId.MIRROR_PASSWORD to SealViewHolder(findViewById(R.id.sealPassword), R.string.seal_title_password),
            ConditionId.CHARGING to SealViewHolder(findViewById(R.id.sealCharging), R.string.seal_title_charging),
            ConditionId.VIBRATE_MODE to SealViewHolder(findViewById(R.id.sealVibrate), R.string.seal_title_vibrate),
            ConditionId.REQUIRED_APP to SealViewHolder(findViewById(R.id.sealApp), R.string.seal_title_app),
            ConditionId.STEERING_WHEEL to SealViewHolder(findViewById(R.id.sealSteering), R.string.seal_title_steering),
            ConditionId.CONTACT_MESSAGE to SealViewHolder(findViewById(R.id.sealMessage), R.string.seal_title_message),
            ConditionId.VOICE_WORD to SealViewHolder(findViewById(R.id.sealVoice), R.string.seal_title_voice),
            ConditionId.DECIBEL_METER to SealViewHolder(findViewById(R.id.sealDecibel), R.string.seal_title_decibel)
        )

        sealViews.forEach { (conditionId, holder) ->
            holder.tvTitle.setText(holder.titleRes)
            holder.circle.setOnClickListener { showHintDialog(conditionId) }
        }
    }

    private fun setupInteractions() {
        switchDemoMode.setOnCheckedChangeListener { _, isChecked ->
            sealsContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
            updateUi()
        }

        etPassword.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                engine.passwordInput = s?.toString().orEmpty()
                if (showGenericDeniedMessage) {
                    showGenericDeniedMessage = false
                }
                updateUi()
            }
        })

        btnVoice.setOnClickListener { launchVoiceRecognition() }

        btnLogin.setOnClickListener { handleLoginAttempt() }
    }

    override fun onResume() {
        super.onResume()
        // All sensors, microphone sampling, and message listening run strictly in the foreground.
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }

        ForegroundMessageBus.setForegroundListener { sender, body ->
            engine.contactMessageDetector.permissionGranted = hasNotificationAccess()
            engine.contactMessageDetector.onIncomingMessage(
                sender = sender,
                body = body,
                nowMs = SystemClock.elapsedRealtime()
            )
            updateUi()
        }

        val audioGranted = hasAudioPermission()
        engine.decibelMeterDetector.permissionGranted = audioGranted
        if (audioGranted && packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
            engine.decibelMeterDetector.micAvailable = true
            decibelMonitor.start()
        }

        if (!receiversRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(
                this,
                deviceStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiversRegistered = true
        }

        refreshDeviceStates()
        handler.removeCallbacks(foregroundTicker)
        handler.post(foregroundTicker)
        updateUi()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(foregroundTicker)
        sensorManager.unregisterListener(this)
        decibelMonitor.stop()
        ForegroundMessageBus.setForegroundListener(null)
        if (receiversRegistered) {
            unregisterReceiver(deviceStateReceiver)
            receiversRegistered = false
        }
        // Prevent background time from accumulating toward active hold timers.
        engine.resetInProgressOnPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val nowMs = SystemClock.elapsedRealtime()
        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val x = event.values[0]
            engine.steeringWheelDetector.onAccelerometerX(x, nowMs)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun hasNotificationAccess(): Boolean {
        return try {
            NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        } catch (_: SecurityException) {
            false
        }
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshRequiredAppState() {
        try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    Config.REQUIRED_APP_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(Config.REQUIRED_APP_PACKAGE, 0)
            }
            val isEnabled = info.applicationInfo?.enabled == true
            val isLaunchable = packageManager.getLaunchIntentForPackage(Config.REQUIRED_APP_PACKAGE) != null
            engine.requiredAppValidator.queryAvailable = true
            engine.requiredAppValidator.isAppInstalled = isEnabled && isLaunchable
        } catch (_: PackageManager.NameNotFoundException) {
            engine.requiredAppValidator.queryAvailable = true
            engine.requiredAppValidator.isAppInstalled = false
        } catch (_: SecurityException) {
            engine.requiredAppValidator.queryAvailable = false
            engine.requiredAppValidator.isAppInstalled = false
        }
    }

    private fun refreshDeviceStates(batteryIntent: Intent? = null) {
        engine.contactMessageDetector.permissionGranted = hasNotificationAccess()
        engine.decibelMeterDetector.permissionGranted = hasAudioPermission()
        refreshRequiredAppState()

        try {
            val statusIntent = batteryIntent
                ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (statusIntent != null) {
                engine.batteryAvailable = true
                val status = statusIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val plugged = statusIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                engine.isCharging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING
            } else {
                engine.batteryAvailable = false
                engine.isCharging = false
            }
        } catch (_: SecurityException) {
            engine.batteryAvailable = false
            engine.isCharging = false
        }

        try {
            val am = audioManager
            if (am != null) {
                engine.audioAvailable = true
                engine.isVibrateMode = am.ringerMode == AudioManager.RINGER_MODE_VIBRATE
            } else {
                engine.audioAvailable = false
                engine.isVibrateMode = false
            }
        } catch (_: SecurityException) {
            engine.audioAvailable = false
            engine.isVibrateMode = false
        }
    }

    private fun buildSpeechIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Config.VOICE_LOCALE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, Config.VOICE_LOCALE)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt))
        }
    }

    private fun launchVoiceRecognition() {
        if (!speechRecognizerAvailable) {
            Toast.makeText(this, R.string.voice_no_recognizer, Toast.LENGTH_LONG).show()
            return
        }
        // Release microphone before launching external speech recognition
        decibelMonitor.stop()
        try {
            voiceLauncher.launch(buildSpeechIntent())
        } catch (_: ActivityNotFoundException) {
            speechRecognizerAvailable = false
            Toast.makeText(this, R.string.voice_no_recognizer, Toast.LENGTH_LONG).show()
            if (hasAudioPermission()) {
                decibelMonitor.start()
            }
            updateUi()
        }
    }

    private fun handleLoginAttempt() {
        refreshDeviceStates()
        val nowMs = SystemClock.elapsedRealtime()
        val nowEpochMs = System.currentTimeMillis()
        val nowTime = LocalTime.now()

        when (val result = engine.attemptLogin(nowMs, nowEpochMs, nowTime)) {
            is LoginResult.Success -> {
                showGenericDeniedMessage = false
                etPassword.setText("")
                val intent = Intent(this, SuccessActivity::class.java).apply {
                    putExtra(SuccessActivity.EXTRA_ACCESS_TOKEN, result.accessToken)
                }
                startActivity(intent)
            }
            is LoginResult.Locked -> {
                showGenericDeniedMessage = false
                updateUi()
            }
            LoginResult.Denied -> {
                showGenericDeniedMessage = true
                updateUi()
            }
        }
    }

    private fun updateUi() {
        val nowMs = SystemClock.elapsedRealtime()
        val nowEpochMs = System.currentTimeMillis()
        val nowTime = LocalTime.now()

        // Lockout & generic failure banner
        val locked = engine.lockoutManager.isLocked(nowEpochMs)
        btnLogin.isEnabled = !locked
        if (locked) {
            val remainingSec = engine.lockoutManager.remainingLockoutSeconds(nowEpochMs)
            tvErrorBanner.text = getString(R.string.error_locked_format, remainingSec)
            tvErrorBanner.visibility = View.VISIBLE
        } else if (showGenericDeniedMessage) {
            tvErrorBanner.text = getString(R.string.error_generic_denied)
            tvErrorBanner.visibility = View.VISIBLE
        } else {
            tvErrorBanner.visibility = View.GONE
        }

        if (sealsContainer.visibility != View.VISIBLE) return

        val results = engine.evaluateAll(nowMs, nowTime)

        // 1. Mirror password
        val pwdValue = if (engine.passwordInput.isEmpty()) {
            getString(R.string.val_password_empty)
        } else {
            getString(R.string.val_password_entered, engine.passwordInput)
        }
        renderSeal(
            id = ConditionId.MIRROR_PASSWORD,
            satisfied = results[ConditionId.MIRROR_PASSWORD] == true,
            available = true,
            valueText = pwdValue,
            remainingMs = 0L
        )

        // 2. Charging
        val chargingText = when {
            !engine.batteryAvailable -> getString(R.string.val_sensor_missing)
            engine.isCharging -> getString(R.string.val_charging_yes)
            else -> getString(R.string.val_charging_no)
        }
        renderSeal(
            id = ConditionId.CHARGING,
            satisfied = results[ConditionId.CHARGING] == true,
            available = engine.batteryAvailable,
            valueText = chargingText,
            remainingMs = 0L
        )

        // 3. Vibrate mode
        val vibrateText = when {
            !engine.audioAvailable -> getString(R.string.val_sensor_missing)
            engine.isVibrateMode -> getString(R.string.val_vibrate_yes)
            else -> getString(R.string.val_vibrate_no)
        }
        renderSeal(
            id = ConditionId.VIBRATE_MODE,
            satisfied = results[ConditionId.VIBRATE_MODE] == true,
            available = engine.audioAvailable,
            valueText = vibrateText,
            remainingMs = 0L
        )

        // 4. Required installed app (Facebook)
        val appVal = engine.requiredAppValidator
        val appText = when {
            !appVal.queryAvailable -> getString(R.string.val_permission_missing)
            appVal.isAppInstalled -> getString(R.string.val_app_installed, Config.REQUIRED_APP_DISPLAY_NAME)
            else -> getString(R.string.val_app_missing, Config.REQUIRED_APP_DISPLAY_NAME)
        }
        renderSeal(
            id = ConditionId.REQUIRED_APP,
            satisfied = results[ConditionId.REQUIRED_APP] == true,
            available = appVal.queryAvailable,
            valueText = appText,
            remainingMs = 0L
        )

        // 5. Steering wheel
        val steerDet = engine.steeringWheelDetector
        val steerText = if (!steerDet.sensorAvailable) {
            getString(R.string.val_sensor_missing)
        } else {
            val sideLabel = when (steerDet.currentSide) {
                SteeringWheelDetector.TiltSide.LEFT -> getString(R.string.val_tilt_left)
                SteeringWheelDetector.TiltSide.RIGHT -> getString(R.string.val_tilt_right)
                SteeringWheelDetector.TiltSide.CENTER -> getString(R.string.val_tilt_center)
            }
            val displaySteps = if (steerDet.isSatisfied(nowMs)) 3 else steerDet.completedSteps
            getString(R.string.val_steering_format, sideLabel, steerDet.lastTiltX, displaySteps)
        }
        renderSeal(
            id = ConditionId.STEERING_WHEEL,
            satisfied = results[ConditionId.STEERING_WHEEL] == true,
            available = steerDet.sensorAvailable,
            valueText = steerText,
            remainingMs = steerDet.remainingValidMs(nowMs)
        )

        // 6. Secret contact message (NotificationListenerService)
        val msgDet = engine.contactMessageDetector
        val msgText = when {
            !msgDet.permissionGranted -> getString(R.string.val_permission_missing)
            msgDet.lastSender != null && msgDet.lastMessagePreview != null ->
                getString(R.string.val_message_received, msgDet.lastSender!!, msgDet.lastMessagePreview!!)
            else -> getString(R.string.val_message_waiting)
        }
        renderSeal(
            id = ConditionId.CONTACT_MESSAGE,
            satisfied = results[ConditionId.CONTACT_MESSAGE] == true,
            available = msgDet.permissionGranted,
            valueText = msgText,
            remainingMs = msgDet.remainingValidMs(nowMs)
        )

        // 7. Voice word
        val voiceVal = engine.voiceWordValidator
        val voiceText = when {
            !speechRecognizerAvailable || !voiceVal.recognizerAvailable -> getString(R.string.val_voice_missing)
            voiceVal.lastHeardWord != null -> voiceVal.lastHeardWord!!
            else -> getString(R.string.val_voice_none)
        }
        renderSeal(
            id = ConditionId.VOICE_WORD,
            satisfied = results[ConditionId.VOICE_WORD] == true,
            available = speechRecognizerAvailable && voiceVal.recognizerAvailable,
            valueText = voiceText,
            remainingMs = voiceVal.remainingValidMs(nowMs)
        )

        // 8. Decibel meter
        val dbDet = engine.decibelMeterDetector
        val dbAvailable = dbDet.permissionGranted && dbDet.micAvailable
        val targetSecs = Config.DECIBEL_HOLD_DURATION_MS / 1000.0
        val dbText = when {
            !dbDet.permissionGranted -> getString(R.string.val_permission_missing)
            !dbDet.micAvailable -> getString(R.string.val_sensor_missing)
            dbDet.currentDb == null -> getString(R.string.val_decibel_waiting)
            dbDet.isHoldingLoud() && !dbDet.isSatisfied(nowMs) -> {
                val secs = (dbDet.currentHoldDurationMs(nowMs) / 1000.0).coerceAtMost(targetSecs)
                getString(R.string.val_decibel_holding, dbDet.currentDb!!, secs, targetSecs)
            }
            else -> getString(R.string.val_decibel_live, dbDet.currentDb!!)
        }
        renderSeal(
            id = ConditionId.DECIBEL_METER,
            satisfied = results[ConditionId.DECIBEL_METER] == true,
            available = dbAvailable,
            valueText = dbText,
            remainingMs = dbDet.remainingValidMs(nowMs)
        )
    }

    private fun renderSeal(
        id: ConditionId,
        satisfied: Boolean,
        available: Boolean,
        valueText: String,
        remainingMs: Long
    ) {
        val holder = sealViews[id] ?: return
        holder.tvValue.text = valueText

        when {
            !available -> {
                holder.circle.setBackgroundResource(R.drawable.bg_seal_unavailable)
                holder.tvStatus.text = "!"
                val errColor = ContextCompat.getColor(this, R.color.error_text)
                holder.tvStatus.setTextColor(errColor)
                holder.tvTitle.setTextColor(errColor)
                holder.tvValue.setTextColor(errColor)
                holder.tvTtl.visibility = View.GONE
            }
            satisfied -> {
                holder.circle.setBackgroundResource(R.drawable.bg_seal_active)
                holder.tvStatus.text = "✓"
                val onGreen = ContextCompat.getColor(this, R.color.text_on_green)
                val onGreenMuted = ContextCompat.getColor(this, R.color.text_on_green_muted)
                holder.tvStatus.setTextColor(onGreen)
                holder.tvTitle.setTextColor(onGreen)
                holder.tvValue.setTextColor(onGreenMuted)
                if (remainingMs > 0L) {
                    val secs = (remainingMs + 999L) / 1000L
                    holder.tvTtl.text = getString(R.string.val_ttl_seconds, secs)
                    holder.tvTtl.visibility = View.VISIBLE
                } else {
                    holder.tvTtl.visibility = View.GONE
                }
            }
            else -> {
                holder.circle.setBackgroundResource(R.drawable.bg_seal_inactive)
                holder.tvStatus.text = "○"
                val primary = ContextCompat.getColor(this, R.color.text_primary)
                val secondary = ContextCompat.getColor(this, R.color.text_secondary)
                holder.tvStatus.setTextColor(secondary)
                holder.tvTitle.setTextColor(primary)
                holder.tvValue.setTextColor(secondary)
                holder.tvTtl.visibility = View.GONE
            }
        }
    }

    private fun showHintDialog(conditionId: ConditionId) {
        val holder = sealViews[conditionId] ?: return
        val title = getString(holder.titleRes)
        val message = when (conditionId) {
            ConditionId.MIRROR_PASSWORD -> getString(R.string.hint_password)
            ConditionId.CHARGING -> getString(R.string.hint_charging)
            ConditionId.VIBRATE_MODE -> getString(R.string.hint_vibrate)
            ConditionId.REQUIRED_APP -> getString(R.string.hint_app, Config.REQUIRED_APP_DISPLAY_NAME)
            ConditionId.STEERING_WHEEL -> getString(R.string.hint_steering)
            ConditionId.CONTACT_MESSAGE -> getString(R.string.hint_message)
            ConditionId.VOICE_WORD -> getString(R.string.hint_voice)
            ConditionId.DECIBEL_METER -> getString(
                R.string.hint_decibel,
                Config.DECIBEL_THRESHOLD_DB,
                Config.DECIBEL_HOLD_DURATION_MS / 1000.0
            )
        }

        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(R.string.hint_dialog_close, null)

        when (conditionId) {
            ConditionId.VOICE_WORD -> if (speechRecognizerAvailable) {
                builder.setPositiveButton(R.string.voice_action_speak) { _, _ ->
                    launchVoiceRecognition()
                }
            }
            ConditionId.CONTACT_MESSAGE -> if (!hasNotificationAccess()) {
                builder.setPositiveButton(R.string.message_action_grant_access) { _, _ ->
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
            ConditionId.DECIBEL_METER -> if (!hasAudioPermission()) {
                builder.setPositiveButton(R.string.decibel_action_grant_permission) { _, _ ->
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            else -> Unit
        }
        builder.show()
    }

    private class SealViewHolder(root: View, val titleRes: Int) {
        val circle: LinearLayout = root.findViewById(R.id.sealCircle)
        val tvStatus: TextView = root.findViewById(R.id.tvSealStatus)
        val tvTitle: TextView = root.findViewById(R.id.tvSealTitle)
        val tvValue: TextView = root.findViewById(R.id.tvSealValue)
        val tvTtl: TextView = root.findViewById(R.id.tvSealTtl)
    }
}
