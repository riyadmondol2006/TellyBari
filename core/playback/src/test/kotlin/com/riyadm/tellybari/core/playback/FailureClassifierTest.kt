package com.riyadm.tellybari.core.playback

import android.net.Uri
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.source.BehindLiveWindowException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.riyadm.tellybari.core.model.FailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
class FailureClassifierTest {
    private val dataSpec = DataSpec(Uri.parse("https://user:pw@h.example/live/index.m3u8?token=SECRET"))

    private fun source(cause: IOException, code: Int) = ExoPlaybackException.createForSource(cause, code)

    private fun http(status: Int) = source(
        HttpDataSource.InvalidResponseCodeException(status, "msg", null, emptyMap(), dataSpec, ByteArray(0)),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
    )

    private fun network(cause: IOException, code: Int) =
        source(HttpDataSource.HttpDataSourceException(cause, dataSpec, code, HttpDataSource.HttpDataSourceException.TYPE_OPEN), code)

    private fun classify(e: Throwable, online: Boolean = true) = FailureClassifier.classify(e, online)

    @Test
    fun `http status codes`() {
        assertEquals(FailureKind.NOT_FOUND, classify(http(404)).kind)
        assertEquals(FailureKind.NOT_FOUND, classify(http(410)).kind)
        for (s in listOf(401, 403, 451)) {
            val c = classify(http(s))
            assertEquals(FailureKind.FORBIDDEN, c.kind)
            assertFalse(c.retryable)
        }
        for (s in listOf(500, 502, 503, 504)) {
            val c = classify(http(s))
            assertEquals(FailureKind.SERVER_ERROR, c.kind)
            assertTrue(c.retryable)
        }
        assertEquals(FailureKind.TIMEOUT, classify(http(408)).kind)
        assertFalse(classify(http(400)).retryable)
        assertEquals("ERROR_CODE_IO_BAD_HTTP_STATUS: HTTP 403", classify(http(403)).detail)
    }

    @Test
    fun `http status wins over offline state`() {
        // A real HTTP response proves the network works.
        assertEquals(FailureKind.FORBIDDEN, classify(http(403), online = false).kind)
    }

    @Test
    fun `dns failure is not found when online and no network when offline`() {
        val e = network(UnknownHostException("h.example"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertEquals(FailureKind.NOT_FOUND, classify(e, online = true).kind)
        assertFalse(classify(e, online = true).retryable)
        assertEquals(FailureKind.NO_NETWORK, classify(e, online = false).kind)
    }

    @Test
    fun `timeouts and refused connections`() {
        val timeout = network(SocketTimeoutException("read timed out"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        assertEquals(FailureKind.TIMEOUT, classify(timeout).kind)
        assertTrue(classify(timeout).retryable)
        assertEquals(FailureKind.NO_NETWORK, classify(timeout, online = false).kind)

        val refused = network(ConnectException("refused"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertEquals(FailureKind.SERVER_ERROR, classify(refused).kind)
        assertTrue(classify(refused).retryable)
    }

    @Test
    fun `tls failures are never retried`() {
        val tls = network(SSLHandshakeException("cert"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val c = classify(tls)
        assertEquals(FailureKind.SERVER_ERROR, c.kind)
        assertFalse(c.retryable)
    }

    @Test
    fun `formats and manifests`() {
        val unrecognized = classify(
            source(UnrecognizedInputFormatException("none", Uri.EMPTY, emptyList()), PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED),
        )
        assertEquals(FailureKind.UNSUPPORTED, unrecognized.kind)
        assertTrue(unrecognized.unrecognizedFormat)

        val badManifest = classify(
            source(ParserException.createForMalformedManifest("no #EXTM3U", null), PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED),
        )
        assertEquals(FailureKind.SERVER_ERROR, badManifest.kind)
        assertTrue(badManifest.retryable)

        val unsupportedManifest = classify(
            source(
                ParserException.createForManifestWithUnsupportedFeature("x", null),
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            ),
        )
        assertEquals(FailureKind.UNSUPPORTED, unsupportedManifest.kind)
    }

    @Test
    fun `decoder and drm errors`() {
        fun renderer(code: Int) = ExoPlaybackException.createForUnexpected(RuntimeException("x"), code)
        assertEquals(FailureKind.DECODER, classify(renderer(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)).kind)
        assertEquals(FailureKind.DECODER, classify(renderer(PlaybackException.ERROR_CODE_DECODING_FAILED)).kind)
        assertTrue(classify(renderer(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)).retryable)
        assertEquals(FailureKind.UNSUPPORTED, classify(renderer(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)).kind)
        assertEquals(FailureKind.UNSUPPORTED, classify(renderer(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED)).kind)
        assertFalse(classify(renderer(PlaybackException.ERROR_CODE_DRM_UNSPECIFIED)).retryable)
    }

    @Test
    fun `behind live window is flagged`() {
        val c = classify(source(BehindLiveWindowException(), PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        assertTrue(c.behindLiveWindow)
    }

    @Test
    fun `cleartext blocked is unsupported`() {
        val e = source(
            HttpDataSource.CleartextNotPermittedException(IOException("cleartext"), dataSpec),
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        )
        assertEquals(FailureKind.UNSUPPORTED, classify(e).kind)
    }

    @Test
    fun `unknown io error is unknown when online and no network when offline`() {
        val e = source(IOException("boom"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        assertEquals(FailureKind.UNKNOWN, classify(e).kind)
        assertEquals(FailureKind.NO_NETWORK, classify(e, online = false).kind)
    }

    @Test
    fun `detail never leaks urls with credentials or query`() {
        val e = source(
            IOException("failed https://user:pw@h.example/live/index.m3u8?token=SECRET"),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        val detail = classify(e).detail
        assertFalse(detail, detail.contains("SECRET"))
        assertFalse(detail, detail.contains("user:pw"))
        assertTrue("what kind of error it was", detail.contains("IOException"))
    }

    @Test
    fun `watchdog and stall helpers respect connectivity`() {
        assertEquals(FailureKind.TIMEOUT, FailureClassifier.startTimeout(10_000, isOnline = true).kind)
        assertEquals(FailureKind.NO_NETWORK, FailureClassifier.startTimeout(10_000, isOnline = false).kind)
        assertEquals(FailureKind.TIMEOUT, FailureClassifier.stall(15_000, isOnline = true).kind)
        assertEquals(FailureKind.NO_NETWORK, FailureClassifier.stall(15_000, isOnline = false).kind)
    }
}
