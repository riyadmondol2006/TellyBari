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
    private fun inClear(to: String, account: String = "https://tv.example/panel/live/maria/s3cr%2Ft/12.ts") =
        LoginStaysEncrypted(account.toHttpUrl()).sendsLoginInClear(to.toHttpUrl())

    @Test
    fun `a request that repeats the login is recognised wherever the login is`() {
        assertTrue(inClear("http://edge.example/live/maria/s3cr%2Ft/12.ts"))
        assertTrue(inClear("http://edge.example/maria/other/12.ts"))
        assertTrue(inClear("http://edge.example/12.ts?username=maria&password=s3cr%2Ft"))
        assertTrue(inClear("http://maria:x@edge.example/12.ts"))
        // A user or a password called like the folder.
        assertTrue(inClear("http://edge.example/x/live/pw/1.ts", account = "https://tv.example/live/live/pw/1.ts"))
        assertTrue(inClear("http://edge.example/get/anna/1.ts", account = "https://tv.example/live/anna/live/1.ts"))
    }

    @Test
    fun `tickets of the server, encrypted requests and accounts typed with http are fine`() {
        assertFalse(inClear("http://edge.example/play/8f3a9c/12.ts"))
        assertFalse(inClear("http://edge.example/panel/live/12.ts?token=8f3a9c"))
        assertFalse(inClear("https://edge.example/live/maria/s3cr%2Ft/12.ts"))
        assertFalse(inClear("http://edge.example/live/maria/pw/12.ts", account = "http://tv.example/live/maria/pw/12.ts"))
        // Not the address of an account's stream: nothing to protect.
        assertFalse(inClear("http://b.example/live/x.m3u8", account = "https://a.example/live/x.m3u8"))
    }

    @Test
    fun `a refused redirect is not tried again`() {
        val error = PlaybackException("Source error", LoginInClearException(), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val c = FailureClassifier.classify(error, isOnline = true)
        assertFalse(c.retryable)
        assertTrue(c.detail, "https to http" in c.detail)
    }

    @Test
    fun `what a server said is not quoted`() {
        val cause = java.net.ProtocolException("Unexpected status line: http://edge.example/play/TICKET.ts moved")
        val error = PlaybackException("Source error", cause, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        val detail = FailureClassifier.classify(error, isOnline = true).detail
        assertFalse(detail, "TICKET" in detail)
        assertTrue(detail, "ProtocolException" in detail)
        assertFalse("TICKET" in RedactingMedia3Log.text("Loading http://edge.example/play/TICKET.ts failed", cause))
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
