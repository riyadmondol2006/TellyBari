package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EpgMatcherTest {

    private val targets = listOf(
        EpgTarget(1, "BBCNews.uk@Africa", "BBC News Africa", "GB"),
        EpgTarget(2, "BBCNews.uk@Europe", "BBC News Europe", "GB"),
        EpgTarget(3, "ArirangTV.kr@SD", "Arirang TV", "KR"),
        EpgTarget(4, "Crime360.us@SD", "A&E Crime 360", "US"),
        EpgTarget(5, null, "4UV", "US"),
        EpgTarget(6, null, "Somoy TV", "BD"),
        EpgTarget(7, "CNN.us@SD", "CNN", "US"),
        EpgTarget(8, "Local.us@SD", "Local", "US"),
        EpgTarget(9, "Other.us@SD", "Local", "US"),
    )

    private fun ch(id: String, vararg names: String) = XmltvChannel(id, names.toList(), null)

    @Test
    fun exactIdIsCaseInsensitive() {
        val m = EpgMatcher(targets)
        m.declare(ch("bbcnews.UK@africa", "BBC News"))
        assertArrayEquals(longArrayOf(1), m.resolve("bbcnews.UK@africa"))
        assertEquals(1, m.matchCounts[EpgMatchKind.EXACT_ID])
    }

    @Test
    fun regionalFeedsDoNotBorrowEachOthersSchedules() {
        val m = EpgMatcher(targets)
        m.declare(ch("BBCNews.uk@NorthAmerica", "BBC News (North America)"))
        assertArrayEquals(longArrayOf(), m.resolve("BBCNews.uk@NorthAmerica"))
    }

    @Test
    fun feedlessGuideIdMatchesOurFeedsWhenNothingBetterExists() {
        val m = EpgMatcher(targets)
        m.declare(ch("BBCNews.uk", "BBC News"))
        m.declare(ch("BBCNews.uk@Europe", "BBC News Europe"))
        // Africa has no exact guide channel -> base id; Europe has its exact one.
        assertArrayEquals(longArrayOf(1), m.resolve("BBCNews.uk"))
        assertArrayEquals(longArrayOf(2), m.resolve("BBCNews.uk@Europe"))
    }

    @Test
    fun qualityVariantsMatch() {
        val m = EpgMatcher(targets)
        m.declare(ch("ArirangTV.kr@HD", "Arirang TV HD"))
        assertArrayEquals(longArrayOf(3), m.resolve("ArirangTV.kr@HD"))
        assertEquals(1, m.matchCounts[EpgMatchKind.QUALITY_VARIANT])
    }

    @Test
    fun nameAndCountryRequireCountryOnBothSidesAndNoAmbiguity() {
        val m = EpgMatcher(targets)
        // Guide id without a country: never matched by name.
        m.declare(ch("64149a3c238e21f260e7844c", "4UV"))
        // Guide channel with a country in its id and a matching normalised name.
        m.declare(ch("FourUV.us", "4UV (720p)"))
        // Somoy TV exists in BD in our list, but the guide says IN.
        m.declare(ch("Somoy.in", "Somoy TV"))
        // Two guide channels claim the same name+country -> ambiguous -> unused.
        m.declare(ch("LocalA.us", "Local"))
        m.declare(ch("LocalB.us", "Local"))
        assertArrayEquals(longArrayOf(), m.resolve("64149a3c238e21f260e7844c"))
        assertArrayEquals(longArrayOf(5), m.resolve("FourUV.us"))
        assertArrayEquals(longArrayOf(), m.resolve("Somoy.in"))
        assertArrayEquals(longArrayOf(), m.resolve("LocalA.us"))
        assertArrayEquals(longArrayOf(), m.resolve("LocalB.us"))
    }

    @Test
    fun eachChannelGetsOnlyItsStrongestGuideChannel() {
        val m = EpgMatcher(targets)
        m.declare(ch("Crime 360 by name.us", "A&E Crime 360"))
        m.declare(ch("Crime360.us@SD", "Something else"))
        assertArrayEquals(longArrayOf(), m.resolve("Crime 360 by name.us"))
        assertArrayEquals(longArrayOf(4), m.resolve("Crime360.us@SD"))
    }

    @Test
    fun undeclaredGuideChannelsUseIdRulesOnlyAndNeverStealAssignedChannels() {
        val m = EpgMatcher(targets)
        m.declare(ch("CNN.us@SD", "CNN"))
        m.finish()
        assertArrayEquals(longArrayOf(7), m.resolve("CNN.us@SD"))
        // Undeclared exact id for an already-assigned channel: ignored.
        assertArrayEquals(longArrayOf(), m.resolve("cnn.us@sd"))
        // Undeclared id for an unassigned channel: matched by id.
        assertArrayEquals(longArrayOf(4), m.resolve("Crime360.us@SD"))
        // No fuzzy matching.
        assertArrayEquals(longArrayOf(), m.resolve("Crime360"))
        assertArrayEquals(longArrayOf(), m.resolve("Crime36.us@SD"))
    }
}
