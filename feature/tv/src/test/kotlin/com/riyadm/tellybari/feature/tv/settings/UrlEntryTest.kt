package com.riyadm.tellybari.feature.tv.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** The add-list dialog's address field: pre-filled "https://", typed or pasted schemes, scheme-less addresses. */
class UrlEntryTest {
    @Test
    fun typingAfterThePrefilledSchemeKeepsIt() {
        assertEquals("https://example.com/list.m3u", withoutRepeatedScheme("https://example.com/list.m3u"))
        assertEquals("https://", withoutRepeatedScheme("https://"))
    }

    @Test
    fun aPastedOrTypedSchemeAfterThePrefilledOneIsNotDuplicated() {
        assertEquals("https://example.com", withoutRepeatedScheme("https://https://example.com"))
        assertEquals("http://example.com", withoutRepeatedScheme("https://http://example.com"))
        assertEquals("http://example.com", withoutRepeatedScheme("HTTPS://http://example.com"))
        assertEquals("https://a.b", withoutRepeatedScheme("https://https://https://a.b"))
    }

    @Test
    fun saveCompletesSchemeLessAddressesAsHttps() {
        assertEquals("https://example.com/tv.m3u", completeUrl("example.com/tv.m3u"))
        assertEquals("https://example.com/tv.m3u", completeUrl("  example.com/tv.m3u  "))
        assertEquals("https://example.com", completeUrl("//example.com"))
        assertEquals("http://example.com", completeUrl("http://example.com"))
        assertEquals("https://example.com", completeUrl("https://https://example.com"))
    }

    @Test
    fun nothingTypedIsEmpty_andOtherSchemesAreLeftForValidation() {
        assertEquals("", completeUrl("https://"))
        assertEquals("", completeUrl("   "))
        // Rejected later by the ViewModel's http/https allowlist, never silently rewritten.
        assertEquals("ftp://example.com", completeUrl("ftp://example.com"))
    }
}
