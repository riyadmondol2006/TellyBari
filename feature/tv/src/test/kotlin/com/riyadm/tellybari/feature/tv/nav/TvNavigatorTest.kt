package com.riyadm.tellybari.feature.tv.nav

import com.riyadm.tellybari.core.model.ChannelFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The open screens survive an activity re-creation (a language change made in Settings keeps the viewer there). */
class TvNavigatorTest {
    @Test
    fun everyRouteSurvivesSavingAndRestoring() {
        val routes = listOf(
            TvRoute.Home,
            TvRoute.Guide,
            TvRoute.Settings,
            TvRoute.Search,
            TvRoute.Browse(ChannelFilter.All),
            TvRoute.Browse(ChannelFilter.Recent),
            TvRoute.Browse(ChannelFilter.Favorites(7)),
            TvRoute.Browse(ChannelFilter.Category("news")),
            TvRoute.Browse(ChannelFilter.Country("BD")),
            TvRoute.Browse(ChannelFilter.Language("ben")),
            TvRoute.Browse(ChannelFilter.Category("a:b|c")),
        )
        for (r in routes) assertEquals(r, decodeRoute(encodeRoute(r)))
    }

    @Test
    fun unknownSavedValues_areDropped() {
        assertNull(decodeRoute("nonsense"))
        assertNull(decodeRoute("browse|fav:notanumber"))
    }

    /** D42: turning "Channel categories" off takes open category lists off the stack; everything else stays. */
    @Test
    fun removeWhere_takesOnlyMatchingScreensAway_andReportsThem() {
        val nav = TvNavigator()
        val removed = mutableListOf<TvRoute>()
        nav.onRemoved = { removed += it }
        nav.push(TvRoute.Home)
        nav.push(TvRoute.Browse(ChannelFilter.Category("news")))
        nav.push(TvRoute.Settings)
        nav.removeWhere { it is TvRoute.Browse && it.filter is ChannelFilter.Category }
        assertEquals(listOf(TvRoute.Home, TvRoute.Settings), nav.routes.toList())
        assertEquals(listOf<TvRoute>(TvRoute.Browse(ChannelFilter.Category("news"))), removed)
        nav.pop()
        assertEquals(TvRoute.Home, nav.top)
    }
}
