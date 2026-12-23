package com.riyadm.tellybari.core.data.account

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import java.io.EOFException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader

/**
 * Reads untrusted JSON as a stream, or returns null when [input] is not (complete) JSON of the expected shape.
 * Connection errors are thrown on, so the caller can tell them from a server that answers nonsense.
 */
internal fun <T> readJson(input: InputStream, read: (JsonReader) -> T): T? = try {
    read(JsonReader(BoundedJsonText(InputStreamReader(input, Charsets.UTF_8))))
} catch (_: MalformedJsonException) {
    null
} catch (_: EOFException) {
    null
} catch (_: IllegalStateException) {
    null
}

/** The next value as text whatever its type ("5", 5, true); null for null, objects and arrays, which are skipped. */
internal fun JsonReader.nextScalar(): String? = when (peek()) {
    JsonToken.STRING, JsonToken.NUMBER -> nextString()
    JsonToken.BOOLEAN -> nextBoolean().toString()
    else -> {
        skipValue()
        null
    }
}

/** [nextScalar], or up to [max] scalars of an array or of an object's values (PHP writes a list with gaps as an object). */
internal fun JsonReader.nextScalars(max: Int): List<String> {
    val out = ArrayList<String>(2)
    if (peek() == JsonToken.BEGIN_ARRAY || peek() == JsonToken.BEGIN_OBJECT) {
        forEachValue {
            val value = nextScalar()
            if (value != null && out.size < max) out += value
        }
    } else {
        nextScalar()?.let { out += it }
    }
    return out
}

/** Calls [onField] for every field of the object that comes next; it must consume the value. Anything else is skipped. */
internal inline fun JsonReader.forEachField(onField: (String) -> Unit) {
    if (peek() != JsonToken.BEGIN_OBJECT) {
        skipValue()
        return
    }
    beginObject()
    while (hasNext()) onField(nextName())
    endObject()
}

/** Calls [onValue] for every element of the array, or every value of the object, that comes next; it must consume it. */
internal inline fun JsonReader.forEachValue(onValue: () -> Unit) {
    when (peek()) {
        JsonToken.BEGIN_ARRAY -> {
            beginArray()
            while (hasNext()) onValue()
            endArray()
        }
        JsonToken.BEGIN_OBJECT -> {
            beginObject()
            while (hasNext()) {
                nextName()
                onValue()
            }
            endObject()
        }
        else -> skipValue()
    }
}

/**
 * Keeps [JsonReader] within bounds: it collects a whole string, however long, before anyone can refuse it, and remembers
 * every open bracket. Strings are cut at [maxString] characters; absurd nesting or bare words are refused.
 */
internal class BoundedJsonText(
    private val source: Reader,
    private val maxString: Int = 4_096,
    private val maxDepth: Int = 32,
    private val maxBareWord: Int = 64,
) : Reader() {
    private var inString = false

    /** Characters left of the escape sequence being read. */
    private var escape = 0

    /** The current character or escape sequence lies beyond [maxString]; an escape sequence is never cut in half. */
    private var dropping = false
    private var length = 0
    private var depth = 0

    override fun read(cbuf: CharArray, off: Int, len: Int): Int {
        while (true) {
            val count = source.read(cbuf, off, len)
            if (count <= 0) return count
            var kept = off
            for (i in off until off + count) {
                val c = cbuf[i]
                if (keep(c)) cbuf[kept++] = c
            }
            if (kept > off) return kept - off
        }
    }

    private fun keep(c: Char): Boolean {
        if (!inString) {
            checkStructure(c)
            return true
        }
        if (escape == 0) {
            if (c == '"') {
                inString = false
                length = 0
                return true
            }
            dropping = ++length > maxString
        }
        escape = when {
            escape == ESCAPE_START -> if (c == 'u') UNICODE_DIGITS else 0
            escape > 0 -> escape - 1
            c == '\\' -> ESCAPE_START
            else -> 0
        }
        return !dropping
    }

    private fun checkStructure(c: Char) {
        when {
            c == '"' -> {
                inString = true
                length = 0
            }
            c == '{' || c == '[' -> {
                length = 0
                if (++depth > maxDepth) throw MalformedJsonException("nested too deeply")
            }
            c == '}' || c == ']' -> {
                length = 0
                depth--
            }
            c == ',' || c == ':' || c.isWhitespace() -> length = 0
            ++length > maxBareWord -> throw MalformedJsonException("not JSON")
        }
    }

    override fun close() = source.close()

    private companion object {
        const val ESCAPE_START = 5
        const val UNICODE_DIGITS = 4
    }
}
