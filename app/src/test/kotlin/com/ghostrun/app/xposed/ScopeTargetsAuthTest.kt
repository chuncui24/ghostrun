package com.ghostrun.app.xposed

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScopeTargetsAuthTest {

    @Test
    fun `sim state access rejects opted out presets and unknown callers`() {
        val self = "com.ghostrun.app"
        val effective = setOf("com.custom.runner")
        val presets = setOf("com.yunzhi.tiyu", "com.keep.keep")

        assertTrue(ScopeTargets.isCallerAllowedForSimState(self, self, effective))
        assertTrue(ScopeTargets.isCallerAllowedForSimState("com.custom.runner", self, effective))

        assertFalse(ScopeTargets.isCallerAllowedForSimState("com.yunzhi.tiyu", self, effective))
        assertFalse(ScopeTargets.isCallerAllowedForSimState("com.keep.keep", self, effective))
        assertFalse(ScopeTargets.isCallerAllowedForSimState("com.evil.tracker", self, effective))
        assertFalse(ScopeTargets.isCallerAllowedForSimState(null, self, effective))
        assertFalse(ScopeTargets.isCallerAllowedForSimState(" ", self, effective))

        assertTrue(ScopeTargets.isCallerAllowedForScopeQuery("com.yunzhi.tiyu", self, effective, presets))
        assertFalse(ScopeTargets.isCallerAllowedForScopeQuery("com.evil.tracker", self, effective, presets))
    }
}
