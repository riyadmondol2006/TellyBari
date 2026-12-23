package com.riyadm.tellybari.core.playback

import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import com.riyadm.tellybari.core.model.EncryptedOnly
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
    private fun inClear(to: String, vararg login: String = arrayOf("maria", "s3cr/t")) =
        LoginStaysEncrypted(EncryptedOnly(login.toSet())).sendsLoginInClear(to.toHttpUrl())

    @Test
    fun `an unencrypted request with the login is recognised wherever the login is`() {
        assertTrue(inClear("http://edge.example/live/maria/s3cr%2Ft/12.ts"))
        assertTrue(inClear("http://edge.example/maria/other/12.ts"))
        assertTrue(inClear("http://edge.example/12.ts?username=maria&password=s3cr%2Ft"))
        assertTrue(inClear("http://maria:x@edge.example/12.ts"))
        // A user or a password called like the folder.
        assertTrue(inClear("http://edge.example/x/live/1.ts", "live", "pw"))
    }

    @Test
    fun `a MAC address is recognised however it is written`() {
        for (mac in listOf("00:1A:79:AA:BB:CC", "00%3A1a%3A79%3Aaa%3Abb%3Acc", "00-1a-79-aa-bb-cc", "001A79AABBCC")) {
            assertTrue(mac, inClear("http://portal.example/play/live.php?mac=$mac&stream=5&play_token=T", "00:1A:79:AA:BB:CC"))
        }
        assertTrue("as a file name", inClear("http://portal.example/ch/001A79AABBCC.m3u8", "00:1A:79:AA:BB:CC"))
        assertTrue("inside a value", inClear("http://portal.example/ch/1.ts?id=box_00:1a:79:aa:bb:cc_5", "00:1A:79:AA:BB:CC"))
        assertFalse(inClear("http://portal.example/play/live.php?mac=00:1A:79:00:00:01&stream=5", "00:1A:79:AA:BB:CC"))
    }

    @Test
    fun `tickets of the server, encrypted requests and accounts typed with http are fine`() {
        assertFalse(inClear("http://edge.example/play/8f3a9c/12.ts"))
        assertFalse("only similar", inClear("http://edge.example/channels/mariana.ts"))
        assertFalse(inClear("http://edge.example/panel/live/12.ts?token=8f3a9c"))
        assertFalse(inClear("https://edge.example/live/maria/s3cr%2Ft/12.ts"))
        assertFalse(LoginStaysEncrypted(null).sendsLoginInClear("http://edge.example/live/maria/pw/12.ts".toHttpUrl()))
    }

    @Test
    fun `the login never shows in a text`() {
        assertFalse("maria" in EncryptedOnly(setOf("maria")).toString())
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
