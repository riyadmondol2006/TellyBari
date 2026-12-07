package com.riyadm.tellybari.feature.mobile.more

import com.riyadm.tellybari.core.model.PlaylistSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SourcesTest {
    @Test
    fun addressWithoutScheme_getsHttps() {
        assertEquals("https://iptv.example.com/list.m3u", Sources.normalizeUrl("iptv.example.com/list.m3u"))
        assertEquals("https://example.com", Sources.normalizeUrl("  example.com  "))
        assertEquals("https://192.168.1.5:8080/tv.m3u", Sources.normalizeUrl("192.168.1.5:8080/tv.m3u"))
    }

    @Test
    fun addressWithScheme_isLeftAsTyped() {
        assertEquals("http://example.com/a.m3u", Sources.normalizeUrl("http://example.com/a.m3u"))
        assertEquals("HTTPS://example.com", Sources.normalizeUrl("HTTPS://example.com"))
        // Other schemes are not turned into https; the http/https check refuses them afterwards.
        assertEquals("ftp://example.com/a.m3u", Sources.normalizeUrl("ftp://example.com/a.m3u"))
        assertEquals("", Sources.normalizeUrl("   "))
    }

    private fun src(success: Long?, attempt: Long?, count: Int = 0, enabled: Boolean = true) =
        PlaylistSource(
            id = 7,
            name = "Mine",
            url = "https://example.com/a.m3u",
            enabled = enabled,
            lastSuccessAt = success,
            lastAttemptAt = attempt,
            channelCount = count,
        )

    @Test
    fun neverLoaded_isLoadingWhileNewOrRefreshing() {
        assertEquals(Sources.Status.Loading, Sources.status(src(null, null), refreshing = false))
        assertEquals(Sources.Status.Loading, Sources.status(src(null, 100), refreshing = true))
    }

    @Test
    fun lastAttemptNewerThanLastSuccess_isFailed() {
        assertEquals(Sources.Status.Failed, Sources.status(src(null, 100), refreshing = false))
        assertEquals(Sources.Status.Failed, Sources.status(src(50, 100, count = 30), refreshing = false))
    }

    @Test
    fun loaded_showsItsChannelCount() {
        // A successful run stores lastSuccessAt at the end of the run (>= lastAttemptAt, the start).
        assertEquals(Sources.Status.Channels(120), Sources.status(src(150, 100, count = 120), refreshing = false))
        assertEquals(Sources.Status.Channels(120), Sources.status(src(150, 100, count = 120), refreshing = true))
        assertEquals(Sources.Status.Channels(0), Sources.status(src(null, null, enabled = false), refreshing = false))
    }
}
