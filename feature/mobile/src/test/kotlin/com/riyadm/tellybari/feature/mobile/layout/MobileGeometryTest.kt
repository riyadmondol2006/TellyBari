package com.riyadm.tellybari.feature.mobile.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MobileGeometryTest {

    // Pixel 6: 411 x 914 dp, status bar 24 dp, gesture handle 24 dp; landscape cutout on the left.
    private val portraitInsets = EdgesDp(top = 24f, bottom = 24f)
    private val landscapeInsets = EdgesDp(left = 32f, top = 24f, bottom = 24f)

    private fun phonePortrait(tab: MobileTab, hasChannel: Boolean = true, fullscreen: Boolean = false) =
        MobileGeometry.compute(GeometryInput(411f, 914f, portraitInsets, tab, fullscreen, hasChannel))

    private fun phoneLandscape(tab: MobileTab, fullscreen: Boolean = false) =
        MobileGeometry.compute(GeometryInput(914f, 411f, landscapeInsets, tab, fullscreen, hasChannel = true))

    @Test
    fun phonePortraitLiveTv_inlinePlayerAtTopBelowStatusBar() {
        val g = phonePortrait(MobileTab.LIVE)
        assertEquals(NavStyle.BOTTOM_BAR, g.nav)
        assertEquals(PlayerMode.INLINE, g.player)
        assertEquals(0f, g.playerRect.x, 0.01f)
        assertEquals(24f, g.playerRect.y, 0.01f)
        assertEquals(411f, g.playerRect.width, 0.01f)
        assertEquals(411f * 9f / 16f, g.playerRect.height, 0.01f)
        val bar = g.bottomBarRect!!
        assertEquals(914f - 80f - 24f, bar.y, 0.01f)
        assertEquals(bar.y, g.contentRect.bottom, 0.01f)
        assertNull(g.miniBarRect)
    }

    @Test
    fun phonePortraitOtherTab_miniPlayerAboveBottomBar() {
        val g = phonePortrait(MobileTab.CHANNELS)
        assertEquals(PlayerMode.MINI, g.player)
        val mini = g.miniBarRect!!
        val bar = g.bottomBarRect!!
        assertEquals(bar.y, mini.bottom, 0.01f)
        assertEquals(mini.y, g.contentRect.bottom, 0.01f)
        // The video thumbnail sits inside the bar, 16:9.
        assertTrue(g.playerRect.y >= mini.y && g.playerRect.bottom <= mini.bottom)
        assertEquals(16f / 9f, g.playerRect.width / g.playerRect.height, 0.01f)
        assertEquals(g.playerRect.right - mini.x, g.miniThumbEnd, 0.01f)
    }

    @Test
    fun nothingTuned_hiddenZeroSizePlayerAndNoMiniBar() {
        val g = phonePortrait(MobileTab.LIVE, hasChannel = false)
        assertEquals(PlayerMode.HIDDEN, g.player)
        assertEquals(0f, g.playerRect.width, 0f)
        assertEquals(0f, g.playerRect.height, 0f)
        assertNull(phonePortrait(MobileTab.GUIDE, hasChannel = false).miniBarRect)
    }

    @Test
    fun fullscreen_coversWholeWindowWithoutNavigation() {
        val g = phoneLandscape(MobileTab.LIVE, fullscreen = true)
        assertEquals(NavStyle.NONE, g.nav)
        assertEquals(PlayerMode.FULLSCREEN, g.player)
        assertEquals(RectDp(0f, 0f, 914f, 411f), g.playerRect)
        assertNull(g.railRect)
        assertNull(g.bottomBarRect)
        assertEquals(landscapeInsets, g.contentPadding)
    }

    @Test
    fun fullscreenWithoutChannel_isIgnored() {
        val g = phonePortrait(MobileTab.LIVE, hasChannel = false, fullscreen = true)
        assertEquals(NavStyle.BOTTOM_BAR, g.nav)
        assertEquals(PlayerMode.HIDDEN, g.player)
    }

    @Test
    fun phoneLandscapeNotFullscreen_usesRailAndKeepsMiniBarAboveGestureArea() {
        val g = phoneLandscape(MobileTab.CHANNELS)
        assertEquals(NavStyle.RAIL, g.nav)
        val rail = g.railRect!!
        assertEquals(32f + GeometryInput.DEFAULT_RAIL_WIDTH, rail.width, 0.01f)
        assertEquals(rail.right, g.contentRect.x, 0.01f)
        val mini = g.miniBarRect!!
        assertEquals(411f, mini.bottom, 0.01f)
        assertEquals(GeometryInput.DEFAULT_MINI_BAR_HEIGHT + 24f, mini.height, 0.01f)
        // The rail already absorbs the left cutout.
        assertEquals(0f, g.contentPadding.left, 0f)
        assertEquals(24f, g.chromePadding.bottom, 0f)
    }

    @Test
    fun wideLandscapeLiveTv_sideBySide() {
        val g = MobileGeometry.compute(GeometryInput(1280f, 800f, EdgesDp(top = 24f, bottom = 24f), MobileTab.LIVE, false, true))
        assertEquals(NavStyle.RAIL, g.nav)
        assertEquals(PlayerMode.SIDE, g.player)
        val usable = 1280f - GeometryInput.DEFAULT_RAIL_WIDTH
        assertEquals(usable * MobileGeometry.SIDE_PLAYER_FRACTION, g.playerRect.width, 0.5f)
        assertEquals(16f / 9f, g.playerRect.width / g.playerRect.height, 0.01f)
    }

    @Test
    fun tabletPortraitLiveTv_railWithInlinePlayer() {
        val g = MobileGeometry.compute(GeometryInput(800f, 1280f, EdgesDp(top = 24f, bottom = 24f), MobileTab.LIVE, false, true))
        assertEquals(NavStyle.RAIL, g.nav)
        assertEquals(PlayerMode.INLINE, g.player)
        assertEquals(g.contentRect.x, g.playerRect.x, 0.01f)
    }

    @Test
    fun inlinePlayerNeverTallerThanHalfTheContent() {
        // A very wide, short window that is still portrait-ish: the 16:9 height would eat the whole screen.
        val g = MobileGeometry.compute(GeometryInput(560f, 600f, EdgesDp(top = 24f), MobileTab.LIVE, false, true))
        assertEquals(PlayerMode.INLINE, g.player)
        assertTrue(g.playerRect.height <= (g.contentRect.height - 24f) * 0.5f + 0.01f)
        assertEquals(16f / 9f, g.playerRect.width / g.playerRect.height, 0.01f)
    }

    @Test
    fun largerChromeFromFontScale_movesContentUp() {
        val normal = phonePortrait(MobileTab.CHANNELS)
        val big = MobileGeometry.compute(
            GeometryInput(411f, 914f, portraitInsets, MobileTab.CHANNELS, false, true, bottomBarHeight = 100f, miniBarHeight = 96f),
        )
        assertEquals(normal.contentRect.bottom - 20f - 24f, big.contentRect.bottom, 0.01f)
    }

    @Test
    fun playerInContent_isRelativeToContent() {
        val g = phoneLandscape(MobileTab.CHANNELS)
        assertEquals(g.playerRect.x - g.contentRect.x, g.playerInContent.x, 0.01f)
    }

    @Test
    fun windowClasses() {
        assertTrue(MobileGeometry.isPhoneLandscape(914f, 411f))
        assertTrue(!MobileGeometry.isPhoneLandscape(411f, 914f))
        assertTrue(MobileGeometry.isTablet(800f, 1280f))
        assertTrue(!MobileGeometry.isTablet(914f, 411f))
    }
}
