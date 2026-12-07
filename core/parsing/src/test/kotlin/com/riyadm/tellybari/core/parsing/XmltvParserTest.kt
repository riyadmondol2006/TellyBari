package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayInputStream
import java.time.Instant

class XmltvParserTest {

    private fun parse(
        xml: String,
        filter: XmltvProgrammeFilter = XmltvProgrammeFilter { _, _, _ -> true },
        limits: XmltvLimits = XmltvLimits(),
        languages: List<String> = emptyList(),
    ): Triple<List<XmltvChannel>, List<XmltvProgramme>, XmltvStats> {
        val channels = ArrayList<XmltvChannel>()
        val programmes = ArrayList<XmltvProgramme>()
        val stats = XmltvParser(limits).parse(
            KXmlParser(),
            ByteArrayInputStream(xml.toByteArray()),
            filter,
            languages,
            onChannel = { channels += it },
            onProgramme = { programmes += it },
        )
        return Triple(channels, programmes, stats)
    }

    private fun millis(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun timeFormats() {
        assertEquals(millis("2026-12-06T00:00:00Z"), XmltvTime.parse("20261206000000 +0000"))
        assertEquals(millis("2026-12-06T04:30:00Z"), XmltvTime.parse("20261206063000 +0200"))
        assertEquals(millis("2026-12-06T11:00:00Z"), XmltvTime.parse("20261206060000 -0500"))
        assertEquals(millis("2026-12-06T00:00:00Z"), XmltvTime.parse("20261206053000 +05:30"))
        // Missing offset means UTC.
        assertEquals(millis("2026-12-06T06:30:00Z"), XmltvTime.parse("20261206063000"))
        assertEquals(millis("2026-12-06T06:30:00Z"), XmltvTime.parse("202612060630"))
        assertEquals(millis("2026-12-06T00:00:00Z"), XmltvTime.parse("20261206"))
        assertNull(XmltvTime.parse("2026120"))
        assertNull(XmltvTime.parse("20261306000000 +0000"))
        assertNull(XmltvTime.parse("20261206000000 +2500"))
        assertNull(XmltvTime.parse("20261206000000 EST"))
        assertNull(XmltvTime.parse(""))
    }

    @Test
    fun realGuideExcerpt() {
        val xml = javaClass.getResourceAsStream("/fixtures/kanya-us-guide-excerpt.xml")!!.readBytes().decodeToString()
        val (channels, programmes, stats) = parse(xml)
        assertEquals(4, channels.size)
        assertEquals(listOf("A&E Crime 360"), channels.first { it.id == "Crime360.us@SD" }.displayNames)
        assertEquals("https://i.imgur.com/IjtaG1m.png", channels.first { it.id == "Crime360.us@SD" }.iconUrl)
        assertNull(channels.first { it.id == "64149a3c238e21f260e7844c" }.iconUrl)
        assertEquals(16, stats.programmes)
        assertEquals(16, programmes.size)

        val first = programmes.first()
        assertEquals("BBCNews.uk@Africa", first.channelId)
        assertEquals("BBC News", first.title)
        assertEquals(millis("2026-12-06T00:00:00Z"), first.startMillis)
        assertEquals(millis("2026-12-06T04:30:00Z"), first.stopMillis)
        // Placeholder text and a subtitle identical to the title are treated as absent.
        assertNull(first.subtitle)
        assertNull(first.description)
        assertNull(first.category)

        val second = programmes[1]
        assertEquals("Clive Myrie's African Adventure", second.title)
        assertEquals("Tangier", second.subtitle)
        assertTrue(second.description!!.startsWith("On Morocco's northern tip"))
        assertEquals("News & Information", second.category)
        assertTrue(second.iconUrl!!.startsWith("https://images.pluto.tv/"))
    }

    @Test
    fun filterSkipsUnwantedProgrammesWithoutReadingThem() {
        val xml = """
            <tv>
              <programme start="20261206000000 +0000" stop="20261206010000 +0000" channel="a"><title>A1</title></programme>
              <programme start="20261206000000 +0000" stop="20261206010000 +0000" channel="b"><title>B1</title></programme>
              <programme start="20261210000000 +0000" stop="20261210010000 +0000" channel="a"><title>Late</title></programme>
            </tv>
        """.trimIndent()
        val until = millis("2026-12-08T00:00:00Z")
        val (_, programmes, stats) = parse(xml, XmltvProgrammeFilter { ch, start, _ -> ch == "a" && start < until })
        assertEquals(listOf("A1"), programmes.map { it.title })
        assertEquals(2, stats.filtered)
    }

    @Test
    fun missingStopUsesNextProgrammeOfSameChannelAndNeverInventsEnds() {
        val xml = """
            <tv>
              <programme start="20261206000000 +0000" channel="a"><title>First</title></programme>
              <programme start="20261206000000 +0000" stop="20261206020000 +0000" channel="b"><title>Other</title></programme>
              <programme start="20261206013000 +0000" channel="a"><title>Second</title></programme>
            </tv>
        """.trimIndent()
        val (_, programmes, stats) = parse(xml)
        val first = programmes.first { it.title == "First" }
        assertEquals(millis("2026-12-06T01:30:00Z"), first.stopMillis)
        assertTrue(programmes.none { it.title == "Second" })
        assertEquals(1, stats.invalid)
    }

    @Test
    fun invalidProgrammesAreCountedNotThrown() {
        val xml = """
            <tv>
              <programme start="bad" stop="20261206010000 +0000" channel="a"><title>Bad start</title></programme>
              <programme start="20261206010000 +0000" stop="20261206000000 +0000" channel="a"><title>Negative</title></programme>
              <programme start="20261206000000 +0000" stop="20261206010000 +0000" channel="a"></programme>
              <programme start="20261206000000 +0000" stop="20261206010000 +0000"><title>No channel</title></programme>
              <programme start="20261206000000 +0000" stop="20261206010000 +0000" channel="a"><title>Good</title><unknown><x>y</x></unknown></programme>
              <channel><display-name>No id</display-name></channel>
            </tv>
        """.trimIndent()
        val (channels, programmes, stats) = parse(xml)
        assertEquals(listOf("Good"), programmes.map { it.title })
        assertEquals(4, stats.invalid)
        assertEquals(0, channels.size)
    }

    @Test
    fun textLimitsAndPreferredLanguage() {
        val longDesc = "d".repeat(5000)
        val xml = """
            <tv><programme start="20261206000000" stop="20261206010000" channel="a">
              <title lang="fr">Titre</title><title lang="en">Title</title><desc>$longDesc</desc>
            </programme></tv>
        """.trimIndent()
        val (_, programmes, _) = parse(xml, limits = XmltvLimits(maxDescriptionLength = 100), languages = listOf("en"))
        assertEquals("Title", programmes.single().title)
        assertEquals(100, programmes.single().description!!.length)
        val (_, noPref, _) = parse(xml)
        assertEquals("Titre", noPref.single().title)
    }

    @Test
    fun programmeLimitTruncates() {
        val xml = buildString {
            append("<tv>")
            repeat(10) { append("<programme start=\"202612060${it}0000\" stop=\"202612060${it}3000\" channel=\"a\"><title>P$it</title></programme>") }
            append("</tv>")
        }
        val (_, programmes, stats) = parse(xml, limits = XmltvLimits(maxProgrammes = 3))
        assertEquals(3, programmes.size)
        assertTrue(stats.truncated)
    }

    @Test
    fun rejectsInlineDtdAndEntityDeclarations() {
        val billionLaughs = """
            <?xml version="1.0"?>
            <!DOCTYPE tv [
              <!ENTITY lol "lol">
              <!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
              <!ENTITY lol3 "&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;&lol2;">
            ]>
            <tv><programme start="20261206000000" stop="20261206010000" channel="a"><title>&lol3;</title></programme></tv>
        """.trimIndent()
        assertRejected(billionLaughs)

        val xxe = """
            <?xml version="1.0"?>
            <!DOCTYPE tv [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <tv><programme start="20261206000000" stop="20261206010000" channel="a"><title>&xxe;</title></programme></tv>
        """.trimIndent()
        assertRejected(xxe)
    }

    @Test
    fun plainDoctypeWithoutInternalSubsetIsAccepted() {
        val xml = "<?xml version=\"1.0\"?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv><programme start=\"20261206000000\" " +
            "stop=\"20261206010000\" channel=\"a\"><title>Ok &amp; fine</title></programme></tv>"
        val (_, programmes, _) = parse(xml)
        assertEquals("Ok & fine", programmes.single().title)
    }

    @Test
    fun truncatedDocumentsAreRejected() {
        assertRejected("<tv><channel id=\"a\"><display-name>A</display-name></channel>")
        assertRejected("<tv><programme start=\"20261206000000\" stop=\"20261206010000\" channel=\"a\"><title>Cut")
        // Even when the cut-off programme would have been filtered out.
        try {
            parse(
                "<tv><programme start=\"20261206000000\" stop=\"20261206010000\" channel=\"x\"><title>Cut",
                XmltvProgrammeFilter { _, _, _ -> false },
            )
            fail("truncated document accepted")
        } catch (e: XmltvRejectedException) {
            // expected
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            // expected
        }
    }

    @Test
    fun wrongRootIsRejected() {
        assertRejected("<html><body/></html>")
    }

    @Test
    fun undefinedEntityFailsInsteadOfExpanding() {
        try {
            parse("<tv><programme start=\"20261206000000\" stop=\"20261206010000\" channel=\"a\"><title>&undefined;</title></programme></tv>")
            fail("expected a parse error")
        } catch (e: Exception) {
            // Any parser error is acceptable; nothing may be expanded or fetched.
        }
    }

    private fun assertRejected(xml: String) {
        try {
            val (_, programmes, _) = parse(xml)
            fail("document was accepted with ${programmes.size} programmes")
        } catch (e: XmltvRejectedException) {
            // expected
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            // Also acceptable: the parser refused the document itself.
        }
    }
}
