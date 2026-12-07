package com.riyadm.tellybari.feature.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where Options opens (TV review 3, M3): the first row unless a row was activated; always the first in Simple Mode. */
class QuickActionsStartTest {

    /** What the panel does while it is open: focus moves set quickFocusedItem, OK also sets quickActivatedItem. */
    private fun TvPlayerState.focus(row: String) {
        quickFocusedItem = row
    }

    private fun TvPlayerState.activate(row: String) {
        quickFocusedItem = row
        quickActivatedItem = row
    }

    @Test
    fun merelyMovingToARow_doesNotChangeWhereOptionsOpensNextTime() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull("first row", p.quickActionsInitialRow(simpleMode = false))
        p.focus(ITEM_INFO)
        p.closeOverlays()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull("still the first row", p.quickActionsInitialRow(simpleMode = false))
    }

    @Test
    fun aRowActivatedThisSession_isWhereOptionsOpensNextTime() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.activate(ITEM_ASPECT)
        p.focus(ITEM_INFO) // wandering afterwards does not matter
        p.closeOverlays()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertEquals(ITEM_ASPECT, p.quickActionsInitialRow(simpleMode = false))
    }

    @Test
    fun simpleMode_alwaysOpensOnTheFirstRow() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.activate(ITEM_SLEEP)
        p.closeOverlays()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull(p.quickActionsInitialRow(simpleMode = true))
    }

    @Test
    fun returningFromAScreenOpenedFromOptions_keepsItsRow() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.activate(ITEM_GUIDE)
        // The Guide opened on top; Options stays the open overlay and is shown again on Back.
        assertEquals(ITEM_GUIDE, p.quickActionsInitialRow(simpleMode = true))
        assertEquals(ITEM_GUIDE, p.quickActionsInitialRow(simpleMode = false))
    }

    @Test
    fun openingAgainWhileOpen_keepsTheFocusedRow() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.focus(ITEM_SETTINGS)
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertEquals(ITEM_SETTINGS, p.quickActionsInitialRow(simpleMode = false))
    }
}
