package com.example.gatekeeper.logic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequiredAppValidatorTest {

    @Test
    fun installedApp_passes() {
        val validator = RequiredAppValidator(queryAvailable = true, isAppInstalled = true)
        assertTrue(validator.isSatisfied())
    }

    @Test
    fun missingApp_fails() {
        val validator = RequiredAppValidator(queryAvailable = true, isAppInstalled = false)
        assertFalse(validator.isSatisfied())
    }

    @Test
    fun unavailableQuery_failsClosed() {
        val validator = RequiredAppValidator(queryAvailable = false, isAppInstalled = true)
        assertFalse(validator.isSatisfied())
    }
}
