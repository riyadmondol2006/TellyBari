package com.riyadm.tellybari.core.data

import android.util.Xml
import com.riyadm.tellybari.core.data.db.ProgramEntity
import com.riyadm.tellybari.core.data.epg.DefaultEpgRepository
import com.riyadm.tellybari.core.data.epg.EpgConfig
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class EpgRepositoryTest {
    // Fixture programmes start 2026-12-06T00:00Z; "now" is inside the first BBC Africa programme.
    private val env = TestEnv(startMillis = Instant.parse("2026-12-06T01:00:00Z").toEpochMilli())

    /** Real guide excerpt from epg.kanya.io (see src/test/resources/fixtures/README.md). */
    private val guide: String = javaClass.getResourceAsStream("/fixtures/kanya-us-guide-excerpt.xml")!!.readBytes().decodeToString()

    @Before
    fun setUp() = runBlocking {
        env.server.enqueue(
            ok(
                m3u(
                    listOf(
                        E("BBCNews.uk@Africa", "BBC News Africa (1080p)", "https://s.example/bbc-africa.m3u8", "News"),
                        E("BBCNews.uk@Europe", "BBC News Europe (576p)", "https://s.example/bbc-europe.m3u8", "News"),
                        E("Crime360.us@HD", "A&E Crime 360", "https://s.example/crime.m3u8", "Series"),
                        E(null, "4UV", "https://s.example/4uv.m3u8", "General", extra = "tvg-country=\"US\""),
                    ),
                    epgUrl = env.url("/guide.xml.gz"),
                ),
            ),
        )
        env.playlists.refresh()
        Unit
    }

    @After
    fun tearDown() = env.close()

    private fun millis(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun importsMatchedProgrammesFromGzipGuide() = runBlocking {
        env.server.enqueue(okBytes(gzip(guide.toByteArray()), etag = "\"g1\""))
        val result = env.epg.refresh()
        // BBC Africa: exact id (4). Crime 360 @HD vs guide @SD: quality variant (4). BBC Europe: guide has only
        // NorthAmerica -> no match. 4UV: the guide's id has no country -> never matched by name.
        assertEquals(RefreshResult.Updated(8), result)

        val bbc = env.channels.getChannelByKey("bbcnews.uk@africa")!!
        val nowNext = env.epg.observeNowNext(bbc.id).first()
        assertEquals("BBC News", nowNext.now!!.title)
        assertEquals(millis("2026-12-06T00:00:00Z"), nowNext.now!!.startMillis)
        assertEquals("Clive Myrie's African Adventure", nowNext.next!!.title)
        assertEquals("Tangier", nowNext.next!!.subtitle)

        val europe = env.channels.getChannelByKey("bbcnews.uk@europe")!!
        assertNull(env.epg.observeNowNext(europe.id).first().now)
        val uv = env.channels.getChannelByKey("name:4uv|us")!!
        assertNull(env.epg.observeNowNext(uv.id).first().now)

        val crime = env.channels.getChannelByKey("crime360.us")!!
        val grid = env.epg.observePrograms(listOf(bbc.id, crime.id, europe.id), millis("2026-12-06T00:00:00Z"), millis("2026-12-07T00:00:00Z")).first()
        assertEquals(4, grid[bbc.id]!!.size)
        assertEquals(4, grid[crime.id]!!.size)
        assertNull(grid[europe.id])
        val playing = env.epg.observeNowPlaying(listOf(bbc.id, crime.id, europe.id)).first()
        assertEquals(setOf(bbc.id, crime.id), playing.keys)

        // Deterministic ids: same programme -> same id after another import.
        val id = nowNext.now!!.id
        assertEquals(ProgramEntity.idFor(bbc.id, millis("2026-12-06T00:00:00Z")), id)
        assertNotNull(env.epg.getProgram(id))

        // 304 keeps everything. (Requests so far: playlist, guide.)
        env.server.takeRequest()
        env.server.takeRequest()
        env.server.enqueue(status(304))
        assertEquals(RefreshResult.NotModified, env.epg.refresh())
        assertEquals("\"g1\"", env.server.takeRequest().headers["If-None-Match"])
        assertEquals(id, env.epg.observeNowNext(bbc.id).first().now!!.id)
    }

    @Test
    fun programmesOutsideTheWindowAreNotStoredAndOldOnesExpire() = runBlocking {
        // Move "now" so that only the last fixture programmes are inside now-6h..now+3d.
        env.clock.now = millis("2026-12-06T10:30:00Z")
        env.server.enqueue(ok(guide))
        val stored = (env.epg.refresh() as RefreshResult.Updated).itemCount
        // Window starts 04:30Z: three BBC Africa programmes remain, all Crime 360 ones ended before.
        assertEquals(3, stored)

        env.clock.now = millis("2026-12-08T00:00:00Z")
        env.server.enqueue(status(304))
        env.epg.refresh()
        assertEquals(0, env.db.programDao().count())
    }

    @Test
    fun brokenGuidesFailWithoutDamagingStoredData() = runBlocking {
        env.server.enqueue(ok(guide))
        env.epg.refresh()
        val before = env.db.programDao().count()

        env.server.enqueue(ok("<tv><programme start=\"20261206000000\" channel=\"x\"><title>Unclosed"))
        val broken = env.epg.refresh(force = true) as RefreshResult.Failed
        assertEquals(RefreshFailure.INVALID_CONTENT, broken.reason)

        env.server.enqueue(ok("<tv></tv>"))
        assertEquals(RefreshFailure.INVALID_CONTENT, (env.epg.refresh(force = true) as RefreshResult.Failed).reason)

        env.server.enqueue(ok("<!DOCTYPE tv [<!ENTITY a \"aaaa\">]><tv/>"))
        assertEquals(RefreshFailure.INVALID_CONTENT, (env.epg.refresh(force = true) as RefreshResult.Failed).reason)

        env.server.enqueue(status(404))
        assertEquals(RefreshFailure.HTTP_ERROR, (env.epg.refresh(force = true) as RefreshResult.Failed).reason)
        assertEquals(before, env.db.programDao().count())
    }

    /** Regression test for review finding L3: a guide cut off mid-way must not change any stored programme. */
    @Test
    fun truncatedGuideDoesNotPartiallyOverwriteStoredProgrammes() = runBlocking {
        env.server.enqueue(ok(guide))
        env.epg.refresh()
        val bbc = env.channels.getChannelByKey("bbcnews.uk@africa")!!
        val before = env.db.programDao().count()
        assertEquals("BBC News", env.epg.observeNowNext(bbc.id).first().now!!.title)

        // Same programmes with a changed title, then the connection "drops" before the document ends.
        val changed = guide.replace(">BBC News<", ">CHANGED<")
        val truncated = changed.substring(0, changed.lastIndexOf("</programme>") + "</programme>".length)
        env.server.enqueue(ok(truncated))
        assertEquals(RefreshFailure.INVALID_CONTENT, (env.epg.refresh(force = true) as RefreshResult.Failed).reason)

        assertEquals(before, env.db.programDao().count())
        assertEquals("BBC News", env.epg.observeNowNext(bbc.id).first().now!!.title)
    }

    @Test
    fun userSourcesAreValidatedAndDisablingDropsTheirData() = runBlocking {
        assertTrue(env.epg.addSource("file:///sdcard/guide.xml").isFailure)
        assertTrue(env.epg.addSource("ftp://x.example/g.xml").isFailure)
        val user = env.epg.addSource(env.url("/user.xml")).getOrThrow()
        assertTrue(env.epg.addSource(env.url("/user.xml")).isFailure)
        val playlistSource = env.epg.observeSources().first().first { it.fromPlaylist }
        env.epg.setSourceEnabled(playlistSource.id, false)
        env.server.enqueue(ok(guide))
        assertEquals(RefreshResult.Updated(8), env.epg.refresh())
        env.epg.setSourceEnabled(user.id, false)
        assertEquals(0, env.db.programDao().count())
        env.epg.removeSource(user.id)
        assertEquals(1, env.epg.observeSources().first().size)
    }

    /** The programmes are gone with the switch: "not modified" must not be the answer when it is on again. */
    @Test
    fun aGuideSwitchedOffAndOnAgainIsDownloadedInFull() = runBlocking {
        env.server.enqueue(okBytes(gzip(guide.toByteArray()), etag = "\"g1\""))
        env.epg.refresh()
        val source = env.epg.observeSources().first().single()
        env.epg.setSourceEnabled(source.id, false)
        // As an older version of the app left it.
        val stored = env.db.sourceDao().epgSources().single()
        env.db.sourceDao().updateEpg(stored.copy(etag = "\"g1\""))
        env.epg.setSourceEnabled(source.id, true)
        env.server.takeRequest()
        env.server.takeRequest()
        env.server.enqueue(okBytes(gzip(guide.toByteArray()), etag = "\"g1\""))
        assertEquals(RefreshResult.Updated(8), env.epg.refresh())
        assertNull(env.server.takeRequest().headers["If-None-Match"])
    }

    @Test
    fun aBrokenGuideIsReportedWithoutQuotingIt() = runBlocking {
        val broken = """<tv><channel id="a"><icon src="https://logos.example/x?sig=TICKET" <</channel></tv>"""
        env.server.enqueue(ok(broken))
        val failed = env.epg.refresh() as RefreshResult.Failed
        assertTrue("${failed.detail}", failed.detail != null && "TICKET" !in failed.detail!!)
    }

    @Test
    fun disabledGuideDoesNothing() = runBlocking {
        env.settings.update { it.copy(epgEnabled = false) }
        assertEquals(RefreshResult.NotModified, env.epg.refresh())
        assertEquals(1, env.server.requestCount)
        env.epg.schedulePeriodicRefresh()
        assertEquals("epg:12:false", env.scheduler.calls.last())
    }

    /** Account servers may send guides of 100 MB and more, unpacked, at every request. */
    @Test
    fun aGuideOverTheLimitIsNotDownloadedAgainAtEveryStart() = runBlocking {
        val epg = DefaultEpgRepository(
            env.db, env.downloader, env.settings, env.scheduler, env.clock, env.scope, { Xml.newPullParser() },
            EpgConfig(download = DownloadLimits(maxBytes = 5_000)),
        )
        env.server.enqueue(ok(guide))
        assertEquals(RefreshFailure.TOO_LARGE, (epg.refresh() as RefreshResult.Failed).reason)
        val before = env.server.requestCount
        assertEquals(RefreshFailure.TOO_LARGE, (epg.refresh() as RefreshResult.Failed).reason)
        assertFalse(epg.isStale())
        assertEquals(before, env.server.requestCount)

        // Asked for by the viewer, or due again: one more attempt each.
        env.server.enqueue(ok(guide))
        assertEquals(RefreshFailure.TOO_LARGE, (epg.refresh(force = true) as RefreshResult.Failed).reason)
        assertEquals(before + 1, env.server.requestCount)
        env.clock.advance(12 * 3_600_000L)
        assertTrue(epg.isStale())
        env.server.enqueue(ok(guide))
        epg.refresh()
        assertEquals(before + 2, env.server.requestCount)
    }

    @Test
    fun loginsInAPlaylistsGuideAddressAreNotShown() = runBlocking<Unit> {
        val address = "http://tv.example/xmltv.php?username=u&password=p"
        env.server.enqueue(ok(m3u(listOf(E("A.us", "A", "https://s.example/a.m3u8")), epgUrl = address)))
        env.playlists.refresh(force = true)
        assertEquals("http://tv.example/xmltv.php", env.epg.observeSources().first().single().url)
        assertFalse(env.db.sourceDao().epgSources().toString().contains("password"))
    }
}
