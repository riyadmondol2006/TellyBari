package com.riyadm.tellybari.core.data.account.stalker

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Reads portal answers, `{"js": …}`, as a stream: the channel list of a large provider is tens of megabytes, which must
 * never be in memory as a whole. Portals mix up strings and numbers, arrays and objects; none of that is an error here.
 */
internal object PortalJson {
    private const val HEAD_BYTES = 256
    private val REFUSALS = listOf("authorization failed", "unauthorized", "access denied")

    /** Hands the reader to [onJs] at the value of "js"; what follows it is not read. */
    fun <T> readAnswer(input: InputStream, onJs: (JsonReader) -> T): T {
        val stream = BufferedInputStream(input, 64 * 1024)
        val head = head(stream)
        if (!head.startsWith("{")) {
            if (REFUSALS.any { head.contains(it, ignoreCase = true) }) throw PortalException(PortalProblem.REFUSED, "refused")
            // Some portals say nothing at all to a token they no longer know.
            throw PortalException(PortalProblem.BAD_ANSWER, if (head.isEmpty()) "empty answer" else "not JSON", signedOut = head.isEmpty())
        }
        val reader = JsonReader(InputStreamReader(JsonGuard(stream), Charsets.UTF_8))
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "js") return onJs(reader)
            reader.skipValue()
        }
        throw PortalException(PortalProblem.BAD_ANSWER, "no js in the answer")
    }

    private fun head(stream: BufferedInputStream): String {
        stream.mark(HEAD_BYTES)
        val bytes = ByteArray(HEAD_BYTES)
        var size = 0
        while (size < HEAD_BYTES) {
            val n = stream.read(bytes, size, HEAD_BYTES - size)
            if (n < 0) break
            size += n
        }
        stream.reset()
        return String(bytes, 0, size, Charsets.UTF_8).trimStart { it.isWhitespace() || it == '\uFEFF' }
    }
}

/** The scalar fields named in [wanted] of the object at the reader, or null when there is no object. */
internal fun JsonReader.fields(wanted: Set<String>): Map<String, String>? {
    if (peek() != JsonToken.BEGIN_OBJECT) {
        skipValue()
        return null
    }
    val out = HashMap<String, String>()
    beginObject()
    while (hasNext()) {
        val name = nextName()
        if (name in wanted) text()?.let { out[name] = it } else skipValue()
    }
    endObject()
    return out
}

/** Calls [onRow] for each object of a list. PHP writes a list with gaps as an object: `{"3": {…}, "7": {…}}`. */
internal fun JsonReader.rows(wanted: Set<String>, onRow: (Map<String, String>) -> Unit) {
    when (peek()) {
        JsonToken.BEGIN_ARRAY -> {
            beginArray()
            while (hasNext()) fields(wanted)?.let(onRow)
            endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            while (hasNext()) {
                nextName()
                fields(wanted)?.let(onRow)
            }
            endObject()
        }
        else -> skipValue()
    }
}

/** A string, number or boolean ("1"/"0") as text; null for anything else. */
internal fun JsonReader.text(): String? = when (peek()) {
    JsonToken.STRING, JsonToken.NUMBER -> nextString()
    JsonToken.BOOLEAN -> if (nextBoolean()) "1" else "0"
    else -> {
        skipValue()
        null
    }
}

/** Fails before the parser has to buffer an absurdly long value or remember absurdly deep nesting. */
private class JsonGuard(input: InputStream) : FilterInputStream(input) {
    private var inString = false
    private var escaped = false
    private var length = 0
    private var depth = 0

    override fun read(): Int = super.read().also { if (it >= 0) check(it.toChar()) }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        // Bytes of multi-byte UTF-8 characters are never equal to an ASCII character.
        for (i in off until off + n) check((b[i].toInt() and 0xff).toChar())
        return n
    }

    private fun check(c: Char) {
        length++
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> {
                    inString = false
                    length = 0
                }
            }
        } else {
            when (c) {
                '"' -> {
                    inString = true
                    length = 0
                }
                '{', '[' -> {
                    depth++
                    length = 0
                }
                '}', ']' -> {
                    depth--
                    length = 0
                }
                ',', ':', ' ', '\t', '\r', '\n' -> length = 0
            }
        }
        if (length > MAX_VALUE_BYTES || depth > MAX_DEPTH) throw MalformedJsonException("value too long or nested too deep")
    }

    private companion object {
        const val MAX_VALUE_BYTES = 256 * 1024
        const val MAX_DEPTH = 32
    }
}
