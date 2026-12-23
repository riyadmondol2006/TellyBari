package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class M3uParserTest {

    private fun parse(text: String, limits: M3uLimits = M3uLimits()): Pair<List<M3uEntry>, M3uParseResult> {
        val entries = ArrayList<M3uEntry>()
        val result = M3uParser(limits).parse(StringReader(text)) { entries += it }
        return entries to result
    }

    @Test
    fun parsesHeaderEpgUrlsFromAllKeysAndCommaLists() {
        val (_, result) = parse(
            "#EXTM3U x-tvg-url=\"https://a.example/g.xml.gz, https://b.example/g.xml\" url-tvg=\"http://c.example/x.xml\" " +
                "tvg-url=\"ftp://bad.example/x\"\n",
        )
        assertTrue(result.stats.sawHeader)
        assertEquals(
            listOf("https://a.example/g.xml.gz", "https://b.example/g.xml", "http://c.example/x.xml"),
            result.header.epgUrls,
        )
    }

    @Test
    fun parsesQuotedAndUnquotedAttributesWithCommasInsideQuotes() {
        val (entries, _) = parse(
            "#EXTM3U\n" +
                "#EXTINF:-1 tvg-id=\"News.bd@SD\" tvg-name=\"News, Live\" tvg-logo=https://l.example/a.png group-title=\"News;General\"," +
                "Somoy News, Dhaka (720p)\n" +
                "https://s.example/live.m3u8\n",
        )
        val e = entries.single()
        assertEquals("News.bd@SD", e.tvgId)
        assertEquals("News, Live", e.tvgName)
        assertEquals("https://l.example/a.png", e.tvgLogo)
        assertEquals("News;General", e.groupTitle)
        assertEquals("Somoy News, Dhaka (720p)", e.rawName)
        assertEquals("https://s.example/live.m3u8", e.url)
    }

    @Test
    fun handlesBomCrlfBlankAndGarbageLines() {
        val text = "﻿#EXTM3U\r\n\r\n   \r\n#SOMETHING else\r\n#EXTINF:-1,One\r\nhttps://a.example/1\r\n" +
            "\r\n#EXTINF:0 tvg-id=\"Two.us\",Two\rhttp://b.example/2\r"
        val (entries, result) = parse(text)
        assertTrue(result.stats.sawHeader)
        assertEquals(listOf("One", "Two"), entries.map { it.rawName })
        assertEquals(listOf("https://a.example/1", "http://b.example/2"), entries.map { it.url })
        assertEquals(0, result.stats.malformed)
    }

    @Test
    fun extVlcOptAndAttributesProvideHeaders() {
        val (entries, _) = parse(
            "#EXTM3U\n" +
                "#EXTINF:-1 http-user-agent=\"AttrUA\" http-referrer=\"https://ref.example/\",A\n" +
                "#EXTVLCOPT:http-user-agent=VlcUA/1.0\n" +
                "https://a.example/a\n" +
                "#EXTINF:-1 http-user-agent=\"AttrOnly\",B\n" +
                "https://a.example/b\n" +
                "#EXTINF:-1,C\n" +
                "#EXTVLCOPT:http-referrer=https://c.example/\n" +
                "https://a.example/c\n",
        )
        assertEquals("VlcUA/1.0", entries[0].userAgent)
        assertEquals("https://ref.example/", entries[0].referrer)
        assertEquals("AttrOnly", entries[1].userAgent)
        assertNull(entries[1].referrer)
        assertNull(entries[2].userAgent)
        assertEquals("https://c.example/", entries[2].referrer)
    }

    @Test
    fun repairsDoubledExtVlcOptPrefixSeenInRealPlaylist() {
        val (entries, _) = parse(
            "#EXTINF:-1 http-user-agent=\"#EXTVLCOPT:http-user-agent=Mozilla/5.0 X\",A\n" +
                "#EXTVLCOPT:http-user-agent=#EXTVLCOPT:http-user-agent=Mozilla/5.0 (Windows NT 10.0; Win64; x64)\n" +
                "https://a.example/a\n" +
                "#EXTINF:-1,B\n" +
                "#EXTVLCOPT:http-user-agent=#EXTVLCOPT\n" +
                "https://a.example/b\n",
        )
        assertEquals("Mozilla/5.0 (Windows NT 10.0; Win64; x64)", entries[0].userAgent)
        assertNull(entries[1].userAgent)
    }

    @Test
    fun extGrpIsUsedWhenGroupTitleMissing() {
        val (entries, _) = parse("#EXTINF:-1,A\n#EXTGRP:Kids\nhttps://a.example/a\n#EXTINF:-1 group-title=\"News\",B\n#EXTGRP:Kids\nhttps://a.example/b\n")
        assertEquals("Kids", entries[0].groupTitle)
        assertEquals("News", entries[1].groupTitle)
    }

    @Test
    fun entriesWithoutUrlAndInvalidUrlsAreCountedAsMalformed() {
        val (entries, result) = parse(
            "#EXTM3U\n" +
                "#EXTINF:-1,No URL\n" +
                "#EXTINF:-1,Good\n" +
                "https://a.example/good\n" +
                "#EXTINF:-1,Relative\n" +
                "/relative/path.m3u8\n" +
                "#EXTINF:-1,Spaces\n" +
                "https://a.example/has space\n" +
                "#EXTINF:-1,Dangling at end\n",
        )
        assertEquals(listOf("Good"), entries.map { it.rawName })
        assertEquals(4, result.stats.malformed)
    }

    @Test
    fun unsupportedSchemesAreSkippedAndCounted() {
        val (entries, result) = parse(
            "#EXTINF:-1,R\nrtmp://h.example/live\n#EXTINF:-1,S\nsrt://1.2.3.4:4001\n#EXTINF:-1,R2\nRTMP://h.example/2\n" +
                "#EXTINF:-1,U\nudp://@239.0.0.1:1234\n#EXTINF:-1,H\nhttps://ok.example/h\n",
        )
        assertEquals(listOf("H"), entries.map { it.rawName })
        assertEquals(mapOf("rtmp" to 2, "srt" to 1, "udp" to 1), result.stats.unsupportedSchemes)
        assertEquals(4, result.stats.unsupported)
        assertEquals(0, result.stats.malformed)
    }

    @Test
    fun overlongLinesAreDroppedWithTheirEntry() {
        val longName = "x".repeat(500)
        val (entries, result) = parse(
            "#EXTINF:-1,$longName\nhttps://a.example/long\n#EXTINF:-1,Ok\nhttps://a.example/ok\n" +
                "#EXTINF:-1,LongUrl\nhttps://a.example/${"y".repeat(500)}\n#EXTINF:-1,Ok2\nhttps://a.example/ok2\n",
            M3uLimits(maxLineLength = 200),
        )
        assertEquals(listOf("Ok", "Ok2"), entries.map { it.rawName })
        assertEquals(2, result.stats.linesTooLong)
        assertEquals(2, result.stats.malformed)
    }

    @Test
    fun stopsAtMaxEntries() {
        val text = buildString { repeat(10) { append("#EXTINF:-1,C$it\nhttps://a.example/$it\n") } }
        val (entries, result) = parse(text, M3uLimits(maxEntries = 3))
        assertEquals(3, entries.size)
        assertTrue(result.stats.truncated)
        val (all, full) = parse(text, M3uLimits(maxEntries = 10))
        assertEquals(10, all.size)
        assertFalse(full.stats.truncated)
    }

    @Test
    fun unterminatedQuoteStillFindsName() {
        val (entries, _) = parse("#EXTINF:-1 tvg-id=\"Broken.us,Broken Channel\nhttps://a.example/b\n")
        assertEquals("Broken.us", entries.single().tvgId)
        assertEquals("Broken Channel", entries.single().rawName)
    }

    @Test
    fun headerInjectionInHttpOptionsIsRejected() {
        val (entries, _) = parse("#EXTINF:-1,A\n#EXTVLCOPT:http-user-agent=Evil\u0007\nhttps://a.example/a\n")
        assertNull(entries.single().userAgent)
    }

    @Test
    fun emptyAndGarbageInputNeverThrows() {
        assertEquals(0, parse("").second.stats.entries)
        assertEquals(0, parse("\u0000\u0001garbage\n\n#EXTINF\n#EXTINF:\n,,,\n").second.stats.entries)
        val (entries, _) = parse("#EXTINF:\nhttps://a.example/x\n")
        assertEquals("", entries.single().rawName)
    }

    @Test
    fun bengaliAndUnicodeNamesSurvive() {
        val (entries, _) = parse("#EXTINF:-1 tvg-id=\"SomoyTV.bd@SD\",সময় টিভি (720p)\nhttps://a.example/s\n")
        assertEquals("সময় টিভি (720p)", entries.single().rawName)
    }

    @Test
    fun entryIndexIsPlaylistOrderOfAcceptedEntries() {
        val (entries, _) = parse("#EXTINF:-1,A\nrtmp://x/y\n#EXTINF:-1,B\nhttps://a.example/b\n#EXTINF:-1,C\nhttps://a.example/c\n")
        assertEquals(listOf(0, 1), entries.map { it.index })
    }

    /** A public list declared over 100 guides in one attribute; the old 2,048 character cut left half an address. */
    @Test
    fun aLongListOfGuidesIsReadWithoutCuttingAnAddress() {
        val guides = (1..100).map { "https://guides.example/files/epg_ripper_country_$it.xml.gz" }
        val (_, result) = parse("#EXTM3U x-tvg-url=\"${guides.joinToString(",")}\"\n")
        assertEquals(guides, result.header.epgUrls)
    }

    @Test
    fun pagesOfVideoSitesAreSkippedAndCounted() {
        val pages = listOf(
            "https://www.youtube.com/watch?v=abc",
            "https://YouTube.com/@channel/live",
            "http://m.youtube.com/live/abc?file=x.m3u8",
            "https://youtu.be/abc",
            "https://www.twitch.tv/somebody",
            "https://www.dailymotion.com/video/x1",
            "https://geo.dailymotion.com:443/player.html?video=x1",
        )
        val streams = listOf(
            "https://www.youtube.com/api/manifest/hls_variant/id/1/file/index.m3u8",
            "https://www.dailymotion.com/cdn/live/video/x1.m3u8?sec=1",
            "https://cdn.twitch.tv/clip.MP4",
            "https://notyoutube.com/watch",
            "https://youtube.com.example/live",
            "https://proxy.example/youtube.com/watch",
            "https://proxy.example/live?u=https://youtu.be/abc",
            "https://user:youtube.com@tv.example/live",
        )
        val (entries, result) = parse((pages + streams).joinToString("\n") { "#EXTINF:-1,Name\n$it" })
        assertEquals(streams, entries.map { it.url })
        assertEquals(pages.size, result.stats.webPages)
        assertEquals(0, result.stats.malformed)
    }

    @Test
    fun addressesForScreensHaveNoLogin() {
        assertEquals("http://tv.example:8080/xmltv.php", UrlRules.withoutLogin("http://tv.example:8080/xmltv.php?username=u&password=p"))
        assertEquals("https://tv.example/a", UrlRules.withoutLogin("https://u:p@tv.example/a#p"))
        assertEquals("http://tv.example", UrlRules.withoutLogin("http://tv.example?token=1"))
    }
}
