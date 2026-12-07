package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextTest {

    @Test
    fun foldsCaseDiacriticsAndPunctuation() {
        assertEquals("tele quebec", SearchText.fold("Télé-Québec"))
        assertEquals("strasse sat 1", SearchText.fold("STRASSE / Sat.1"))
        assertEquals("strasse", SearchText.fold("Straße"))
        assertEquals("cnn en espanol", SearchText.fold("CNN en Español"))
        assertEquals("1 1 international", SearchText.fold("1+1 International"))
        assertEquals("childrens tv", SearchText.fold("Children's TV"))
        assertEquals("a e crime 360", SearchText.fold("A&E Crime 360"))
        assertEquals("tv2 dk", SearchText.fold("  TV2 (DK)  "))
        assertEquals("istanbul", SearchText.fold("İstanbul"))
        assertEquals("lodz", SearchText.fold("Łódź"))
        assertEquals("", SearchText.fold("  !!! "))
    }

    @Test
    fun keepsBengaliAndOtherScriptsIntact() {
        val somoy = SearchText.fold("সময় টিভি")
        assertEquals(2, SearchText.tokens(somoy).size)
        assertTrue(somoy.startsWith(SearchText.fold("সময়")))
        // Bengali vowel signs (combining marks) are not stripped.
        assertEquals(SearchText.fold("চ্যানেল আই"), SearchText.fold("চ্যানেল আই"))
        assertTrue(SearchText.fold("চ্যানেল").length > "চনল".length)
        // Only Latin diacritics are removed; Cyrillic й keeps its breve.
        assertEquals("первый канал", SearchText.fold("Первый канал"))
        assertEquals("日本テレビ", SearchText.fold("日本テレビ"))
        assertEquals("ελληνικη", SearchText.fold("ΕΛΛΗΝΙΚΗ"))
    }

    @Test
    fun unicodeDigitsBecomeAscii() {
        assertEquals("12", SearchText.fold("১২"))
        assertEquals(12, SearchQuery("১২").number)
    }

    @Test
    fun ranking() {
        fun rank(q: String, number: Int, name: String, extra: String = "") =
            SearchQuery(q).rank(number, SearchText.fold(name), SearchText.fold(extra))

        assertEquals(MatchRank.NUMBER, rank("12", 12, "Somoy TV"))
        assertEquals(MatchRank.EXACT_NAME, rank("somoy tv", 5, "Somoy TV"))
        assertEquals(MatchRank.NAME_PREFIX, rank("somo", 5, "Somoy TV"))
        assertEquals(MatchRank.WORD_PREFIX, rank("tv som", 5, "Somoy TV"))
        // A word of the name counts like its start (TV review 3: "news" lists News 12+ and ABC News by number).
        assertEquals(MatchRank.NAME_PREFIX, rank("news", 5, "ABC News"))
        assertEquals(MatchRank.NAME_PREFIX, rank("news", 5, "News12+"))
        assertEquals(MatchRank.NAME_PREFIX, rank("tv", 5, "Somoy TV"))
        assertEquals("inside a word is not a word start", MatchRank.CONTAINS, rank("ews", 5, "ABC News"))
        assertEquals(MatchRank.WORD_PREFIX, rank("news bd", 5, "Somoy", "SomoyTV.bd news Bangladesh"))
        assertEquals(MatchRank.CONTAINS, rank("moy", 5, "Somoy TV"))
        assertEquals(MatchRank.NAME_PREFIX, rank("Télé", 5, "Tele Quebec"))
        assertEquals(MatchRank.WORD_PREFIX, rank("সময়", 5, "Ekattor", "সময় টিভি"))
        assertNull(rank("xyz", 5, "Somoy TV"))
        assertNull(rank("", 5, "Somoy TV"))
        assertNull(rank("13", 12, "Somoy TV"))
    }

    @Test
    fun queryLimits() {
        val q = SearchQuery("a b c d e f g h i j")
        assertEquals(SearchQuery.MAX_TOKENS, q.tokens.size)
        assertNull(SearchQuery("1234567").number)
        assertTrue(SearchQuery("   ").isEmpty)
    }
}
