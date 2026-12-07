package com.riyadm.tellybari.feature.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where the playback controls open (TV review 4, M1): Simple Mode always on Play/Pause; otherwise on the button last
 * activated with OK (never one merely moved over, never Favorite); a dialog or the Guide opened from the bar returns to
 * its button.
 */
class ControlsStartTest {

    /** What the bar does while it is open: focus moves set controlsFocusedButton, OK also sets controlsActivatedButton. */
    private fun TvPlayerState.focus(button: String) {
        controlsFocusedButton = button
    }

    private fun TvPlayerState.activate(button: String) {
        controlsFocusedButton = button
        controlsActivatedButton = button
    }

    private fun TvPlayerState.reopen() {
        closeOverlays()
        open(PlayerOverlay.CONTROLS)
    }

    @Test
    fun firstOpen_isPlayPause() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        assertEquals(KEY_PLAY, p.controlsInitialButton(simpleMode = false))
        assertEquals(KEY_PLAY, p.controlsInitialButton(simpleMode = true))
    }

    @Test
    fun merelyMovingOntoTheStar_doesNotMakeTheNextOpenStartThere() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        p.focus(KEY_FAVORITE)
        p.reopen()
        assertEquals(KEY_PLAY, p.controlsInitialButton(simpleMode = false))
        assertEquals(KEY_PLAY, p.controlsInitialButton(simpleMode = true))
    }

    @Test
    fun anActivatedButton_isWhereTheBarOpensNextTime_outsideSimpleMode() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        p.activate(KEY_NEXT)
        p.focus(KEY_INFO) // wandering afterwards does not matter
        p.reopen()
        assertEquals(KEY_NEXT, p.controlsInitialButton(simpleMode = false))
    }

    @Test
    fun simpleMode_alwaysOpensOnPlayPause() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        p.activate(KEY_GUIDE)
        p.reopen()
        assertEquals(KEY_PLAY, p.controlsInitialButton(simpleMode = true))
    }

    @Test
    fun anActivatedFavorite_isNotRemembered() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        p.activate(KEY_FAVORITE)
        p.reopen()
        assertEquals("a second OK must not undo the favourite", KEY_PLAY, p.controlsInitialButton(simpleMode = false))
    }

    @Test
    fun returningFromADialogOrTheGuideOpenedFromTheBar_keepsItsButton() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.CONTROLS)
        p.activate(KEY_INFO)
        // Channel info is a dialog over the open bar: the bar is still open when it closes.
        assertEquals(KEY_INFO, p.controlsInitialButton(simpleMode = true))
        assertEquals(KEY_INFO, p.controlsInitialButton(simpleMode = false))
    }

    @Test
    fun theRuleItself() {
        assertEquals(KEY_PLAY, ControlsStart.button(null, simpleMode = false))
        assertEquals(KEY_GUIDE, ControlsStart.button(KEY_GUIDE, simpleMode = false))
        assertEquals(KEY_PLAY, ControlsStart.button(KEY_GUIDE, simpleMode = true))
        assertEquals(KEY_PLAY, ControlsStart.button(KEY_FAVORITE, simpleMode = false))
    }
}
