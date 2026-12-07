package com.riyadm.tellybari.core.parsing

import java.text.Normalizer

/**
 * Search normalisation shared by indexing (data layer) and querying.
 *
 * [fold]: lowercase, Latin diacritics removed (é -> e, ß -> ss), all Unicode decimal digits mapped to ASCII
 * (Bengali ১২ -> 12), punctuation/symbols turned into single spaces, apostrophes removed. Bengali and every other
 * script keep their letters and combining signs, so "সময় টিভি" still matches "সময়".
 */
object SearchText {

    fun fold(input: String): String {
        if (input.isEmpty()) return ""
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        val out = StringBuilder(nfd.length)
        var previousBaseIsLatin = false
        var pendingSpace = false
        var i = 0
        while (i < nfd.length) {
            val cp = nfd.codePointAt(i)
            i += Character.charCount(cp)
            val type = Character.getType(cp)
            val isMark = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
            if (isMark) {
                // Drop diacritics on Latin letters; keep vowel signs etc. of other scripts.
                if (!previousBaseIsLatin && out.isNotEmpty() && !pendingSpace) out.appendCodePoint(cp)
                continue
            }
            if (cp == '\''.code || cp == '’'.code || cp == 'ʼ'.code || cp == '`'.code) continue
            if (Character.isLetterOrDigit(cp)) {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
                previousBaseIsLatin = Character.UnicodeScript.of(cp) == Character.UnicodeScript.LATIN
                if (Character.isDigit(cp)) {
                    val d = Character.digit(cp, 10)
                    if (d >= 0) out.append(('0'.code + d).toChar()) else out.appendCodePoint(cp)
                } else {
                    appendLowerLetter(out, cp)
                }
            } else {
                pendingSpace = true
                previousBaseIsLatin = false
            }
        }
        return Normalizer.normalize(out, Normalizer.Form.NFC)
    }

    private fun appendLowerLetter(out: StringBuilder, cp: Int) {
        when (cp) {
            'ß'.code, 'ẞ'.code -> out.append("ss")
            'æ'.code, 'Æ'.code -> out.append("ae")
            'œ'.code, 'Œ'.code -> out.append("oe")
            'ø'.code, 'Ø'.code -> out.append('o')
            'đ'.code, 'Đ'.code, 'ð'.code, 'Ð'.code -> out.append('d')
            'ł'.code, 'Ł'.code -> out.append('l')
            'ı'.code -> out.append('i')
            'þ'.code, 'Þ'.code -> out.append("th")
            else -> out.appendCodePoint(Character.toLowerCase(cp))
        }
    }

    /** Space separated tokens of an already folded string. */
    fun tokens(folded: String): List<String> = if (folded.isEmpty()) emptyList() else folded.split(' ').filter { it.isNotEmpty() }
}

/**
 * How well a channel matched a query; lower ordinal = better. [NAME_PREFIX]: the query begins the name or any word of
 * it ("news" in "News 12+" and in "ABC News" alike), so such channels are listed together by channel number.
 * [WORD_PREFIX]: every query word begins some word of the name, tvg-id, country or categories.
 */
enum class MatchRank { NUMBER, EXACT_NAME, NAME_PREFIX, WORD_PREFIX, CONTAINS }

/**
 * A prepared search query. Matching rules (mirrored by the SQL in :core:data):
 * - [number]: the query is only digits and equals the channel number;
 * - every query token is a prefix of some token of the haystack (name, tvg-id, country, categories);
 * - or the whole folded query occurs inside the folded name.
 * Ranking: exact number, exact name, the query beginning the name or a word of it, word prefix, contains; channels of
 * equal rank are listed by channel number (the order of the remote).
 */
class SearchQuery(raw: String) {
    val folded: String = SearchText.fold(raw.take(MAX_QUERY_LENGTH))
    val tokens: List<String> = SearchText.tokens(folded).take(MAX_TOKENS)
    val number: Int? = folded.takeIf { it.isNotEmpty() && it.length <= 6 && it.all { c -> c in '0'..'9' } }?.toIntOrNull()
    val isEmpty: Boolean get() = tokens.isEmpty()

    /** Rank of a channel for this query, or null when it does not match. Inputs must be folded with [SearchText.fold]. */
    fun rank(channelNumber: Int, foldedName: String, foldedHaystack: String): MatchRank? {
        if (isEmpty) return null
        if (number != null && number == channelNumber) return MatchRank.NUMBER
        if (foldedName == folded) return MatchRank.EXACT_NAME
        if (foldedName.startsWith(folded) || " $foldedName".contains(" $folded")) return MatchRank.NAME_PREFIX
        val haystackTokens = SearchText.tokens(foldedName) + SearchText.tokens(foldedHaystack)
        if (tokens.all { q -> haystackTokens.any { it.startsWith(q) } }) return MatchRank.WORD_PREFIX
        if (foldedName.contains(folded)) return MatchRank.CONTAINS
        return null
    }

    companion object {
        const val MAX_QUERY_LENGTH = 100
        const val MAX_TOKENS = 6
    }
}
