package com.ghostrun.app.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorOsSettingsTest {

    @Test
    fun detectsOplusRomProperty() {
        assertTrue(
            ColorOsSettings.detectColorOs(
                oplusRom = "V16.0.0",
                oppoRom = "",
                manufacturer = "OnePlus",
                brand = "OnePlus",
                reflectionSucceeded = true,
            ),
        )
    }

    @Test
    fun detectsLegacyOppoRomProperty() {
        assertTrue(
            ColorOsSettings.detectColorOs(
                oplusRom = "",
                oppoRom = "V13.1.0",
                manufacturer = "OPPO",
                brand = "OPPO",
                reflectionSucceeded = true,
            ),
        )
    }

    @Test
    fun ignoresCustomRomOnOnePlusWhenReflectionSucceeds() {
        assertFalse(
            ColorOsSettings.detectColorOs(
                oplusRom = "",
                oppoRom = "",
                manufacturer = "OnePlus",
                brand = "OnePlus",
                reflectionSucceeded = true,
            ),
        )
    }

    @Test
    fun fallsBackToBrandWhenReflectionFails() {
        assertTrue(
            ColorOsSettings.detectColorOs(
                oplusRom = null,
                oppoRom = null,
                manufacturer = "OPPO",
                brand = "OPPO",
                reflectionSucceeded = false,
            ),
        )
        assertTrue(
            ColorOsSettings.detectColorOs(
                oplusRom = null,
                oppoRom = null,
                manufacturer = "OnePlus",
                brand = "OnePlus",
                reflectionSucceeded = false,
            ),
        )
        assertTrue(
            ColorOsSettings.detectColorOs(
                oplusRom = null,
                oppoRom = null,
                manufacturer = "realme",
                brand = "realme",
                reflectionSucceeded = false,
            ),
        )
        assertFalse(
            ColorOsSettings.detectColorOs(
                oplusRom = null,
                oppoRom = null,
                manufacturer = "Xiaomi",
                brand = "Xiaomi",
                reflectionSucceeded = false,
            ),
        )
    }
}
