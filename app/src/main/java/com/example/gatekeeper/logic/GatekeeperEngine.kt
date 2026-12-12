package com.example.gatekeeper.logic

import java.time.LocalTime

sealed class LoginResult {
    data class Success(val accessToken: String) : LoginResult()
    data class Locked(val remainingSeconds: Long) : LoginResult()
    data object Denied : LoginResult()
}

/**
 * Central coordinator that combines all 8 authentication conditions, the lockout manager,
 * and the single-use access token store.
 */
class GatekeeperEngine(
    val lockoutManager: LockoutManager,
    val accessTokenStore: AccessTokenStore,
    val mirrorPasswordValidator: MirrorPasswordValidator = MirrorPasswordValidator(),
    val requiredAppValidator: RequiredAppValidator = RequiredAppValidator(queryAvailable = true, isAppInstalled = false),
    val steeringWheelDetector: SteeringWheelDetector = SteeringWheelDetector(sensorAvailable = true),
    val contactMessageDetector: ContactMessageDetector = ContactMessageDetector(permissionGranted = true),
    val voiceWordValidator: VoiceWordValidator = VoiceWordValidator(recognizerAvailable = true),
    val decibelMeterDetector: DecibelMeterDetector = DecibelMeterDetector(permissionGranted = true, micAvailable = true)
) {
    var passwordInput: String = ""
    var batteryAvailable: Boolean = true
    var isCharging: Boolean = false
    var audioAvailable: Boolean = true
    var isVibrateMode: Boolean = false

    fun evaluateAll(nowMs: Long, nowTime: LocalTime): Map<ConditionId, Boolean> {
        return mapOf(
            ConditionId.MIRROR_PASSWORD to mirrorPasswordValidator.isValid(passwordInput, nowTime),
            ConditionId.CHARGING to (batteryAvailable && isCharging),
            ConditionId.VIBRATE_MODE to (audioAvailable && isVibrateMode),
            ConditionId.REQUIRED_APP to requiredAppValidator.isSatisfied(),
            ConditionId.STEERING_WHEEL to steeringWheelDetector.isSatisfied(nowMs),
            ConditionId.CONTACT_MESSAGE to contactMessageDetector.isSatisfied(nowMs),
            ConditionId.VOICE_WORD to voiceWordValidator.isSatisfied(nowMs),
            ConditionId.DECIBEL_METER to decibelMeterDetector.isSatisfied(nowMs)
        )
    }

    fun attemptLogin(nowMs: Long, nowEpochMs: Long, nowTime: LocalTime): LoginResult {
        if (lockoutManager.isLocked(nowEpochMs)) {
            return LoginResult.Locked(lockoutManager.remainingLockoutSeconds(nowEpochMs))
        }

        val results = evaluateAll(nowMs, nowTime)
        val allPassed = results.values.all { it }

        return if (allPassed) {
            lockoutManager.recordSuccess()
            resetTimedConditions()
            passwordInput = ""
            val token = accessTokenStore.issueToken(nowMs)
            LoginResult.Success(token)
        } else {
            val appliedLockoutMs = lockoutManager.recordFailure(nowEpochMs)
            if (appliedLockoutMs > 0L) {
                LoginResult.Locked(lockoutManager.remainingLockoutSeconds(nowEpochMs))
            } else {
                LoginResult.Denied
            }
        }
    }

    fun resetInProgressOnPause() {
        steeringWheelDetector.resetInProgress()
        decibelMeterDetector.resetInProgress()
    }

    fun resetTimedConditions() {
        steeringWheelDetector.resetAll()
        contactMessageDetector.resetAll()
        voiceWordValidator.resetAll()
        decibelMeterDetector.resetAll()
    }
}
