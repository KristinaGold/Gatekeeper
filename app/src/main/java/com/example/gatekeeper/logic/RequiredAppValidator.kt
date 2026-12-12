package com.example.gatekeeper.logic

/**
 * Condition 4: Required installed app.
 * Checks whether [Config.REQUIRED_APP_PACKAGE] (e.g. Facebook) is installed on the device.
 * Fails closed when package visibility / query fails.
 */
class RequiredAppValidator(
    var queryAvailable: Boolean = true,
    var isAppInstalled: Boolean = false
) {
    fun isSatisfied(): Boolean = queryAvailable && isAppInstalled
}
