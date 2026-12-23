package com.riyadm.tellybari.core.parsing

import java.io.Reader

/** Safety limits for untrusted playlists. Exceeding a limit skips (and counts) data; it never throws. */
data class M3uLimits(
    /** Longer lines are dropped (an #EXTINF line that is too long drops its whole entry). */
    val maxLineLength: Int = 16 * 1024,
    /** Parsing stops after this many accepted entries; [M3uStats.truncated] is then true. */
    val maxEntries: Int = 100_000,
    val maxAttributeValueLength: Int = 2_048,
    val maxNameLength: Int = 512,
    val maxHttpOptionLength: Int = 512,
    val maxAttributesPerEntry: Int = 32,
)

/** Attributes of the `#EXTM3U` line. [epgUrls] combines x-tvg-url / url-tvg / tvg-url (comma separated, http(s) only). */
data class M3uHeader(
    val attributes: Map<String, String> = emptyMap(),
    val epgUrls: List<String> = emptyList(),
)

/** One playlist entry exactly as declared. Attribute keys are lowercase; values are trimmed. */
data class M3uEntry(
    /** 0-based position among accepted entries (playlist order). */
    val index: Int,
    val url: String,
    /** Text after the attribute list of #EXTINF, untouched (may still contain "(720p)" etc.). Empty when absent. */
    val rawName: String,
    val attributes: Map<String, String>,
    /** Value of a preceding #EXTGRP line, if any. */
    val extGroup: String? = null,
    /** From #EXTVLCOPT:http-user-agent, falling back to the http-user-agent attribute. */
    val userAgent: String? = null,
    /** From #EXTVLCOPT:http-referrer, falling back to the http-referrer attribute. */
    val referrer: String? = null,
) {
    val tvgId: String? get() = attributes["tvg-id"]?.takeIf { it.isNotBlank() }
    val tvgName: String? get() = attributes["tvg-name"]?.takeIf { it.isNotBlank() }
    val tvgLogo: String? get() = attributes["tvg-logo"]?.takeIf { it.isNotBlank() }
    val groupTitle: String? get() = attributes["group-title"]?.takeIf { it.isNotBlank() } ?: extGroup
}

/** What the parser saw. All counts are exact; nothing is estimated. */
data class M3uStats(
    val entries: Int,
    /** Entries skipped because they were broken: #EXTINF without URL, invalid URL, over-long line, no usable name. */
    val malformed: Int,
    /** Skipped entries with a non-http(s) scheme, by lowercase scheme (e.g. "rtmp" -> 12). */
    val unsupportedSchemes: Map<String, Int>,
    val linesTooLong: Int,
    /** True when [M3uLimits.maxEntries] was reached and the rest of the input was not read. */
    val truncated: Boolean,
    val sawHeader: Boolean,
    /** Skipped links to web pages of video sites; see [UrlRules.isVideoSitePage]. */
    val webPages: Int = 0,
) {
    val unsupported: Int get() = unsupportedSchemes.values.sum()
}

data class M3uParseResult(val header: M3uHeader, val stats: M3uStats)

/**
 * Streaming M3U/M3U8 parser. Reads line by line from a [Reader] (never the whole file into one string) and
 * reports every accepted entry through a callback, so callers control memory.
 *
 * Handles: UTF-8 BOM, CRLF/CR/LF, blank and garbage lines, quoted/unquoted attributes, commas inside quotes,
 * #EXTVLCOPT user-agent/referrer (including the doubled `#EXTVLCOPT:http-user-agent=#EXTVLCOPT:...` form seen in
 * the wild), #EXTGRP, entries without URL, non-http(s) schemes and pages of video sites (skipped and counted).
 */
class M3uParser(private val limits: M3uLimits = M3uLimits()) {

    fun parse(reader: Reader, onEntry: (M3uEntry) -> Unit): M3uParseResult {
        val lines = BoundedLineReader(reader, limits.maxLineLength)
        val headerAttrs = LinkedHashMap<String, String>()
        val epgUrls = LinkedHashSet<String>()
        var sawHeader = false

        var accepted = 0
        var malformed = 0
        var linesTooLong = 0
        val unsupported = HashMap<String, Int>()
        var webPages = 0
        var truncated = false

        // Pending state for the entry being assembled.
        var pendingAttrs: Map<String, String>? = null
        var pendingName = ""
        var pendingGroup: String? = null
        var pendingUa: String? = null
        var pendingRef: String? = null
        var discardNextUrl = false

        fun resetPending() {
            pendingAttrs = null
            pendingName = ""
            pendingGroup = null
            pendingUa = null
            pendingRef = null
        }

        var first = true
        while (true) {
            var line = lines.readLine() ?: break
            if (first) {
                first = false
                if (line.startsWith('﻿')) line = line.substring(1)
            }
            if (lines.lastLineTooLong) {
                linesTooLong++
                if (line.startsWith("#EXTINF", ignoreCase = true)) {
                    if (pendingAttrs != null) malformed++
                    resetPending()
                    discardNextUrl = true
                } else if (!line.startsWith("#")) {
                    if (line.isNotBlank()) malformed++
                    resetPending()
                    discardNextUrl = false
                }
                continue
            }
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            if (trimmed[0] == '#') {
                when {
                    trimmed.startsWith("#EXTM3U", ignoreCase = true) -> {
                        sawHeader = true
                        val attrs = LinkedHashMap<String, String>()
                        // One value can list many guides; cutting it would leave half an address at the end.
                        AttributeParser.parse(trimmed, 7, attrs, limits.maxLineLength, limits.maxAttributesPerEntry)
                        for ((k, v) in attrs) headerAttrs.putIfAbsent(k, v)
                        for (key in EPG_HEADER_KEYS) {
                            attrs[key]?.split(',')?.forEach { candidate ->
                                val url = candidate.trim()
                                if (UrlRules.isHttpUrl(url)) epgUrls += url
                            }
                        }
                    }
                    trimmed.startsWith("#EXTINF", ignoreCase = true) -> {
                        if (pendingAttrs != null) {
                            // Previous #EXTINF never got a URL. Its options belonged to it.
                            malformed++
                            resetPending()
                        }
                        discardNextUrl = false
                        val colon = trimmed.indexOf(':')
                        val attrs = LinkedHashMap<String, String>()
                        val nameStart = if (colon < 0) {
                            -1
                        } else {
                            AttributeParser.parse(trimmed, colon + 1, attrs, limits.maxAttributeValueLength, limits.maxAttributesPerEntry)
                        }
                        pendingAttrs = attrs
                        pendingName = if (nameStart >= 0) trimmed.substring(nameStart + 1).trim().take(limits.maxNameLength) else ""
                    }
                    trimmed.startsWith("#EXTVLCOPT", ignoreCase = true) -> {
                        val opt = parseVlcOpt(trimmed)
                        if (opt != null) {
                            when (opt.first) {
                                "http-user-agent" -> pendingUa = opt.second
                                "http-referrer", "http-referer" -> pendingRef = opt.second
                            }
                        }
                    }
                    trimmed.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        pendingGroup = trimmed.substring(8).trim().take(limits.maxAttributeValueLength).ifEmpty { null }
                    }
                    else -> Unit // Comments and unsupported directives are ignored.
                }
                continue
            }

            // A URL line.
            if (discardNextUrl) {
                discardNextUrl = false
                resetPending()
                malformed++
                continue
            }
            val url = trimmed
            val scheme = UrlRules.schemeOf(url)
            if (scheme != null && scheme != "http" && scheme != "https") {
                unsupported[scheme] = (unsupported[scheme] ?: 0) + 1
                resetPending()
                continue
            }
            if (!UrlRules.isHttpUrl(url)) {
                malformed++
                resetPending()
                continue
            }
            if (UrlRules.isVideoSitePage(url)) {
                webPages++
                resetPending()
                continue
            }
            val attrs = pendingAttrs ?: emptyMap()
            val entry = M3uEntry(
                index = accepted,
                url = url,
                rawName = pendingName,
                attributes = attrs,
                extGroup = pendingGroup,
                userAgent = pendingUa ?: attrs["http-user-agent"]?.let(::cleanHttpOption),
                referrer = pendingRef ?: (attrs["http-referrer"] ?: attrs["http-referer"])?.let(::cleanHttpOption),
            )
            resetPending()
            onEntry(entry)
            accepted++
            if (accepted >= limits.maxEntries) {
                truncated = lines.readLine() != null
                break
            }
        }
        if (pendingAttrs != null) malformed++

        return M3uParseResult(
            header = M3uHeader(headerAttrs, epgUrls.toList()),
            stats = M3uStats(
                entries = accepted,
                malformed = malformed,
                unsupportedSchemes = unsupported,
                linesTooLong = linesTooLong,
                truncated = truncated,
                sawHeader = sawHeader,
                webPages = webPages,
            ),
        )
    }

    /** `#EXTVLCOPT:key=value` -> (lowercase key, cleaned value); null when unusable. */
    private fun parseVlcOpt(line: String): Pair<String, String>? {
        val colon = line.indexOf(':')
        if (colon < 0) return null
        val eq = line.indexOf('=', colon + 1)
        if (eq < 0) return null
        val key = line.substring(colon + 1, eq).trim().lowercase()
        val value = cleanHttpOption(line.substring(eq + 1)) ?: return null
        return key to value
    }

    /**
     * Normalises a user-agent/referrer value. Repairs the doubled-prefix form
     * `#EXTVLCOPT:http-user-agent=Mozilla/...` and rejects values that are still directives, blank or contain
     * control characters (header injection).
     */
    private fun cleanHttpOption(raw: String): String? {
        var value = raw.trim()
        var guard = 0
        while (value.startsWith("#EXTVLCOPT", ignoreCase = true) && guard++ < 4) {
            val eq = value.indexOf('=')
            if (eq < 0) return null
            value = value.substring(eq + 1).trim()
        }
        if (value.isEmpty() || value.startsWith('#')) return null
        if (value.any { it.isISOControl() }) return null
        return value.take(limits.maxHttpOptionLength)
    }

    private companion object {
        val EPG_HEADER_KEYS = listOf("x-tvg-url", "url-tvg", "tvg-url")
    }
}

/** Parses `key="value" key2=value2 …` attribute lists as used by #EXTM3U and #EXTINF. */
internal object AttributeParser {
    /**
     * Parses attributes from [line] starting at [start] into [out] (lowercase keys, first occurrence wins).
     * Stops at the first comma outside quotes and returns its index, or -1 when the line has no such comma.
     * Bare tokens (such as the #EXTINF duration "-1") are ignored.
     */
    fun parse(line: String, start: Int, out: MutableMap<String, String>, maxValueLength: Int, maxAttributes: Int): Int {
        val n = line.length
        var i = start
        while (i < n) {
            val c = line[i]
            if (c == ',') return i
            if (c.isWhitespace()) {
                i++
                continue
            }
            val keyStart = i
            while (i < n && line[i] != '=' && line[i] != ',' && !line[i].isWhitespace()) i++
            val key = line.substring(keyStart, i)
            if (i < n && line[i] == '=') {
                i++
                val value: String
                if (i < n && (line[i] == '"' || line[i] == '\'')) {
                    val quote = line[i]
                    val valueStart = i + 1
                    val close = line.indexOf(quote, valueStart)
                    if (close >= 0) {
                        value = line.substring(valueStart, close)
                        i = close + 1
                    } else {
                        // Unterminated quote: take the value up to the next comma so the name can still be found.
                        val comma = line.indexOf(',', valueStart)
                        val end = if (comma >= 0) comma else n
                        value = line.substring(valueStart, end)
                        i = end
                    }
                } else {
                    val valueStart = i
                    while (i < n && line[i] != ',' && !line[i].isWhitespace()) i++
                    value = line.substring(valueStart, i)
                }
                if (key.isNotEmpty() && out.size < maxAttributes) {
                    out.putIfAbsent(key.lowercase(), value.trim().take(maxValueLength))
                }
            }
        }
        return -1
    }
}

/**
 * Line reader with a hard per-line memory bound. Characters beyond [maxLineLength] are discarded and the line is
 * flagged via [lastLineTooLong]. Recognises LF, CR and CRLF.
 */
internal class BoundedLineReader(private val reader: Reader, private val maxLineLength: Int) {
    private val buffer = CharArray(8 * 1024)
    private var pos = 0
    private var len = 0
    private var eof = false
    private var skipLf = false
    private val line = StringBuilder(256)

    var lastLineTooLong: Boolean = false
        private set

    fun readLine(): String? {
        line.setLength(0)
        lastLineTooLong = false
        var sawAnything = false
        while (true) {
            if (pos >= len) {
                if (eof) return if (sawAnything) line.toString() else null
                len = reader.read(buffer, 0, buffer.size)
                pos = 0
                if (len <= 0) {
                    len = 0
                    eof = true
                    return if (sawAnything) line.toString() else null
                }
            }
            val c = buffer[pos++]
            if (skipLf) {
                skipLf = false
                if (c == '\n') continue
            }
            sawAnything = true
            when (c) {
                '\n' -> return line.toString()
                '\r' -> {
                    skipLf = true
                    return line.toString()
                }
                else -> if (line.length < maxLineLength) line.append(c) else lastLineTooLong = true
            }
        }
    }
}
