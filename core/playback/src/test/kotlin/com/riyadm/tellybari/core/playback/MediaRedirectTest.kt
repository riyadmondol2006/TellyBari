package com.riyadm.tellybari.core.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Regression test for a review finding: the shared metadata client refuses https -> http redirects, and
 * OkHttpDataSource does not follow redirects itself, so redirecting channels failed with HTTP 301.
 */
@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class MediaRedirectTest {
    /** Configured like the shared metadata client in :core:data. */
    private val sharedMetadataClient = OkHttpClient.Builder().followRedirects(true).followSslRedirects(false).build()

    @Test
    fun mediaClient_followsRedirectsIncludingSchemeChanges() {
        val client = mediaClient(sharedMetadataClient, 10)
        assertTrue(client.followRedirects)
        assertTrue("http <-> https redirects must be followed for media", client.followSslRedirects)
        assertEquals(10_000, client.connectTimeoutMillis)
    }

    @Test
    fun redirectedStream_opensThroughOkHttpDataSource() {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(301).addHeader("Location", "/moved/live.m3u8").build())
        server.enqueue(MockResponse.Builder().code(200).body("#EXTM3U\n").build())
        server.start()
        try {
            val ds = OkHttpDataSource.Factory(mediaClient(sharedMetadataClient, 10)).createDataSource()
            ds.open(DataSpec(Uri.parse(server.url("/live.m3u8").toString())))
            assertEquals(200, ds.responseCode)
            ds.close()
        } finally {
            server.close()
        }
    }
}
