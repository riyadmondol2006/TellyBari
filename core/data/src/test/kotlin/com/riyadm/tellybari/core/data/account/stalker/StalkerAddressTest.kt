package com.riyadm.tellybari.core.data.account.stalker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StalkerAddressTest {
    @Test
    fun `a MAC address is accepted in every usual form`() {
        val forms = listOf(
            "00:1A:79:12:34:56", "00:1a:79:12:34:56", "00-1A-79-12-34-56", "00 1A 79 12 34 56", "001A79123456", "001a.7912.3456",
            " 00:1A:79:12:34:56 ", "00–1A–79–12–34–56", "০০:1A:৭৯:১২:৩৪:৫৬",
        )
        for (form in forms) assertEquals(form, "00:1A:79:12:34:56", StalkerAddress.normalizeMac(form))
    }

    @Test
    fun `anything else is not a MAC address`() {
        for (form in listOf("", "00:1A:79:12:34", "00:1A:79:12:34:5", "00:1A:79:12:34:567", "00:1A:79:12:34:5G", "portal.example")) {
            assertNull(form, StalkerAddress.normalizeMac(form))
        }
    }

    @Test
    fun `the portal's folder is found in whatever address was typed`() {
        val root = "http://portal.example"
        val expected = mapOf(
            "portal.example" to root,
            " Portal.Example/ " to root,
            "http://portal.example" to root,
            "HTTP://portal.example/c" to root,
            "http:/portal.example/c/" to root,
            "portal.example/c/" to root,
            "http://portal.example/c/index.html" to root,
            "http://portal.example/portal.php" to root,
            "http://portal.example/server/load.php?type=stb&action=handshake" to root,
            "http://user:secret@portal.example/c/#top" to root,
            "https://portal.example/c/" to "https://portal.example",
            "portal.example:8080/c/" to "http://portal.example:8080",
            "http://portal.example:80/c/" to root,
            "http://portal.example/stalker_portal/c/" to "$root/stalker_portal",
            "http://portal.example/stalker_portal/server/load.php" to "$root/stalker_portal",
            "http://portal.example//stalker_portal//" to "$root/stalker_portal",
            "192.168.1.5/tv/c/" to "http://192.168.1.5/tv",
        )
        for ((typed, base) in expected) assertEquals(typed, base, StalkerAddress.normalizeBase(typed))
        for (typed in listOf("", "   ", "http://", "ftp://portal.example/c/", "rtsp://portal.example", "my portal")) {
            assertNull(typed, StalkerAddress.normalizeBase(typed))
        }
    }

    @Test
    fun `the number of addresses to try is small and the likely one is first`() {
        assertEquals("http://p.example/portal.php", StalkerAddress.endpoints("http://p.example").first().toString())
        assertEquals("http://p.example/tv/portal.php", StalkerAddress.endpoints("http://p.example/tv").first().toString())
        val original = StalkerAddress.endpoints("http://p.example/stalker_portal")
        assertEquals("http://p.example/stalker_portal/server/load.php", original.first().toString())
        assertTrue(StalkerAddress.endpoints("http://p.example").size <= 4)
    }

    @Test
    fun `a stream address gives its command back unchanged`() {
        for (cmd in listOf("ffmpeg http://localhost/ch/12_", "ffrt3 http://h/a?b=1&c=ü+%20#x", "auto /ch/1")) {
            val url = StalkerAddress.streamUrl(7, "a/b?1", cmd)
            assertTrue(url, url.startsWith("stalker://7/") && StalkerAddress.isStreamUrl(url))
            assertEquals(cmd, StalkerAddress.cmdOf(url))
        }
        assertNull(StalkerAddress.cmdOf("stalker://7/12"))
        assertNull(StalkerAddress.cmdOf("stalker://7/12?cmd=%zz"))
        assertFalse(StalkerAddress.isStreamUrl("http://h/stalker://"))
    }

    @Test
    fun `the link is taken out of a player command`() {
        assertEquals("http://h/1.ts", StalkerAddress.linkIn("ffmpeg http://h/1.ts"))
        assertEquals("https://h/1.m3u8?t=a", StalkerAddress.linkIn("ffrt3 https://h/1.m3u8?t=a position:0"))
        assertEquals("http://h/1.ts", StalkerAddress.linkIn("http://h/1.ts"))
        assertNull(StalkerAddress.linkIn("rtp udp://239.0.0.1:1234"))
        assertNull(StalkerAddress.linkIn(""))
        assertTrue(StalkerAddress.isPlaceholder("http://localhost/ch/12"))
        assertTrue(StalkerAddress.isPlaceholder("http://127.0.0.1:88/ch/12"))
        assertFalse(StalkerAddress.isPlaceholder("http://192.168.0.4/ch/12"))
    }
}
