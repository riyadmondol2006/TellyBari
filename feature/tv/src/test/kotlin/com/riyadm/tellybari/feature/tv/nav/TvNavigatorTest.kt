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
}
