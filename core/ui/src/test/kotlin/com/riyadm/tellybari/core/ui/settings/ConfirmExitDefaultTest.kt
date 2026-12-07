package com.riyadm.tellybari.core.ui.settings

import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.asksBeforeExit
import com.riyadm.tellybari.core.model.withConfirmExit
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Ask before exiting": on by default on TVs, off by default on phones, and a viewer's own choice always wins. */
class ConfirmExitDefaultTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun defaults_tvAsks_phoneDoesNot() {
        val s = AppSettings()
        assertTrue(s.asksBeforeExit(isTv = true))
        assertFalse(s.asksBeforeExit(isTv = false))
    }

    @Test
    fun aViewerWhoTurnsItOffOnTheTv_keepsItOff_andOnStaysOn() {
        val off = AppSettings().withConfirmExit(false)
        assertFalse(off.asksBeforeExit(isTv = true))
        assertFalse(off.asksBeforeExit(isTv = false))
        val on = AppSettings().withConfirmExit(true)
        assertTrue(on.asksBeforeExit(isTv = true))
        assertTrue(on.asksBeforeExit(isTv = false))
    }

    @Test
    fun settingsSavedBeforeThisVersion_keepAnExplicitOn_andGetTheTvDefaultOtherwise() {
        // Older versions stored every field (encodeDefaults) and had no "chosen" flag.
        val explicitOn = json.decodeFromString(AppSettings.serializer(), """{"confirmExit":true,"simpleMode":false}""")
        assertTrue(explicitOn.asksBeforeExit(isTv = true))
        assertTrue("phones keep their stored choice", explicitOn.asksBeforeExit(isTv = false))
        val storedOff = json.decodeFromString(AppSettings.serializer(), """{"confirmExit":false}""")
        assertTrue("TV default", storedOff.asksBeforeExit(isTv = true))
        assertFalse("phone default unchanged", storedOff.asksBeforeExit(isTv = false))
    }

    @Test
    fun theChoiceSurvivesSavingAndLoading() {
        val saved = json.encodeToString(AppSettings.serializer(), AppSettings().withConfirmExit(false))
        val loaded = json.decodeFromString(AppSettings.serializer(), saved)
        assertFalse(loaded.asksBeforeExit(isTv = true))
        assertEquals(AppSettings().withConfirmExit(false), loaded)
    }

    @Test
    fun newFields_haveSafeDefaults() {
        val old = json.decodeFromString(AppSettings.serializer(), "{}")
        assertTrue("skipping dead channels while zapping is on by default", old.skipFailedWhenZapping)
        assertEquals(0, old.simpleModeTipShown)
    }
}
