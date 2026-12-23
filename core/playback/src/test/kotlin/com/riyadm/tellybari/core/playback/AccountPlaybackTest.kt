package com.riyadm.tellybari.core.playback

import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What is typed for an account stays out of clear text and out of the log. */
@RunWith(RobolectricTestRunner::class)
class AccountPlaybackTest {
    private val asked = "https://tv.example/panel/live/maria/s3cr%2Ft/12.ts".toHttpUrl()

    private fun carries(to: String) = LoginStaysEncrypted.carriesLogin(asked, to.toHttpUrl())

    @Test
    fun `a redirect that repeats the login is recognised wherever the login is`() {
        assertTrue(carries("http://edge.example/live/maria/s3cr%2Ft/12.ts"))
        assertTrue(carries("http://edge.example/maria/other/12.ts"))
        assertTrue(carries("http://edge.example/12.ts?username=maria&password=s3cr%2Ft"))
        assertTrue(carries("http://maria:x@edge.example/12.ts"))
    }

    @Test
    fun `a redirect with a ticket of the server is fine`() {
        assertFalse(carries("http://edge.example/play/8f3a9c/12.ts"))
        assertFalse(carries("http://edge.example/panel/live/12.ts?token=8f3a9c"))
        // Not an account address at all: nothing to protect.
        assertFalse(LoginStaysEncrypted.carriesLogin("https://a.example/live/x.m3u8".toHttpUrl(), "http://b.example/live/x.m3u8".toHttpUrl()))
    }

    @Test
    fun `a refused redirect is not tried again`() {
        val error = PlaybackException("Source error", LoginInClearException(), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val c = FailureClassifier.classify(error, isOnline = true)
        assertFalse(c.retryable)
        assertTrue(c.detail, "https to http" in c.detail)
    }

    @Test
    fun `lines of a malformed playlist reach neither the log nor the diagnostics`() {
        val quoted = ParserException.createForMalformedManifest("Couldn't match URI in #EXT-X-KEY:URI=seg.key?token=TICKET", null)
        val error = PlaybackException("Source error", quoted, PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED)
        assertFalse("TICKET" in FailureClassifier.classify(error, isOnline = true).detail)
        val logged = RedactingMedia3Log.text("Playback error http://u:p@tv.example/live/u/p/1.ts?token=TICKET", error)
        assertFalse(logged, "TICKET" in logged || "u:p" in logged || "/live/" in logged)
        assertEquals(true, "PlaybackException < ParserException" in logged)
    }
}
