package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.db.EpgSourceEntity
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.playlist.PlaylistConfig
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SortMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistRefreshTest {
    private var env = TestEnv()

    @After
    fun tearDown() = env.close()

    private val base = listOf(
        E("ArirangTV.kr@SD", "Arirang TV (1080p)", "https://s.example/arirang-sd.m3u8", "General;News"),
        E("BBCNews.uk@Africa", "BBC News Africa (720p)", "https://s.example/bbc-africa.mpd", "News"),
        E("ArirangTV.kr@HD", "Arirang TV HD (720p)", "https://s.example/arirang-hd.m3u8", "General;News"),
        E("SomoyTV.bd@SD", "সময় টিভি (576p) [Geo-blocked]", "http://s.example/somoy.m3u8", "News"),
        E("Cartoon.us@SD", "Cartoon (480p) [Not 24/7]", "https://s.example/cartoon.m3u8", "Animation;Kids"),
        E(null, "Mystery Channel", "https://s.example/mystery.m3u8", "Undefined"),
        E("Bad.us@SD", "Bad Scheme", "rtmp://s.example/live"),
    )

    private fun playlistOf(entries: List<E>) = m3u(entries, epgUrl = "https://epg.example/guide.xml.gz")

    /** Two lists with the same address of the same channel share one stored stream. */
    @Test
    fun removingAListKeepsWhatAnotherOneAlsoHas() = runBlocking {
        val shared = playlistOf(base)
        env.server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest) = when {
                request.headers["If-None-Match"] == "\"v1\"" -> status(304)
                else -> ok(shared, etag = "\"v1\"")
            }
        }
        env.playlists.refresh()
        val before = env.db.channelDao().countInPlaylist()
        val copy = env.playlists.addSource("Copy", env.url("/copy.m3u")).getOrThrow()
        awaitCondition { env.db.sourceDao().playlist(copy.id)?.channelCount == 5 }
        env.playlists.refresh()
        env.playlists.removeSource(copy.id)
        awaitCondition { env.db.channelDao().countInPlaylist() == before }
        val arirang = env.channels.getChannelByKey("arirangtv.kr")!!
        assertEquals(2, env.channels.getStreams(arirang.id).size)
    }

    /** The other list was found unchanged by a refresh that was running: it must not go on counting as complete. */
    @Test
    fun removingAListDuringARefreshStillKeepsWhatAnotherOneHas() = runBlocking {
        val shared = playlistOf(base)
        var whenBuiltInIsAsked: suspend () -> Unit = {}
        env.server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): mockwebserver3.MockResponse {
                if (request.url.encodedPath == "/index.m3u") runBlocking { whenBuiltInIsAsked() }
                return ok(shared)
            }
        }
        env.playlists.refresh()
        val copy = env.playlists.addSource("Copy", env.url("/copy.m3u")).getOrThrow()
        awaitCondition { env.db.sourceDao().playlist(copy.id)?.channelCount == 5 }
        env.playlists.refresh()
        whenBuiltInIsAsked = {
            whenBuiltInIsAsked = {}
            env.playlists.removeSource(copy.id)
        }
        env.playlists.refresh()
        val arirang = env.channels.getChannelByKey("arirangtv.kr")!!
        awaitCondition { env.channels.getStreams(arirang.id).size == 2 && env.db.channelDao().countInPlaylist() == 5 }
    }

    /** An update of the app with new import rules must not wait for the file to change. */
    @Test
    fun aListImportedByAnOlderVersionIsImportedOnceMore() = runBlocking {
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.refresh()
        env.db.metaDao().put(com.riyadm.tellybari.core.data.db.MetaEntity("import.rules.1", "0"))
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        assertEquals(RefreshResult.Updated(5), env.playlists.refresh())
        env.server.takeRequest()
        assertNull("asked for the whole file", env.server.takeRequest().headers["If-None-Match"])
        env.server.enqueue(status(304))
        assertEquals(RefreshResult.NotModified, env.playlists.refresh())
    }

    @Test
    fun firstImportStoresChannelsNumbersStreamsAndGuideSources() = runBlocking {
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        val result = env.playlists.refresh()
        assertEquals(RefreshResult.Updated(5), result)
        assertTrue(env.playlists.refreshState.value is RefreshState.Done)

        val lineup = env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first()
        assertEquals(listOf("arirangtv.kr", "bbcnews.uk@africa", "somoytv.bd", "cartoon.us", "name:mystery channel|"), lineup.map { it.key })
        assertEquals(listOf(1, 2, 3, 4, 5), lineup.map { it.number })

        val arirang = lineup[0]
        assertEquals("Arirang TV", arirang.name)
        assertEquals(2, arirang.streamCount)
        assertEquals("KR", arirang.countryCode)
        // The built-in list's categories are curated (D42): "General;News" folds to News.
        assertEquals(listOf("news"), arirang.categories)
        assertEquals("1080p", arirang.qualityLabel)
        val somoy = lineup[2]
        assertEquals("সময় টিভি", somoy.name)
        assertTrue(somoy.isGeoBlocked)
        assertTrue(lineup[3].isNot24x7)
        val mystery = lineup[4]
        assertEquals(listOf("general"), mystery.categories)
        assertNull(mystery.countryCode)

        val streams = env.channels.getStreams(arirang.id)
        assertEquals(listOf("https://s.example/arirang-sd.m3u8", "https://s.example/arirang-hd.m3u8"), streams.map { it.url })

        val epgSources = env.epg.observeSources().first()
        assertEquals(listOf("https://epg.example/guide.xml.gz"), epgSources.map { it.url })
        assertTrue(epgSources.single().fromPlaylist)

        val source = env.playlists.observeSources().first().single { it.id == PlaylistSource.DEFAULT_ID }
        assertEquals(5, source.channelCount)
        assertEquals(env.clock.now, source.lastSuccessAt)
    }

    @Test
    fun notModifiedPathSendsValidatorsAndKeepsData() = runBlocking {
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.refresh()
        env.server.takeRequest()
        env.server.enqueue(status(304))
        assertEquals(RefreshResult.NotModified, env.playlists.refresh())
        val second = env.server.takeRequest()
        assertEquals("\"v1\"", second.headers["If-None-Match"])
        assertEquals(5, env.channels.count())

        // Same bytes without validators support: detected by content hash, no re-merge.
        env.server.enqueue(ok(playlistOf(base)))
        assertEquals(RefreshResult.NotModified, env.playlists.refresh())

        // force skips the validators.
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.refresh(force = true)
        env.server.takeRequest()
        assertNull(env.server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun badDownloadsKeepTheOldData() = runBlocking {
        env.close()
        env = TestEnv(playlistConfig = PlaylistConfig(download = DownloadLimits(maxBytes = 64 * 1024)))
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.refresh()
        val before = env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first()

        // Oversized (declared Content-Length).
        env.server.enqueue(ok("#EXTM3U\n" + "#".repeat(100 * 1024)))
        assertEquals(RefreshFailure.TOO_LARGE, (env.playlists.refresh(force = true) as RefreshResult.Failed).reason)
        // Oversized gzip bomb: small on the wire, huge when inflated.
        env.server.enqueue(okBytes(gzip(ByteArray(10 * 1024 * 1024) { '#'.code.toByte() })))
        assertEquals(RefreshFailure.TOO_LARGE, (env.playlists.refresh(force = true) as RefreshResult.Failed).reason)
        // Not a playlist at all.
        env.server.enqueue(ok("<html><body>Rate limited</body></html>"))
        assertEquals(RefreshFailure.INVALID_CONTENT, (env.playlists.refresh(force = true) as RefreshResult.Failed).reason)
        // Empty body.
        env.server.enqueue(ok(""))
        assertEquals(RefreshFailure.INVALID_CONTENT, (env.playlists.refresh(force = true) as RefreshResult.Failed).reason)
        // Server error.
        env.server.enqueue(status(503))
        assertEquals(RefreshFailure.HTTP_ERROR, (env.playlists.refresh(force = true) as RefreshResult.Failed).reason)

        val after = env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first()
        assertEquals(before, after)
        assertEquals("HTTP_ERROR", env.db.sourceDao().playlist(PlaylistSource.DEFAULT_ID)!!.lastError)
    }

    @Test
    fun drasticDropIsRejected() = runBlocking {
        val many = (1..100).map { E("Ch$it.us@SD", "Channel $it", "https://s.example/$it.m3u8") }
        env.server.enqueue(ok(m3u(many)))
        assertEquals(RefreshResult.Updated(100), env.playlists.refresh())
        env.server.enqueue(ok(m3u(many.take(30))))
        val result = env.playlists.refresh(force = true) as RefreshResult.Failed
        assertEquals(RefreshFailure.INVALID_CONTENT, result.reason)
        assertEquals(100, env.db.channelDao().countInPlaylist())
        // A moderate shrink is accepted.
        env.server.enqueue(ok(m3u(many.take(80))))
        assertEquals(RefreshResult.Updated(80), env.playlists.refresh(force = true))
    }

    @Test
    fun refreshPreservesUserDataAndChannelsLeavingAndReturning() = runBlocking {
        env.server.enqueue(ok(playlistOf(base)))
        env.playlists.refresh()
        val arirang = env.channels.getChannelByKey("arirangtv.kr")!!
        val bbc = env.channels.getChannelByKey("bbcnews.uk@africa")!!
        val cartoon = env.channels.getChannelByKey("cartoon.us")!!
        val somoy = env.channels.getChannelByKey("somoytv.bd")!!
        assertTrue(env.favorites.toggleFavorite(bbc.id))
        env.channels.setHidden(cartoon.id, true)
        assertTrue(env.channels.setCustomNumber(arirang.id, 42))

        // Refresh 2: BBC (favorite) and Somoy (unreferenced) disappear, a new channel appears first.
        val second = listOf(E("New.fr@SD", "Nouvelle Télé", "https://s.example/new.m3u8")) +
            base.filter { it.tvgId != "BBCNews.uk@Africa" && it.tvgId != "SomoyTV.bd@SD" }
        env.clock.advance(HOUR)
        env.server.enqueue(ok(playlistOf(second)))
        assertTrue(env.playlists.refresh() is RefreshResult.Updated)

        val bbcAfter = env.channels.getChannel(bbc.id)!!
        assertFalse(bbcAfter.isInPlaylist)
        assertTrue(bbcAfter.isFavorite)
        assertEquals(listOf(bbc.id), env.favorites.observeFavorites().first().map { it.id })
        assertFalse(env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first().any { it.id == bbc.id })
        assertTrue(env.channels.observeLineup(ChannelFilter.Favorites(), SortMode.NUMBER).first().any { it.id == bbc.id })
        assertEquals(42, env.channels.getChannel(arirang.id)!!.number)
        assertTrue(env.channels.getChannel(cartoon.id)!!.isHidden)
        val newChannel = env.channels.getChannelByKey("new.fr")!!
        // New automatic numbers continue after the highest automatic number (5); custom 42 is only skipped.
        assertEquals(6, newChannel.number)

        // 31 days later: the unreferenced Somoy row is purged, the favorite BBC row is kept.
        env.clock.advance(31 * DAY)
        env.server.enqueue(ok(playlistOf(second)))
        env.playlists.refresh(force = true)
        assertNull(env.channels.getChannelByKey("somoytv.bd"))
        assertNotNull(env.channels.getChannel(bbc.id))

        // Both come back: BBC keeps its row id and number, Somoy gets its old number back.
        env.server.enqueue(ok(playlistOf(base + second)))
        env.playlists.refresh(force = true)
        val bbcBack = env.channels.getChannel(bbc.id)!!
        assertTrue(bbcBack.isInPlaylist)
        assertEquals(bbc.number, bbcBack.number)
        assertEquals(somoy.number, env.channels.getChannelByKey("somoytv.bd")!!.number)
        // Clearing the custom number restores the automatic one.
        assertTrue(env.channels.setCustomNumber(arirang.id, null))
        assertEquals(1, env.channels.getChannel(arirang.id)!!.number)
    }

    @Test
    fun streamHealthSurvivesRefreshAndChangedUrlsAreReplaced() = runBlocking {
        env.server.enqueue(ok(playlistOf(base)))
        env.playlists.refresh()
        val arirang = env.channels.getChannelByKey("arirangtv.kr")!!
        val sd = env.channels.getStreams(arirang.id).first()
        env.health.reportSuccess(sd.id)

        val changed = base.map {
            if (it.tvgId == "ArirangTV.kr@HD") it.copy(url = "https://s.example/arirang-hd-v2.m3u8") else it
        }
        env.server.enqueue(ok(playlistOf(changed)))
        env.playlists.refresh()
        val streams = env.channels.getStreams(arirang.id)
        assertEquals(listOf(sd.id, streams[1].id), streams.map { it.id })
        assertEquals(env.clock.now, streams[0].lastSuccessAt)
        assertEquals("https://s.example/arirang-hd-v2.m3u8", streams[1].url)
        assertEquals(2, streams.size)
    }

    @Test
    fun gzipBodyIsDetectedByMagicBytes() = runBlocking {
        env.server.enqueue(okBytes(gzip(playlistOf(base).toByteArray())))
        assertEquals(RefreshResult.Updated(5), env.playlists.refresh())
    }

    @Test
    fun redirectsAreFollowedButBounded() = runBlocking {
        env.server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/moved.m3u").build())
        env.server.enqueue(ok(playlistOf(base)))
        assertEquals(RefreshResult.Updated(5), env.playlists.refresh())

        repeat(7) { env.server.enqueue(MockResponse.Builder().code(301).addHeader("Location", "/loop$it").build()) }
        val failed = env.playlists.refresh(force = true) as RefreshResult.Failed
        assertEquals(RefreshFailure.HTTP_ERROR, failed.reason)
        assertEquals("too many redirects", failed.detail)
    }

    @Test
    fun offlineFailureIsReportedAsNoNetwork() = runBlocking {
        env.online = false
        env.server.close()
        val failed = env.playlists.refresh() as RefreshResult.Failed
        assertEquals(RefreshFailure.NO_NETWORK, failed.reason)
    }

    @Test
    fun userPlaylistsShareTheNumberingSpaceAndCanBeRemoved() = runBlocking {
        env.server.enqueue(ok(playlistOf(base)))
        env.playlists.refresh()
        assertTrue(env.playlists.addSource("Mine", "ftp://nope.example/x.m3u").isFailure)
        // The add triggers a background refresh of all enabled sources: built-in (304) then the new one.
        env.server.enqueue(status(304))
        env.server.enqueue(ok(m3u(listOf(E(null, "My Local", "https://mine.example/1.m3u8"), E("ArirangTV.kr@SD", "Arirang", "https://mine.example/ar.m3u8")))))
        val added = env.playlists.addSource("Mine", env.url("/mine.m3u")).getOrThrow()
        awaitCondition { env.channels.getChannelByKey("name:my local|") != null }
        val local = env.channels.getChannelByKey("name:my local|")!!
        assertEquals(6, local.number)
        assertEquals(added.id, local.sourceId)
        // Shared channel: built-in keeps the metadata, the user's URL is an extra stream.
        val arirang = env.channels.getChannelByKey("arirangtv.kr")!!
        assertEquals(PlaylistSource.DEFAULT_ID, arirang.sourceId)
        assertEquals(3, arirang.streamCount)

        env.playlists.removeSource(added.id)
        assertFalse(env.channels.getChannel(local.id)!!.isInPlaylist)
        assertEquals(2, env.channels.getChannelByKey("arirangtv.kr")!!.streamCount)
        // The built-in playlist cannot be removed.
        env.playlists.removeSource(PlaylistSource.DEFAULT_ID)
        assertNotNull(env.db.sourceDao().playlist(PlaylistSource.DEFAULT_ID))
    }

    @Test
    fun disablingASourceTakesItsChannelsOutOfTheLineup() = runBlocking {
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.refresh()
        env.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, false)
        assertEquals(0, env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first().size)
        assertEquals(5, env.channels.count())
        env.server.takeRequest()
        // Re-enabling performs a full import (validators were dropped), so channels come back.
        env.server.enqueue(ok(playlistOf(base), etag = "\"v1\""))
        env.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, true)
        awaitCondition { env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first().size == 5 }
        assertNull(env.server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun languageEnrichmentAddsLanguagesWithoutTouchingAnythingElse() = runBlocking {
        env.close()
        env = TestEnv(withLanguages = true)
        env.server.enqueue(ok(playlistOf(base)))
        env.playlists.refresh()
        val languagePlaylist = m3u(
            listOf(
                E("ArirangTV.kr@SD", "Arirang TV (1080p)", "https://s.example/arirang-sd.m3u8", "English"),
                E("ArirangTV.kr@SD", "Arirang TV (1080p)", "https://s.example/arirang-sd.m3u8", "Korean"),
                E("SomoyTV.bd@SD", "সময় টিভি (576p)", "http://s.example/somoy.m3u8", "Bengali"),
                E("Cartoon.us@SD", "Cartoon (480p)", "https://s.example/cartoon.m3u8", "Undefined"),
            ),
        )
        env.server.enqueue(ok(languagePlaylist))
        assertEquals(2, env.languageEnricher!!.enrichIfNeeded(force = true))
        assertEquals(listOf("eng", "kor"), env.channels.getChannelByKey("arirangtv.kr")!!.languages)
        assertEquals(listOf("ben"), env.channels.getChannelByKey("somoytv.bd")!!.languages)
        assertEquals(emptyList<String>(), env.channels.getChannelByKey("cartoon.us")!!.languages)
        val facets = env.channels.observeLanguages().first()
        assertEquals(setOf("eng", "kor", "ben"), facets.map { it.id }.toSet())
        // Search finds languages; a later playlist refresh keeps them.
        env.server.enqueue(ok(playlistOf(base.reversed())))
        env.playlists.refresh(force = true)
        assertEquals(listOf("ben"), env.channels.getChannelByKey("somoytv.bd")!!.languages)
        // A failing language download changes nothing.
        env.server.enqueue(status(500))
        assertNull(env.languageEnricher!!.enrichIfNeeded(force = true))
        assertEquals(listOf("eng", "kor"), env.channels.getChannelByKey("arirangtv.kr")!!.languages)
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
    }

    // --- Limits found with a real public list ---------------------------------------------------------------------

    private fun guides(range: IntRange) = range.map { "https://guides.example/$it.xml" }

    private suspend fun storedGuides() = env.db.sourceDao().epgSources().map { it.url }

    @Test
    fun onlyTheFirstEightGuidesOfAPlaylistAreUsed() = runBlocking {
        env.epg.addSource("https://guides.example/mine.xml")
        env.server.enqueue(ok(m3u(base, epgUrl = guides(1..100).joinToString(","))))
        env.playlists.refresh()
        assertEquals(listOf("https://guides.example/mine.xml") + guides(1..8), storedGuides())
    }

    @Test
    fun surplusGuidesOfEarlierVersionsAreDroppedEvenWhenThePlaylistIsUnchanged() = runBlocking {
        val body = m3u(base, epgUrl = guides(1..20).joinToString(","))
        env.server.enqueue(ok(body, etag = "\"v1\""))
        env.playlists.refresh()

        suspend fun storeLikeEarlierVersions() = guides(9..20).forEach {
            env.db.sourceDao().insertEpg(EpgSourceEntity(url = it, fromPlaylist = true, playlistSourceId = PlaylistSource.DEFAULT_ID))
        }
        for (answer in listOf(status(304), ok(body))) {
            storeLikeEarlierVersions()
            assertEquals(20, storedGuides().size)
            env.server.enqueue(answer)
            assertEquals(RefreshResult.NotModified, env.playlists.refresh())
            assertEquals(guides(1..8), storedGuides())
        }
        storeLikeEarlierVersions()
        env.server.enqueue(ok(body))
        assertEquals(RefreshResult.Updated(5), env.playlists.refresh(force = true))
        assertEquals(guides(1..8), storedGuides())
    }

    @Test
    fun aListOfMostlyVideoPagesIsStillAcceptedOnceTheyAreSkipped() = runBlocking {
        val playable = (1..30).map { E("Ch$it.us@SD", "Channel $it", "https://s.example/$it.m3u8") }
        fun others(site: String) = (31..100).map { E("Ch$it.us@SD", "Channel $it", "https://$site/watch?v=$it") }
        // Stand-in for what an earlier version imported from the same list.
        env.server.enqueue(ok(m3u(playable + others("videos.example"))))
        assertEquals(RefreshResult.Updated(100), env.playlists.refresh())
        env.server.enqueue(ok(m3u(playable + others("www.youtube.com"))))
        assertEquals(RefreshResult.Updated(30), env.playlists.refresh(force = true))
    }
}
