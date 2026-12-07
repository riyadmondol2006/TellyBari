package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStreamReader
import java.io.StringReader

class PlaylistAssemblerTest {

    private fun assemble(text: String): Pair<AssembledPlaylist, M3uParseResult> {
        val assembler = PlaylistAssembler()
        val result = M3uParser().parse(StringReader(text)) { assembler.add(it) }
        return assembler.build() to result
    }

    @Test
    fun qualityVariantsBecomeAlternativeStreamsButRegionalFeedsStaySeparate() {
        val (playlist, _) = assemble(
            """
            #EXTM3U
            #EXTINF:-1 tvg-id="ArirangTV.kr@SD" group-title="General;News",Arirang TV (1080p)
            http://a.example/sd.m3u8
            #EXTINF:-1 tvg-id="BBCNews.uk@Africa" group-title="News",BBC News Africa (1080p)
            https://b.example/africa.mpd
            #EXTINF:-1 tvg-id="ArirangTV.kr@HD" group-title="General;News",Arirang TV HD (720p) [Geo-blocked]
            https://a.example/hd.m3u8
            #EXTINF:-1 tvg-id="BBCNews.uk@Europe" group-title="News",BBC News Europe (576p)
            http://b.example/europe.m3u8
            """.trimIndent(),
        )
        assertEquals(listOf("arirangtv.kr", "bbcnews.uk@africa", "bbcnews.uk@europe"), playlist.channels.map { it.key })
        val arirang = playlist.channels[0]
        assertEquals("Arirang TV", arirang.name)
        assertEquals("ArirangTV.kr@SD", arirang.tvgId)
        assertEquals("KR", arirang.countryCode)
        assertEquals(listOf("general", "news"), arirang.categories)
        assertEquals(listOf("http://a.example/sd.m3u8", "https://a.example/hd.m3u8"), arirang.streams.map { it.url })
        assertEquals("1080p", arirang.qualityLabel)
        assertFalse("only one of two streams is geo-blocked", arirang.isGeoBlocked)
        assertTrue(arirang.streams[1].isGeoBlocked)
        assertEquals(0, arirang.order)
        assertEquals("GB", playlist.channels[1].countryCode)
    }

    @Test
    fun exactDuplicateUrlsAreDropped() {
        val (playlist, _) = assemble(
            """
            #EXTINF:-1 tvg-id="A.us@SD",A
            https://x.example/1
            #EXTINF:-1 tvg-id="B.us@SD",B
            https://x.example/1
            #EXTINF:-1 tvg-id="A.us@SD",A again
            https://x.example/2
            """.trimIndent(),
        )
        assertEquals(1, playlist.duplicateUrls)
        assertEquals(listOf("a.us"), playlist.channels.map { it.key })
        assertEquals(2, playlist.channels.single().streams.size)
    }

    @Test
    fun channelsWithoutTvgIdGroupByNameAndCountry() {
        val (playlist, _) = assemble(
            """
            #EXTINF:-1 tvg-country="BD",Somoy TV (720p)
            https://x.example/1
            #EXTINF:-1 tvg-country="BD",Somoy TV [Not 24/7]
            https://x.example/2
            #EXTINF:-1 tvg-country="IN",Somoy TV
            https://x.example/3
            #EXTINF:-1 tvg-name="Fallback Name",
            https://x.example/4
            #EXTINF:-1,
            https://x.example/5
            """.trimIndent(),
        )
        assertEquals(listOf("name:somoy tv|bd", "name:somoy tv|in", "name:fallback name|"), playlist.channels.map { it.key })
        assertEquals(2, playlist.channels[0].streams.size)
        assertFalse(playlist.channels[0].isNot24x7)
        assertEquals(1, playlist.unnamed)
    }

    @Test
    fun undefinedGroupGivesNoCategoriesAndUnknownMetadataStaysNull() {
        val (playlist, _) = assemble("#EXTINF:-1 group-title=\"Undefined\",Mystery\nhttps://x.example/m\n")
        val c = playlist.channels.single()
        assertEquals(emptyList<String>(), c.categories)
        assertNull(c.countryCode)
        assertNull(c.logoUrl)
        assertNull(c.qualityLabel)
        assertNull(c.tvgId)
        assertEquals(emptyList<String>(), c.languages)
    }

    @Test
    fun realIptvOrgExcerpt() {
        val assembler = PlaylistAssembler()
        val stream = javaClass.getResourceAsStream("/fixtures/iptv-org-index-excerpt.m3u")!!
        val result = InputStreamReader(stream, Charsets.UTF_8).use { M3uParser().parse(it) { e -> assembler.add(e) } }
        val playlist = assembler.build()

        assertEquals(listOf("https://epg.kanya.io/us/guide.xml.gz"), result.header.epgUrls)
        // 20 #EXTINF entries: 1 rtmp + 1 srt are unsupported, the rest are accepted.
        assertEquals(18, result.stats.entries)
        assertEquals(mapOf("rtmp" to 1, "srt" to 1), result.stats.unsupportedSchemes)
        assertEquals(0, result.stats.malformed)

        val byKey = playlist.channels.associateBy { it.key }
        // Arirang SD+HD and Al Jazeera English/EnglishHD are quality variants; BBC regional feeds are not.
        assertEquals(16, playlist.channels.size)
        assertEquals(2, byKey.getValue("arirangtv.kr").streams.size)
        assertEquals(2, byKey.getValue("aljazeera.qa@english").streams.size)
        assertTrue("bbcnews.uk@africa" in byKey && "bbcnews.uk@europe" in byKey)

        val adultSwim = byKey.getValue("adultswim.us@east")
        assertEquals("Adult Swim", adultSwim.name)
        assertTrue(adultSwim.isGeoBlocked && adultSwim.isNot24x7)

        val cvr = byKey.getValue("cvromspiritual.in")
        assertTrue(cvr.streams.single().userAgent!!.startsWith("Mozilla/5.0 (Windows NT 10.0"))

        val twoM = byKey.getValue("2mmonde.ma")
        assertEquals("http://www.radio2m.ma/", twoM.streams.single().referrer)
        assertEquals("MA", twoM.countryCode)

        assertEquals(listOf("animation", "kids"), byKey.getValue("cartooncartoons.us").categories)
        assertEquals(emptyList<String>(), byKey.getValue("afortunadastv.es").categories)
        assertEquals("BD", byKey.getValue("dbcnews.bd").countryCode)
        assertEquals("480p", byKey.getValue("dbcnews.bd").qualityLabel)
        assertEquals("GB", byKey.getValue("bbcnews.uk@africa").countryCode)
        assertTrue(byKey.getValue("qazaqstaninternational.kz").logoUrl!!.endsWith("g=centeralt="))
    }
}
