package com.riyadm.tellybari.feature.tv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where Options opens (TV review 4, L6): always the first row, in every mode; a screen opened from it returns to its row. */
class QuickActionsStartTest {

    /** What the panel does while it is open: focus moves (and OK, which first focuses the row) set quickFocusedItem. */
    private fun TvPlayerState.focus(row: String) {
        quickFocusedItem = row
    }

    @Test
    fun merelyMovingToARow_doesNotChangeWhereOptionsOpensNextTime() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull("first row", p.quickActionsInitialRow())
        p.focus(ITEM_INFO)
        p.closeOverlays()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull("still the first row", p.quickActionsInitialRow())
    }

    @Test
    fun aRowActivatedEarlier_doesNotChangeWhereOptionsOpensNextTime() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.focus(ITEM_ASPECT) // then OK: Picture size chosen
        p.closeOverlays()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertNull("first row, also outside Simple Mode", p.quickActionsInitialRow())
    }

    @Test
    fun returningFromAScreenOpenedFromOptions_keepsItsRow() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.focus(ITEM_GUIDE)
        // The Guide opened on top; Options stays the open overlay and is shown again on Back.
        assertEquals(ITEM_GUIDE, p.quickActionsInitialRow())
    }

    @Test
    fun openingAgainWhileOpen_keepsTheFocusedRow() {
        val p = TvPlayerState()
        p.open(PlayerOverlay.QUICK_ACTIONS)
        p.focus(ITEM_SETTINGS)
        p.open(PlayerOverlay.QUICK_ACTIONS)
        assertEquals(ITEM_SETTINGS, p.quickActionsInitialRow())
    }
}
