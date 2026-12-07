package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelMetadataTest {

    @Test
    fun cleanRemovesQualityAndFlags() {
        val c = ChannelNames.clean("Arirang TV HD (1080p) [Not 24/7]")
        assertEquals("Arirang TV HD", c.name)
        assertEquals("1080p", c.qualityLabel)
        assertTrue(c.isNot24x7)
        assertFalse(c.isGeoBlocked)

        val g = ChannelNames.clean("Al Jazeera Documentary (1080p) [Geo-blocked]")
        assertEquals("Al Jazeera Documentary", g.name)
        assertTrue(g.isGeoBlocked)

        val both = ChannelNames.clean("Adult Swim (1080p) [Not 24/7;Geo-blocked]")
        assertEquals("Adult Swim", both.name)
        assertTrue(both.isGeoBlocked && both.isNot24x7)

        assertEquals("576i", ChannelNames.clean("Channel (576i)").qualityLabel)
        assertEquals("4K", ChannelNames.clean("Nature (4K)").qualityLabel)
    }

    @Test
    fun cleanKeepsMeaningfulParenthesesAndUnknownBrackets() {
        val c = ChannelNames.clean("CNA (Singapore) (1080p) [Geo-blocked]")
        assertEquals("CNA (Singapore)", c.name)
        assertEquals("Pluto TV (United States)", ChannelNames.clean("Pluto TV (United States)").name)
        assertEquals("Movies [FAST]", ChannelNames.clean("Movies [FAST]").name)
        val plain = ChannelNames.clean("  00s   Replay ")
        assertEquals("00s Replay", plain.name)
        assertNull(plain.qualityLabel)
        assertFalse(plain.isGeoBlocked || plain.isNot24x7)
    }

    @Test
    fun cleanKeepsBengali() {
        val c = ChannelNames.clean("সময় টিভি (720p)")
        assertEquals("সময় টিভি", c.name)
        assertEquals("720p", c.qualityLabel)
    }

    @Test
    fun qualityHeight() {
        assertEquals(720, ChannelNames.qualityHeight("720p"))
        assertEquals(1080, ChannelNames.qualityHeight("1080i"))
        assertEquals(2160, ChannelNames.qualityHeight("4K"))
        assertNull(ChannelNames.qualityHeight(null))
    }

    @Test
    fun countryFromTvgIdUsesPartAfterLastDotBeforeAt() {
        assertEquals("GB", Countries.fromTvgId("BBCNews.uk@Africa"))
        assertEquals("RU", Countries.fromTvgId("Zvezda.ru@HD"))
        assertEquals("BD", Countries.fromTvgId("SomoyTV.bd"))
        assertEquals("XK", Countries.fromTvgId("RTK1.xk@SD"))
        assertEquals("US", Countries.fromTvgId("Some.Name.With.Dots.us@SD"))
        assertNull(Countries.fromTvgId("CNN"))
        assertNull(Countries.fromTvgId("Foo.zz@SD"))
        assertNull(Countries.fromTvgId("Foo.usa"))
        assertNull(Countries.fromTvgId("64149a3c238e21f260e7844c"))
        assertNull(Countries.fromTvgId(""))
    }

    @Test
    fun countryAttributeAndDisplayName() {
        assertEquals("US", Countries.fromAttribute("us;ca"))
        assertEquals("CA", Countries.fromAttribute("XX, CA"))
        assertNull(Countries.fromAttribute("Int"))
        assertEquals("Bangladesh", Countries.displayName("BD"))
        assertEquals("United Kingdom", Countries.displayName("uk"))
        assertNull(Countries.displayName("ZZ"))
    }

    @Test
    fun categoriesFromGroupTitle() {
        assertEquals(listOf("animation", "kids"), Categories.fromGroupTitle("Animation;Kids"))
        assertEquals(emptyList<String>(), Categories.fromGroupTitle("Undefined"))
        assertEquals(listOf("news"), Categories.fromGroupTitle(" News ; undefined ;NEWS"))
        assertEquals(emptyList<String>(), Categories.fromGroupTitle(null))
        assertEquals(emptyList<String>(), Categories.fromGroupTitle(" ; "))
    }

    @Test
    fun languagesFromNamesAndCodes() {
        assertEquals("ben", Languages.codeForEnglishName("Bengali"))
        assertEquals("pan", Languages.codeForEnglishName("Panjabi"))
        assertEquals("eng", Languages.codeForEnglishName("english"))
        assertNull(Languages.codeForEnglishName("Undefined"))
        assertNull(Languages.codeForEnglishName("Undetermined"))
        assertNull(Languages.codeForEnglishName("Klingonish"))
        assertEquals("ben", Languages.normalizeCode("bn"))
        assertEquals("eng", Languages.normalizeCode("ENG"))
        assertNull(Languages.normalizeCode("und"))
        assertEquals(listOf("eng", "ben"), Languages.fromAttribute("English;bn;eng"))
    }

    @Test
    fun keysUseFullTvgIdButMergeQualityFeeds() {
        assertEquals("bbcnews.uk@africa", ChannelKeys.forChannel("BBCNews.uk@Africa", "BBC News Africa", "GB"))
        assertEquals("arirangtv.kr", ChannelKeys.forChannel("ArirangTV.kr@SD", "Arirang TV", "KR"))
        assertEquals("arirangtv.kr", ChannelKeys.forChannel("ArirangTV.kr@HD", "Arirang TV HD", "KR"))
        assertEquals("aljazeera.qa@english", ChannelKeys.forChannel("AlJazeera.qa@EnglishHD", "x", null))
        assertEquals("aljazeera.qa@english", ChannelKeys.forChannel("AlJazeera.qa@English", "x", null))
        assertEquals("fox.us@kttv", ChannelKeys.forChannel("Fox.us@KTTV", "x", null))
        assertEquals("bbcnews.uk@ukhd", ChannelKeys.forChannel("BBCNews.uk@UKHD", "x", null))
        assertEquals("cnn", ChannelKeys.forChannel("CNN", "CNN", null))
        assertEquals("name:somoy tv|bd", ChannelKeys.forChannel(null, "Somoy TV!", "BD"))
        assertEquals("name:somoy tv|", ChannelKeys.forChannel("  ", "Somoy  TV", null))
        assertEquals("name:সময় টিভি|bd", ChannelKeys.forChannel(null, "সময় টিভি", "BD"))
        assertTrue(ChannelKeys.isQualityFeed("HD"))
        assertTrue(ChannelKeys.isQualityFeed("sd"))
        assertFalse(ChannelKeys.isQualityFeed("East"))
        assertFalse(ChannelKeys.isQualityFeed(null))
    }
}
