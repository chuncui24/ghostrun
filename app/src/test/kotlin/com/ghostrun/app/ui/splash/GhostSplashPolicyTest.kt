package com.ghostrun.app.ui.splash

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostSplashPolicyTest {

    @Test
    fun normalLaunchWithoutOobePlaysSplash() {
        assertFalse(
            SplashLaunchPolicy.shouldSkipOnCreate(
                launchToSimulate = false,
                showOobe = false,
            ),
        )
    }

    @Test
    fun normalLaunchWithOobePlaysSplash() {
        assertFalse(
            SplashLaunchPolicy.shouldSkipOnCreate(
                launchToSimulate = false,
                showOobe = true,
            ),
        )
    }

    @Test
    fun notificationLaunchWithoutOobeSkipsSplash() {
        assertTrue(
            SplashLaunchPolicy.shouldSkipOnCreate(
                launchToSimulate = true,
                showOobe = false,
            ),
        )
    }

    @Test
    fun notificationLaunchWithOobePlaysSplash() {
        assertFalse(
            SplashLaunchPolicy.shouldSkipOnCreate(
                launchToSimulate = true,
                showOobe = true,
            ),
        )
    }
}
