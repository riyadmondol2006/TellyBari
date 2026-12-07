package com.riyadm.tellybari.core.ui.watch

import com.riyadm.tellybari.core.ui.ParentalPin
import com.riyadm.tellybari.core.ui.fakes.channel
import com.riyadm.tellybari.core.ui.home.HomeViewModel
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.LineupSetting
import com.riyadm.tellybari.core.model.StartupBehavior
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LineupsTest {
    private val lineup = listOf(channel(10, 1), channel(20, 5), channel(30, 9))

    @Test
    fun needsAllChannels_fewerThanTwo_orNoneWorking() {
        assertTrue("empty", Lineups.needsAllChannels(emptyList(), null))
        assertTrue("one channel", Lineups.needsAllChannels(listOf(channel(1)), null))
        assertFalse("two working", Lineups.needsAllChannels(listOf(channel(1), channel(2)), null))
        val dead2 = channel(2).copy(isTemporarilyUnavailable = true)
        assertFalse("one still works", Lineups.needsAllChannels(listOf(channel(1), dead2), null))
        assertTrue("the other is failing right now", Lineups.needsAllChannels(listOf(channel(1), dead2), failingId = 1))
        assertTrue("all marked", Lineups.needsAllChannels(listOf(channel(1).copy(isTemporarilyUnavailable = true), dead2), null))
        assertEquals(AllChannelsReason.TOO_FEW, Lineups.allChannelsReason(listOf(channel(1))))
        assertEquals(AllChannelsReason.NONE_WORKING, Lineups.allChannelsReason(listOf(channel(1), dead2)))
    }

    @Test
    fun listAfterPick_keepsTheUpDownListWhenItHasTheChannel() {
        val favorites = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID)
        val news = ChannelFilter.Category("news")
        val newsList = listOf(channel(1), channel(3))
        assertNull("All channels has every channel", Lineups.listAfterPick(ChannelFilter.All, emptyList(), false, 7, favorites))
        assertNull("in the list", Lineups.listAfterPick(news, newsList, false, 3, favorites))
        assertEquals("not in the list", favorites, Lineups.listAfterPick(news, newsList, false, 7, favorites))
        assertNull("Up/Down go through all channels anyway", Lineups.listAfterPick(news, newsList, true, 7, favorites))
        assertNull("same list", Lineups.listAfterPick(favorites, emptyList(), false, 7, favorites))
        assertEquals(ChannelFilter.All, Lineups.listAfterPick(news, newsList, false, 7, ChannelFilter.All))
    }

    @Test
    fun startsWithFavorites_onlyWithFavorites_whenChosenOrSimpleMode() {
        val resume = StartupBehavior.RESUME_LAST
        assertFalse(Lineups.startsWithFavorites(LineupSetting.ALL, simpleMode = false, startup = resume, hasFavorites = true))
        assertTrue(Lineups.startsWithFavorites(LineupSetting.FAVORITES, simpleMode = false, startup = resume, hasFavorites = true))
        assertTrue(Lineups.startsWithFavorites(LineupSetting.ALL, simpleMode = true, startup = resume, hasFavorites = true))
        assertTrue(Lineups.startsWithFavorites(LineupSetting.ALL, simpleMode = false, startup = StartupBehavior.FAVORITES, hasFavorites = true))
        assertFalse("no favourites", Lineups.startsWithFavorites(LineupSetting.FAVORITES, simpleMode = true, startup = resume, hasFavorites = false))
    }

    @Test
    fun neighbor_movesAndWraps() {
        assertEquals(20L, Lineups.neighbor(lineup, 10, 1, +1)?.id)
        assertEquals(10L, Lineups.neighbor(lineup, 30, 9, +1)?.id)
        assertEquals(30L, Lineups.neighbor(lineup, 10, 1, -1)?.id)
    }

    @Test
    fun neighbor_fromChannelOutsideLineup_usesNearestNumber() {
        assertEquals(20L, Lineups.neighbor(lineup, 99, 3, +1)?.id)
        assertEquals(10L, Lineups.neighbor(lineup, 99, 3, -1)?.id)
        assertEquals("wraps when nothing higher", 10L, Lineups.neighbor(lineup, 99, 50, +1)?.id)
    }

    @Test
    fun neighbor_emptyAndSingle() {
        assertNull(Lineups.neighbor(emptyList(), 1, 1, +1))
        assertEquals(10L, Lineups.neighbor(listOf(channel(10, 1)), 10, 1, +1)?.id)
    }

    @Test
    fun appendDigit_dropsLeadingZerosAndCaps() {
        assertEquals("0", Lineups.appendDigit(null, 0))
        assertEquals("7", Lineups.appendDigit("0", 7))
        assertEquals("23456", Lineups.appendDigit("12345", 6))
    }

    @Test
    fun pin_hashAndVerify() {
        val stored = ParentalPin.hash("4321")
        assertTrue(ParentalPin.verify("4321", stored))
        assertFalse(ParentalPin.verify("1234", stored))
        assertFalse("raw PIN never stored", stored.contains("4321"))
        assertFalse(ParentalPin.isValidPin("12a4"))
    }

    @Test
    fun urlValidation_acceptsOnlyHttpAndHttps() {
        assertTrue(SettingsViewModel.isHttpUrl("https://example.org/list.m3u"))
        assertTrue(SettingsViewModel.isHttpUrl("http://192.168.1.10:8080/playlist.m3u8"))
        assertFalse(SettingsViewModel.isHttpUrl("file:///sdcard/x.m3u"))
        assertFalse(SettingsViewModel.isHttpUrl("javascript:alert(1)"))
        assertFalse(SettingsViewModel.isHttpUrl("https://"))
        assertFalse(SettingsViewModel.isHttpUrl("https://exa mple.org"))
    }

    @Test
    fun homeCategories_curatedDisplayOrderGeneralLast() {
        val ordered = HomeViewModel.orderCategories(
            listOf(Facet("series", 300), Facet("news", 900), Facet("shop", 70), Facet("general", 2700)),
        )
        assertEquals(listOf("news", "series", "shop", "general"), ordered.map { it.id })
    }

    @Test
    fun preferredCountryComesFirst() {
        val ordered = HomeViewModel.preferFirst(listOf(Facet("US", 900), Facet("BD", 27)), "bd")
        assertEquals("BD", ordered.first().id)
    }
}
