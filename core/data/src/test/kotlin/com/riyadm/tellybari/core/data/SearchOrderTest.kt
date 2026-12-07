package com.riyadm.tellybari.core.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TV review 3 (L6): "news" listed "News 12+" before lower-numbered channels with "News" in their name. A query that
 * begins the name or any word of it now ranks alike, and such channels are listed by channel number.
 */
@RunWith(RobolectricTestRunner::class)
class SearchOrderTest {
    private val env = TestEnv()

    // Playlist order gives the numbers: ABC News is numbered before News 12+.
    private val entries = listOf(
        E("ABCNews.us@SD", "ABC News", "https://s.example/abc.m3u8", "News"),
        E("Weather.us@SD", "Weather Now", "https://s.example/weather.m3u8", "News"),
        E("SkyNews.uk@SD", "Sky News", "https://s.example/sky.m3u8", "News"),
        E("News12.us@SD", "News 12+", "https://s.example/n12.m3u8", "News"),
        E("Newsmax.us@SD", "Newsmax", "https://s.example/newsmax.m3u8", "News"),
    )

    @Before
    fun setUp() = runBlocking {
        env.server.enqueue(ok(m3u(entries)))
        env.playlists.refresh()
        Unit
    }

    @After
    fun tearDown() = env.close()

    private suspend fun search(q: String) = env.channels.search(q).first().map { it.name }

    @Test
    fun nameMatchesAreListedByNumber_beforeCategoryOnlyMatches() = runBlocking {
        val numbers = entries.map { e -> env.channels.search(e.name).first().first().number }
        assertEquals("playlist order numbers them", numbers.sorted(), numbers)
        assertEquals(
            // "Weather Now" only matches through its News category, so it comes after every name match.
            listOf("ABC News", "Sky News", "News 12+", "Newsmax", "Weather Now"),
            search("news"),
        )
    }

    @Test
    fun anExactNameStillComesFirst() = runBlocking {
        assertEquals("Sky News", search("sky news").first())
        assertEquals("Newsmax", search("newsmax").first())
    }
}
