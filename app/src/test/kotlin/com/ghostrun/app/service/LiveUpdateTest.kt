package com.ghostrun.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateTest {

    @Test
    fun api35IsNotSupported() {
        assertFalse(LiveUpdate.isApiLevelSupported(35))
    }

    @Test
    fun api36IsSupportedForColorOs16() {
        assertTrue(LiveUpdate.isApiLevelSupported(36))
    }

    @Test
    fun api37IsSupported() {
        assertTrue(LiveUpdate.isApiLevelSupported(37))
    }

    @Test
    fun resolveStatusCoversAllStates() {
        assertEquals(
            LiveUpdate.Status.UNSUPPORTED,
            LiveUpdate.resolveStatus(apiSupported = false, canPostPromoted = false),
        )
        assertEquals(
            LiveUpdate.Status.UNSUPPORTED,
            LiveUpdate.resolveStatus(apiSupported = false, canPostPromoted = true),
        )
        assertEquals(
            LiveUpdate.Status.GRANTED,
            LiveUpdate.resolveStatus(apiSupported = true, canPostPromoted = true),
        )
        assertEquals(
            LiveUpdate.Status.DENIED,
            LiveUpdate.resolveStatus(apiSupported = true, canPostPromoted = false),
        )
    }

    @Test
    fun shortTextTruncatesAtSevenChars() {
        assertEquals("", LiveUpdate.shortText(""))
        assertEquals("1.2km", LiveUpdate.shortText("1.2km"))
        assertEquals("1234567", LiveUpdate.shortText("1234567"))
        assertEquals("1234567", LiveUpdate.shortText("12345678"))
    }
}
