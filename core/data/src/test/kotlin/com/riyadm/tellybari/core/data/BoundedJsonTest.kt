package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.account.BoundedJsonText
import com.riyadm.tellybari.core.data.account.forEachField
import com.riyadm.tellybari.core.data.account.forEachValue
import com.riyadm.tellybari.core.data.account.nextScalar
import com.riyadm.tellybari.core.data.account.nextScalars
import com.riyadm.tellybari.core.data.account.readJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.io.InputStream
import java.io.StringReader

@RunWith(RobolectricTestRunner::class)
class BoundedJsonTest {
    private fun fields(json: String): Map<String, String?>? = readJson(json.byteInputStream()) { reader ->
        val out = LinkedHashMap<String, String?>()
        reader.forEachField { out[it] = reader.nextScalar() }
        out
    }

    @Test
    fun `values are read as text whatever their type`() {
        assertEquals(
            mapOf("a" to "1", "b" to "1", "c" to "true", "d" to null, "e" to null, "f" to null, "g" to "x"),
            fields("\uFEFF {\"a\":1,\"b\":\"1\",\"c\":true,\"d\":null,\"e\":{\"x\":[1]},\"f\":[],\"g\":\"x\"}"),
        )
    }

    @Test
    fun `lists may be arrays, objects or a single value`() {
        fun list(json: String) = readJson(json.byteInputStream()) { it.nextScalars(3) }
        assertEquals(listOf("a", "2"), list("""["a",2,null,{}]"""))
        assertEquals(listOf("a", "b"), list("""{"0":"a","5":"b"}"""))
        assertEquals(listOf("1", "2", "3"), list("[1,2,3,4,5]"))
        assertEquals(listOf("a"), list("""{"x":"a"}"""))
    }

    @Test
    fun `anything else than complete JSON is null, a broken connection is an error`() {
        for (bad in listOf("", "   ", "<html><body>Hi</body></html>", "{\"a\":", "{\"a\":1", "{\"a\" 1}", "nonsense", "x".repeat(5_000))) {
            assertNull(bad.take(30), fields(bad))
        }
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("reset")
        }
        assertTrue(runCatching { readJson(broken) { it.nextScalar() } }.exceptionOrNull() is IOException)
    }

    @Test
    fun `long strings are cut without breaking an escape sequence`() {
        fun cut(json: String) = BoundedJsonText(StringReader(json), maxString = 3).readText()
        assertEquals("""{"abc":"def","x":"a\"b","y":"\u00e9\\\n"}""", cut("""{"abcdef":"defgh","x":"a\"b\"c","y":"\u00e9\\\n\u00e9z"}"""))
        assertEquals("""["ab\"",1]""", cut("""["ab\"\\\"",1]"""))
        val long = fields("""{"a":"${"y".repeat(1_000_000)}","b":"z"}""")!!
        assertEquals(4_096, long["a"]!!.length)
        assertEquals("z", long["b"])
    }

    @Test
    fun `deep nesting is refused`() {
        assertNull(fields("{\"a\":" + "[".repeat(100_000)))
        var rows = 0
        readJson(("[" + List(100) { "{\"a\":[[1]]}" }.joinToString(",") + "]").byteInputStream()) { json ->
            json.forEachValue {
                rows++
                json.skipValue()
            }
        }
        assertEquals(100, rows)
    }
}
