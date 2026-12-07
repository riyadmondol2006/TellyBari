package com.riyadm.tellybari.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamTypesTest {
    private fun kind(url: String) = StreamTypes.infer(url)

    @Test
    fun `hls by extension with and without query`() {
        assertEquals(ContentKind.HLS, kind("https://h.example/live/index.m3u8"))
        assertEquals(ContentKind.HLS, kind("https://h.example/live/INDEX.M3U8?token=abc&x=.mp4"))
        assertEquals(ContentKind.HLS, kind("http://h.example/playlist.m3u"))
        assertEquals(ContentKind.HLS, kind("https://h.example/a.m3u8#frag"))
    }

    @Test
    fun `dash and progressive by extension`() {
        assertEquals(ContentKind.DASH, kind("https://h.example/manifest.mpd"))
        assertEquals(ContentKind.PROGRESSIVE, kind("http://h.example:8000/live/u/p/1234.ts"))
        assertEquals(ContentKind.PROGRESSIVE, kind("http://h.example/radio.mp3"))
        assertEquals(ContentKind.PROGRESSIVE, kind("http://h.example/movie.mp4?x=1"))
    }

    @Test
    fun `query and path hints`() {
        assertEquals(ContentKind.HLS, kind("http://h.example/get.php?username=a&password=b&output=m3u8"))
        assertEquals(ContentKind.PROGRESSIVE, kind("http://h.example/get.php?output=ts"))
        assertEquals(ContentKind.DASH, kind("http://h.example/play?type=mpd"))
        assertEquals(ContentKind.HLS, kind("https://h.example/v.ism/manifest(format=m3u8-aapl)"))
        assertEquals(ContentKind.DASH, kind("https://h.example/v.ism/manifest(format=mpd-time-csf)"))
    }

    @Test
    fun `extension-less urls are unknown`() {
        assertEquals(ContentKind.UNKNOWN, kind("https://h.example/live/channel1"))
        assertEquals(ContentKind.UNKNOWN, kind("https://h.example/"))
        assertEquals(ContentKind.UNKNOWN, kind("https://h.example/stream?id=5"))
        assertEquals(ContentKind.UNKNOWN, kind("https://h.example.m3u8/live"))
    }

    @Test
    fun `mime types per kind`() {
        assertEquals("application/x-mpegURL", ContentKind.HLS.mimeType)
        assertEquals("application/dash+xml", ContentKind.DASH.mimeType)
        assertEquals(null, ContentKind.PROGRESSIVE.mimeType)
        assertEquals(null, ContentKind.UNKNOWN.mimeType)
    }

    @Test
    fun `only http and https are allowed`() {
        assertTrue(StreamTypes.isAllowedScheme("http://h.example/a.m3u8"))
        assertTrue(StreamTypes.isAllowedScheme(" HTTPS://h.example/a.m3u8"))
        assertFalse(StreamTypes.isAllowedScheme("rtmp://h.example/live"))
        assertFalse(StreamTypes.isAllowedScheme("rtsp://h.example/live"))
        assertFalse(StreamTypes.isAllowedScheme("udp://@239.0.0.1:1234"))
        assertFalse(StreamTypes.isAllowedScheme("file:///sdcard/a.ts"))
        assertFalse(StreamTypes.isAllowedScheme("content://x/y"))
        assertFalse(StreamTypes.isAllowedScheme("javascript:alert(1)"))
        assertFalse(StreamTypes.isAllowedScheme(""))
    }
}
