package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.channels.FirstLaunch
import com.riyadm.tellybari.core.data.channels.StreamHealthPolicy
import com.riyadm.tellybari.core.data.db.ChannelLanguageEntity
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel as UpdateChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChannelRepositoryTest {
    private val env = TestEnv()

    private val entries = listOf(
        E("SomoyTV.bd@SD", "Somoy TV (720p)", "https://s.example/somoy.m3u8", "News"),
        E("Ekattor.bd@SD", "একাত্তর টিভি (1080p)", "https://s.example/ekattor.m3u8", "News;General"),
        E("TeleQuebec.ca@SD", "Télé-Québec (720p)", "https://s.example/tq.m3u8", "Education"),
        E("CNN.us@SD", "CNN (1080p)", "https://s.example/cnn.m3u8", "News"),
        E("CartoonNet.us@SD", "Cartoon Network (480p) [Geo-blocked]", "http://s.example/cn.m3u8", "Animation;Kids"),
        E("AlJazeera.qa@English", "Al Jazeera English (1080p)", "https://s.example/aje.m3u8", "News"),
        E("AlJazeera.qa@EnglishHD", "Al Jazeera English HD (576p)", "http://s.example/aje-hd.m3u8", "News"),
        E("Music.us@SD", "Music Hits [Not 24/7]", "https://s.example/music.m3u8", "Music"),
        E("News24.bd@SD", "News 24", "https://s.example/news24.m3u8", "News"),
    )

    @Before
    fun setUp() = runBlocking {
        env.server.enqueue(ok(m3u(entries)))
        // Fails here, with the reason, when the machine is too busy to answer in time, not later as an "empty list".
        val imported = env.playlists.refresh()
        assertTrue("could not import the test playlist: $imported", imported is RefreshResult.Updated)
    }

    @After
    fun tearDown() = env.close()

    private suspend fun id(key: String) = env.channels.getChannelByKey(key)!!.id

    private suspend fun lineup(filter: ChannelFilter = ChannelFilter.All, sort: SortMode = SortMode.NUMBER) =
        env.channels.observeLineup(filter, sort).first().map { it.key }

    private suspend fun search(q: String, filter: ChannelFilter = ChannelFilter.All) = env.channels.search(q, filter).first().map { it.key }

    @Test
    fun lineupFiltersAndSorts() = runBlocking {
        assertEquals(8, lineup().size)
        assertEquals(listOf("somoytv.bd", "ekattor.bd", "news24.bd"), lineup(ChannelFilter.Country("BD")))
        assertEquals(listOf("somoytv.bd", "ekattor.bd", "cnn.us", "aljazeera.qa@english", "news24.bd"), lineup(ChannelFilter.Category("news")))
        assertEquals(listOf("cartoonnet.us"), lineup(ChannelFilter.Category("kids")))
        assertEquals(
            listOf("aljazeera.qa@english", "cartoonnet.us", "cnn.us", "music.us", "news24.bd", "somoytv.bd", "telequebec.ca", "ekattor.bd"),
            lineup(sort = SortMode.NAME),
        )
        assertEquals(lineup(sort = SortMode.NUMBER), lineup(sort = SortMode.PLAYLIST))

        // Languages filter uses the join table.
        env.db.languageDao().insertAll(listOf(ChannelLanguageEntity(id("somoytv.bd"), "ben")))
        assertEquals(listOf("somoytv.bd"), lineup(ChannelFilter.Language("ben")))
    }

    @Test
    fun hiddenAndBlockedAreExcludedAndListedSeparately() = runBlocking {
        env.channels.setHidden(id("cnn.us"), true)
        env.channels.setBlocked(id("music.us"), true)
        val keys = lineup()
        assertFalse("cnn.us" in keys)
        assertFalse("music.us" in keys)
        assertEquals(listOf("cnn.us"), env.channels.observeHiddenChannels().first().map { it.key })
        assertEquals(listOf("music.us"), env.channels.observeBlockedChannels().first().map { it.key })
        assertFalse("cnn.us" in search("cnn"))
        assertEquals(8, env.channels.count())
        env.channels.setHidden(id("cnn.us"), false)
        assertTrue("cnn.us" in lineup())
        // The pref row disappears once it carries no choice.
        assertNull(env.db.prefsDao().get("cnn.us"))
    }

    @Test
    fun favoritesAndRecentLineups() = runBlocking {
        env.favorites.toggleFavorite(id("news24.bd"))
        env.favorites.toggleFavorite(id("cnn.us"))
        assertEquals(listOf("news24.bd", "cnn.us"), lineup(ChannelFilter.Favorites(), SortMode.PLAYLIST))
        assertEquals(listOf("cnn.us", "news24.bd"), lineup(ChannelFilter.Favorites(), SortMode.NUMBER))
        assertTrue(env.channels.getChannelByKey("cnn.us")!!.isFavorite)

        env.history.recordWatched(id("somoytv.bd"))
        env.clock.advance(1000)
        env.history.recordWatched(id("cnn.us"))
        assertEquals(listOf("cnn.us", "somoytv.bd"), lineup(ChannelFilter.Recent, SortMode.PLAYLIST))
    }

    @Test
    fun facetsCountVisibleChannels() = runBlocking {
        val categories = env.channels.observeCategories().first()
        assertEquals(Facet("news", 5), categories.first())
        assertTrue(Facet("kids", 1) in categories)
        val countries = env.channels.observeCountries().first()
        assertEquals(Facet("BD", 3), countries.first())
        assertEquals(Facet("US", 3), countries[1])
        env.channels.setHidden(id("news24.bd"), true)
        assertEquals(Facet("BD", 2), env.channels.observeCountries().first().first { it.id == "BD" })
    }

    @Test
    fun facetsLeaveOutTheChannelsTheirListsLeaveOut() = runBlocking {
        // TV review 5, L6: "News 1105 channels" opened a list of 1103 — the lists hide channels that do not work right now
        // (Simple Mode, or "hide unavailable"), the counts did not.
        val aje = id("aljazeera.qa@english")
        env.db.channelDao().setUnavailableUntil(aje, env.clock.now + 60 * 60_000L)
        assertEquals(Facet("news", 5), env.channels.observeCategories().first().first { it.id == "news" })
        val qaBefore = env.channels.observeCountries().first().first { it.id == "QA" }.count

        env.settings.update { it.copy(hideUnavailableChannels = true) }
        val news = env.channels.observeCategories().first().first { it.id == "news" }
        assertEquals(Facet("news", 4), news)
        assertEquals(news.count, lineup(ChannelFilter.Category("news")).size)
        val qaAfter = env.channels.observeCountries().first().firstOrNull { it.id == "QA" }?.count ?: 0
        assertEquals(qaBefore - 1, qaAfter)
        assertEquals(qaAfter, lineup(ChannelFilter.Country("QA")).size)
        assertEquals(
            lineup(ChannelFilter.Language("en")).size,
            env.channels.observeLanguages().first().firstOrNull { it.id == "en" }?.count ?: 0,
        )
    }

    @Test
    fun searchMatchingAndRanking() = runBlocking {
        // Number first, then exact name, prefix, word prefix, contains.
        val somoyNumber = env.channels.getChannelByKey("somoytv.bd")!!.number
        assertEquals("somoytv.bd", search(somoyNumber.toString()).first())
        assertEquals(listOf("cnn.us"), search("CNN"))
        assertEquals(listOf("news24.bd", "somoytv.bd", "ekattor.bd", "cnn.us", "aljazeera.qa@english"), search("news"))
        // Accent-insensitive.
        assertEquals(listOf("telequebec.ca"), search("tele quebec"))
        assertEquals(listOf("telequebec.ca"), search("Québec"))
        // Bengali stays searchable.
        assertEquals(listOf("ekattor.bd"), search("একাত্তর"))
        // Country names (English and Bengali), tvg-id and category are searchable.
        assertEquals(setOf("somoytv.bd", "ekattor.bd", "news24.bd"), search("bangladesh").toSet())
        assertEquals(setOf("somoytv.bd", "ekattor.bd", "news24.bd"), search("বাংলাদেশ").toSet())
        assertEquals(listOf("aljazeera.qa@english"), search("aljazeera.qa"))
        assertEquals(listOf("cartoonnet.us"), search("kids"))
        // Word prefix, and contains inside a word.
        assertEquals(listOf("cartoonnet.us"), search("network"))
        assertEquals(listOf("music.us"), search("usic"))
        // Multi-token, any order.
        assertEquals(listOf("aljazeera.qa@english"), search("english al"))
        // Filters apply to search too; LIKE wildcards in queries are literal.
        assertEquals(listOf("cnn.us"), search("news", ChannelFilter.Country("US")))
        assertEquals(emptyList<String>(), search("%"))
        assertEquals(emptyList<String>(), search("_"))
        assertEquals(emptyList<String>(), search("   "))
    }

    @Test
    fun customNumbers() = runBlocking {
        val cnn = id("cnn.us")
        val somoy = env.channels.getChannelByKey("somoytv.bd")!!
        assertFalse("taken by another channel", env.channels.setCustomNumber(cnn, somoy.number))
        assertFalse(env.channels.setCustomNumber(cnn, 0))
        assertTrue(env.channels.setCustomNumber(cnn, 500))
        assertEquals("cnn.us", env.channels.getChannelByNumber(500)!!.key)
        assertFalse(env.channels.setCustomNumber(somoy.id, 500))
        assertEquals("cnn.us", lineup().last())
        assertTrue(env.channels.setCustomNumber(cnn, null))
        assertNull(env.channels.getChannelByNumber(500))
    }

    @Test
    fun lineupReturnsWhenTemporaryUnavailabilityExpires() = runBlocking {
        // No fixed re-query timer any more: the lineup re-evaluates exactly when a stored unavailability ends.
        val aje = id("aljazeera.qa@english")
        env.settings.update { it.copy(hideUnavailableChannels = true) }
        env.db.channelDao().setUnavailableUntil(aje, env.clock.now + 1_500)
        val updates = UpdateChannel<List<Channel>>(UpdateChannel.UNLIMITED)
        val job = launch(Dispatchers.IO) {
            env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).collect { updates.send(it) }
        }
        try {
            assertFalse(withTimeout(5_000) { updates.receive() }.any { it.id == aje })
            env.clock.advance(2_000)
            // The expiry wait is real time (end - now + 1 s slack), so the next list arrives after ~2.5 s.
            val next = withTimeout(10_000) { updates.receive() }
            assertTrue(next.any { it.id == aje })
            assertFalse(next.first { it.id == aje }.isTemporarilyUnavailable)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun streamOrderingAndTemporaryUnavailability() = runBlocking {
        val aje = id("aljazeera.qa@english")
        val (primary, alternative) = env.channels.getStreams(aje)
        assertEquals("https://s.example/aje.m3u8", primary.url)

        // NO_NETWORK never counts.
        env.health.reportFailure(primary.id, FailureKind.NO_NETWORK)
        assertEquals(0, env.channels.getStreams(aje).first { it.id == primary.id }.consecutiveFailures)

        env.health.reportFailure(primary.id, FailureKind.TIMEOUT)
        assertEquals(listOf(alternative.id, primary.id), env.channels.getStreams(aje).map { it.id })
        assertFalse(env.channels.getChannel(aje)!!.isTemporarilyUnavailable)

        env.health.reportFailure(alternative.id, FailureKind.FORBIDDEN)
        assertTrue(env.channels.getChannel(aje)!!.isTemporarilyUnavailable)
        assertEquals(8, lineup().size)
        env.settings.update { it.copy(hideUnavailableChannels = true) }
        assertFalse("aljazeera.qa@english" in lineup())

        // TIMEOUT expires after 30 min: the channel is back (FORBIDDEN alone would last 6 h).
        env.clock.advance(31 * 60_000L)
        assertFalse(env.channels.getChannel(aje)!!.isTemporarilyUnavailable)
        assertTrue("aljazeera.qa@english" in lineup())

        // A success puts that stream first and clears unavailability; nothing was deleted.
        env.health.reportSuccess(primary.id)
        val ordered = env.channels.getStreams(aje)
        assertEquals(primary.id, ordered.first().id)
        assertEquals(0, ordered.first().consecutiveFailures)
        assertEquals(FailureKind.FORBIDDEN, ordered[1].lastFailureKind)
        assertEquals(2, ordered.size)
    }

    @Test
    fun failureWindows() {
        assertEquals(6 * 3_600_000L, StreamHealthPolicy.failureWindowMillis(FailureKind.FORBIDDEN))
        assertEquals(6 * 3_600_000L, StreamHealthPolicy.failureWindowMillis(FailureKind.NOT_FOUND))
        assertEquals(30 * 60_000L, StreamHealthPolicy.failureWindowMillis(FailureKind.TIMEOUT))
        assertEquals(30 * 60_000L, StreamHealthPolicy.failureWindowMillis(FailureKind.SERVER_ERROR))
        assertEquals(0L, StreamHealthPolicy.failureWindowMillis(FailureKind.NO_NETWORK))
    }

    @Test
    fun firstLaunchCandidatesPreferCuratedThenCountryAndSkipBadOnes() = runBlocking {
        env.deviceCountry = "BD"
        val keys = env.channels.firstLaunchCandidates(limit = 8).map { it.key }
        // Curated Al Jazeera English first; then Bangladeshi news/general channels ranked by https + declared
        // quality (Somoy 720p and Ekattor 1080p score the same; ties go by channel number), News 24 declares none.
        assertEquals("aljazeera.qa@english", keys.first())
        assertEquals(listOf("somoytv.bd", "ekattor.bd", "news24.bd"), keys.drop(1))
        assertTrue(FirstLaunch.CURATED_KEYS.contains("aljazeera.qa@english"))

        // Preferred country (settings) beats the device country.
        env.settings.update { it.copy(preferredCountry = "US") }
        assertEquals(listOf("aljazeera.qa@english", "cnn.us"), env.channels.firstLaunchCandidates().map { it.key })

        // A recently proven stream wins; a channel whose streams all failed is excluded.
        val news24 = id("news24.bd")
        env.health.reportSuccess(env.channels.getStreams(news24).first().id)
        val aje = id("aljazeera.qa@english")
        env.channels.getStreams(aje).forEach { env.health.reportFailure(it.id, FailureKind.NOT_FOUND) }
        val after = env.channels.firstLaunchCandidates().map { it.key }
        assertEquals("news24.bd", after.first())
        assertFalse("aljazeera.qa@english" in after)

        // Hidden/blocked channels are never auto-played.
        env.channels.setBlocked(news24, true)
        assertFalse("news24.bd" in env.channels.firstLaunchCandidates().map { it.key })
    }
}
