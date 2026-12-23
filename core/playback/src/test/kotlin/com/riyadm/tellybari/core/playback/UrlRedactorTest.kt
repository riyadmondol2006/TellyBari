package com.riyadm.tellybari.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class UrlRedactorTest {
    @Test
    fun `strips credentials query fragment and middle path segments`() {
        assertEquals(
            "http://example.com:8080/…/123.ts",
            UrlRedactor.redact("http://alice:s3cret@example.com:8080/live/alice/s3cret/123.ts?token=abc#frag"),
        )
    }

    @Test
    fun `keeps a single path segment and the root`() {
        assertEquals("https://cdn.example.org/index.m3u8", UrlRedactor.redact("https://cdn.example.org/index.m3u8?t=1"))
        assertEquals("https://cdn.example.org/", UrlRedactor.redact("https://cdn.example.org?user=x&password=y"))
    }

    @Test
    fun `shortens very long last segments`() {
        val token = "a".repeat(80)
        val redacted = UrlRedactor.redact("https://h.example/$token")
        assertEquals("https://h.example/" + "a".repeat(39) + "…", redacted)
    }

    @Test
    fun `xtream style get php keeps no credentials`() {
        val redacted = UrlRedactor.redact("http://panel.example:25461/get.php?username=bob&password=hunter2&output=m3u8")
        assertEquals("http://panel.example:25461/get.php", redacted)
    }

    @Test
    fun `redacts urls embedded in text`() {
        val text = "Unable to connect to https://u:p@host.example/a/b/c.m3u8?sig=XYZ (timeout)"
        val redacted = UrlRedactor.redactText(text)
        assertEquals("Unable to connect to https://host.example/…/c.m3u8 (timeout)", redacted)
        assertFalse(redacted.contains("sig="))
        assertFalse(redacted.contains("u:p"))
    }

    @Test
    fun `links made for one viewer keep only their host`() {
        assertEquals("http://cdn.example:8080/…", UrlRedactor.redactToHost("http://u:p@cdn.example:8080/live/s3cret.m3u8?t=1"))
        assertEquals("http://cdn.example/…", UrlRedactor.redactText(UrlRedactor.redactToHost("http://cdn.example/s3cret")))
    }

    @Test
    fun `blank and unparseable input`() {
        assertEquals("", UrlRedactor.redact(null))
        assertEquals("", UrlRedactor.redact("  "))
        assertEquals("<unparsed url>", UrlRedactor.redact("not a url at all"))
    }

    @Test
    fun `diagnostics log redacts lines and stays bounded`() {
        val log = DiagnosticsLog(capacity = 3)
        repeat(5) { log.add("line $it https://h.example/x/y.m3u8?token=$it") }
        val lines = log.snapshot()
        assertEquals(3, lines.size)
        assertEquals("line 4 https://h.example/…/y.m3u8", lines.last())
        assertFalse(lines.any { it.contains("token") })
    }
}
