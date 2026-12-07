package com.riyadm.tellybari.core.parsing

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.InputStream
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneOffset

data class XmltvChannel(val id: String, val displayNames: List<String>, val iconUrl: String?)

data class XmltvProgramme(
    val channelId: String,
    val startMillis: Long,
    val stopMillis: Long,
    val title: String,
    val subtitle: String?,
    val description: String?,
    val category: String?,
    val iconUrl: String?,
)

data class XmltvLimits(
    val maxChannels: Int = 50_000,
    val maxProgrammes: Int = 3_000_000,
    val maxDisplayNames: Int = 6,
    val maxIdLength: Int = 200,
    val maxTitleLength: Int = 300,
    val maxSubtitleLength: Int = 300,
    val maxDescriptionLength: Int = 2_000,
    val maxCategoryLength: Int = 100,
    /** Programmes longer than this are treated as invalid data. */
    val maxProgrammeDurationMillis: Long = 7L * 24 * 60 * 60 * 1000,
)

data class XmltvStats(
    val channels: Int,
    /** Programmes delivered to the callback. */
    val programmes: Int,
    /** Programmes skipped by the caller's filter (unknown channel / outside the time window). */
    val filtered: Int,
    /** Programmes with unusable times, missing title or missing end time. */
    val invalid: Int,
    /** A limit was reached and the rest of the document was ignored. */
    val truncated: Boolean,
)

/** Decides early (before reading a programme's children) whether a programme is wanted. */
fun interface XmltvProgrammeFilter {
    fun accept(channelId: String, startMillis: Long, stopMillis: Long?): Boolean
}

/** Thrown for documents we refuse to process (e.g. an inline DTD, which could declare entities). */
class XmltvRejectedException(message: String) : Exception(message)

/**
 * Streaming XMLTV parser on top of a caller-supplied [XmlPullParser] (on Android: `android.util.Xml.newPullParser()`).
 *
 * Security: DOCTYPE processing is switched off and any document with an internal DTD subset is rejected before
 * its content is read, so entity declarations (XXE / "billion laughs") are never expanded. No external resources
 * are ever loaded. Text fields are length-limited.
 *
 * Missing `stop`: the end is taken from the next programme of the same channel; if there is none, the programme is
 * dropped (counted as invalid) — end times are never invented.
 */
class XmltvParser(private val limits: XmltvLimits = XmltvLimits()) {

    /**
     * Parses a whole document. Throws [XmltvRejectedException] for refused or truncated documents and
     * [XmlPullParserException] for malformed XML; callers must then keep their previous data.
     */
    @Throws(XmlPullParserException::class, java.io.IOException::class, XmltvRejectedException::class)
    fun parse(
        parser: XmlPullParser,
        input: InputStream,
        filter: XmltvProgrammeFilter = XmltvProgrammeFilter { _, _, _ -> true },
        preferredLanguages: List<String> = emptyList(),
        onChannel: (XmltvChannel) -> Unit = {},
        onProgramme: (XmltvProgramme) -> Unit,
    ): XmltvStats {
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false) }
        runCatching { parser.setFeature(XmlPullParser.FEATURE_VALIDATION, false) }
        parser.setInput(input, null)

        val state = State(filter, preferredLanguages.map { it.lowercase() }, onProgramme)

        // Prolog: look at raw tokens until the root element so a DOCTYPE can be inspected and refused.
        var event = parser.nextToken()
        while (event != XmlPullParser.START_TAG) {
            if (event == XmlPullParser.END_DOCUMENT) return state.stats()
            if (event == XmlPullParser.DOCDECL) {
                val text = parser.text.orEmpty()
                if (text.contains('[') || text.contains("ENTITY", ignoreCase = true)) {
                    throw XmltvRejectedException("Inline DTD declarations are not allowed")
                }
            }
            event = parser.nextToken()
        }
        if (parser.name != "tv") throw XmltvRejectedException("Root element is not <tv>")

        // Children of <tv>.
        while (true) {
            event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) throw truncated()
            if (event == XmlPullParser.END_TAG && parser.depth == 1) break
            if (event != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "channel" -> {
                    if (state.channels >= limits.maxChannels) {
                        state.truncated = true
                        skipElement(parser)
                    } else {
                        readChannel(parser)?.let {
                            state.channels++
                            onChannel(it)
                        }
                    }
                }
                "programme" -> {
                    if (state.delivered >= limits.maxProgrammes) {
                        state.truncated = true
                        break
                    }
                    readProgramme(parser, state)
                }
                else -> skipElement(parser)
            }
        }
        state.flushPending()
        return state.stats()
    }

    private fun readChannel(p: XmlPullParser): XmltvChannel? {
        val id = p.getAttributeValue(null, "id")?.trim()?.take(limits.maxIdLength)
        val names = ArrayList<String>(1)
        var icon: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) throw truncated()
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e != XmlPullParser.START_TAG) continue
            when (p.name) {
                "display-name" -> {
                    val n = readText(p, limits.maxTitleLength)
                    if (n.isNotEmpty() && names.size < limits.maxDisplayNames) names += n
                }
                "icon" -> {
                    if (icon == null) icon = p.getAttributeValue(null, "src")?.trim()?.takeIf { UrlRules.isHttpUrl(it) }
                    skipElement(p)
                }
                else -> skipElement(p)
            }
        }
        if (id.isNullOrEmpty()) return null
        return XmltvChannel(id, names, icon)
    }

    private fun readProgramme(p: XmlPullParser, state: State) {
        val channel = p.getAttributeValue(null, "channel")?.trim()?.take(limits.maxIdLength)
        val start = p.getAttributeValue(null, "start")?.let(XmltvTime::parse)
        val stopAttr = p.getAttributeValue(null, "stop")
        val stop = stopAttr?.let(XmltvTime::parse)
        if (channel.isNullOrEmpty() || start == null || (stopAttr != null && stop == null)) {
            state.invalid++
            skipElement(p)
            return
        }
        if (!state.filter.accept(channel, start, stop)) {
            state.filtered++
            skipElement(p)
            return
        }
        var title: String? = null
        var titleRank = Int.MAX_VALUE
        var subtitle: String? = null
        var description: String? = null
        var category: String? = null
        var icon: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT) throw truncated()
            if (e == XmlPullParser.END_TAG && p.depth == depth) break
            if (e != XmlPullParser.START_TAG) continue
            when (p.name) {
                "title" -> {
                    val rank = languageRank(p.getAttributeValue(null, "lang"), state.languages)
                    val text = readText(p, limits.maxTitleLength)
                    if (text.isNotEmpty() && rank < titleRank) {
                        title = text
                        titleRank = rank
                    }
                }
                "sub-title" -> {
                    val text = readText(p, limits.maxSubtitleLength)
                    if (subtitle == null && text.isNotEmpty()) subtitle = text
                }
                "desc" -> {
                    val text = readText(p, limits.maxDescriptionLength)
                    if (description == null && text.isNotEmpty()) description = text
                }
                "category" -> {
                    val text = readText(p, limits.maxCategoryLength)
                    if (category == null && text.isNotEmpty()) category = text
                }
                "icon" -> {
                    if (icon == null) icon = p.getAttributeValue(null, "src")?.trim()?.takeIf { UrlRules.isHttpUrl(it) }
                    skipElement(p)
                }
                else -> skipElement(p)
            }
        }
        if (title == null || isPlaceholder(title)) {
            state.invalid++
            return
        }
        state.offer(
            Pending(
                channel = channel,
                start = start,
                stop = stop,
                title = title,
                subtitle = subtitle?.takeUnless { isPlaceholder(it) || it.equals(title, ignoreCase = true) },
                description = description?.takeUnless { isPlaceholder(it) },
                category = category?.takeUnless { isPlaceholder(it) },
                icon = icon,
            ),
        )
    }

    /**
     * Some parsers report a cut-off download as a normal end of document. Treat it as an error so a truncated
     * guide can never replace a complete one.
     */
    private fun truncated() = XmltvRejectedException("Document ended before </tv> (truncated download?)")

    /** Filler text some guides put in empty fields ("no info available"). Treated as absent. */
    private fun isPlaceholder(text: String): Boolean = text.lowercase() in PLACEHOLDERS

    private fun languageRank(lang: String?, preferred: List<String>): Int {
        if (preferred.isEmpty() || lang == null) return preferred.size
        val idx = preferred.indexOf(lang.lowercase())
        return if (idx >= 0) idx else preferred.size
    }

    /** Text content of the current element (nested elements skipped), trimmed and capped at [max] characters. */
    private fun readText(p: XmlPullParser, max: Int): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> if (depth == 1 && sb.length < max) {
                    val t = p.text
                    if (t != null) sb.append(t, 0, minOf(t.length, max - sb.length))
                }
                XmlPullParser.END_DOCUMENT -> throw truncated()
            }
        }
        return sb.toString().trim()
    }

    private fun skipElement(p: XmlPullParser) {
        if (p.eventType != XmlPullParser.START_TAG) return
        var depth = 1
        while (depth > 0) {
            when (p.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> throw truncated()
            }
        }
    }

    private companion object {
        val PLACEHOLDERS = setOf("no info available", "no information available", "no description available")
    }

    private class Pending(
        val channel: String,
        val start: Long,
        val stop: Long?,
        val title: String,
        val subtitle: String?,
        val description: String?,
        val category: String?,
        val icon: String?,
    )

    private inner class State(
        val filter: XmltvProgrammeFilter,
        val languages: List<String>,
        val sink: (XmltvProgramme) -> Unit,
    ) {
        var channels = 0
        var delivered = 0
        var filtered = 0
        var invalid = 0
        var truncated = false

        /** Programmes without a stop time, waiting for the next programme of the same channel. */
        private val openEnded = HashMap<String, Pending>()

        fun offer(p: Pending) {
            openEnded.remove(p.channel)?.let { previous -> emit(previous, p.start) }
            if (p.stop == null) openEnded[p.channel] = p else emit(p, p.stop)
        }

        private fun emit(p: Pending, stop: Long) {
            val duration = stop - p.start
            if (duration <= 0 || duration > limits.maxProgrammeDurationMillis) {
                invalid++
                return
            }
            delivered++
            sink(XmltvProgramme(p.channel, p.start, stop, p.title, p.subtitle, p.description, p.category, p.icon))
        }

        fun flushPending() {
            invalid += openEnded.size
            openEnded.clear()
        }

        fun stats() = XmltvStats(channels, delivered, filtered, invalid, truncated)
    }
}

/** XMLTV timestamps: `yyyyMMddHHmmss +hhmm`. Seconds/minutes may be omitted; a missing offset means UTC. */
object XmltvTime {
    fun parse(value: String): Long? {
        val s = value.trim()
        var i = 0
        while (i < s.length && s[i] in '0'..'9') i++
        val digits = s.substring(0, i)
        if (digits.length < 8 || digits.length > 14 || digits.length % 2 != 0) return null
        val year = digits.substring(0, 4).toInt()
        val month = digits.substring(4, 6).toInt()
        val day = digits.substring(6, 8).toInt()
        val hour = if (digits.length >= 10) digits.substring(8, 10).toInt() else 0
        val minute = if (digits.length >= 12) digits.substring(10, 12).toInt() else 0
        val second = if (digits.length >= 14) digits.substring(12, 14).toInt() else 0
        val rest = s.substring(i).trim()
        val offsetSeconds = when {
            rest.isEmpty() || rest == "Z" || rest.equals("UTC", true) || rest.equals("GMT", true) -> 0
            rest[0] == '+' || rest[0] == '-' -> {
                val body = rest.substring(1).replace(":", "")
                if (body.length != 4 || body.any { it !in '0'..'9' }) return null
                val h = body.substring(0, 2).toInt()
                val m = body.substring(2, 4).toInt()
                if (h > 18 || m > 59) return null
                val total = h * 3600 + m * 60
                if (rest[0] == '-') -total else total
            }
            else -> return null
        }
        return try {
            LocalDateTime.of(year, month, day, hour, minute, second)
                .toEpochSecond(ZoneOffset.ofTotalSeconds(offsetSeconds)) * 1000
        } catch (_: DateTimeException) {
            null
        }
    }
}
