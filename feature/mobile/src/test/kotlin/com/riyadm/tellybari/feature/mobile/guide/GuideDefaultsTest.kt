package com.riyadm.tellybari.feature.mobile.guide

import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.Program
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class GuideDefaultsTest {
    private val news = ChannelFilter.Category("news")

    @Test
    fun initialFilter_prefersFavoritesThenRecentThenTheLiveTvList() {
        assertEquals(ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID), GuideDefaults.initialFilter(true, true, news))
        assertEquals(ChannelFilter.Recent, GuideDefaults.initialFilter(false, true, news))
        assertEquals(news, GuideDefaults.initialFilter(false, false, news))
        assertEquals(ChannelFilter.All, GuideDefaults.initialFilter(false, false, ChannelFilter.All))
    }

    @Test
    fun initialFilter_keepsAFavoriteGroupAlreadyChosenOnLiveTv() {
        assertEquals(ChannelFilter.Favorites(5), GuideDefaults.initialFilter(true, false, ChannelFilter.Favorites(5)))
    }

    @Test
    fun agendaIsDefault_inSimpleModeAndWithLargeText() {
        assertEquals(GuideLayout.GRID, GuideDefaults.defaultLayout(simpleMode = false, textScale = 1.0f))
        assertEquals(GuideLayout.GRID, GuideDefaults.defaultLayout(simpleMode = false, textScale = 1.29f))
        assertEquals(GuideLayout.AGENDA, GuideDefaults.defaultLayout(simpleMode = false, textScale = 1.3f))
        assertEquals(GuideLayout.AGENDA, GuideDefaults.defaultLayout(simpleMode = false, textScale = 2.0f))
        assertEquals(GuideLayout.AGENDA, GuideDefaults.defaultLayout(simpleMode = true, textScale = 1.0f))
    }

    private val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    private fun at(h: Int, m: Int = 0, day: Int = 7) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun dayBounds_areLocalMidnights() {
        val now = at(10, 44)
        assertEquals(at(0) to at(0, day = 8), GuideMath.dayBounds(0, now, zone))
        assertEquals(at(0, day = 9) to at(0, day = 10), GuideMath.dayBounds(2, now, zone))
    }

    private fun p(id: Long, from: Long, to: Long) = Program(id = id, channelId = 1, title = "P$id", startMillis = from, endMillis = to)

    @Test
    fun agendaFocus_isTheProgramOnAirElseTheNextElseTheLast() {
        val list = listOf(p(1, at(8), at(9)), p(2, at(9), at(10)), p(3, at(10), at(11)), p(4, at(12), at(13)))
        assertEquals(2, GuideMath.agendaFocusIndex(list, at(10, 30)))
        // Gap between 11:00 and 12:00: the next program.
        assertEquals(3, GuideMath.agendaFocusIndex(list, at(11, 30)))
        // After the last one (a past day): the last.
        assertEquals(3, GuideMath.agendaFocusIndex(list, at(14)))
        assertEquals(-1, GuideMath.agendaFocusIndex(emptyList(), at(14)))
    }
}
