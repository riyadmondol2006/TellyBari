package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CategoryTaxonomyTest {

    @Test
    fun sixteenIdsInDisplayOrderWithGeneralLast() {
        // ALLOWED in tools/categories/merge.py, as a set; the order here is the display order.
        val mergePyAllowed = setOf(
            "news", "sports", "movies", "series", "entertainment", "kids", "music", "religious", "documentary",
            "education", "lifestyle", "business", "shop", "legislative", "weather", "general",
        )
        assertEquals(16, CategoryTaxonomy.ids.size)
        assertEquals(mergePyAllowed, CategoryTaxonomy.ids.toSet())
        assertEquals(
            listOf(
                "news", "sports", "movies", "series", "entertainment", "kids", "music", "documentary", "lifestyle",
                "education", "religious", "business", "shop", "legislative", "weather", "general",
            ),
            CategoryTaxonomy.ids,
        )
    }

    /** Expected values were produced by running `fold` from tools/categories/merge.py on the same inputs. */
    @Test
    fun foldMatchesMergePy() {
        val cases = listOf(
            emptyList<String>() to listOf("general"),
            listOf("general") to listOf("general"),
            listOf("news") to listOf("news"),
            listOf("general", "news") to listOf("news"),
            listOf("news", "general") to listOf("news"),
            listOf("animation", "kids") to listOf("kids"),
            listOf("animation") to listOf("kids"),
            listOf("comedy", "family") to listOf("entertainment"),
            listOf("cooking", "travel", "outdoor") to listOf("lifestyle"),
            listOf("science", "documentary") to listOf("documentary"),
            listOf("classic", "movies") to listOf("movies"),
            listOf("public") to listOf("general"),
            listOf("public", "news") to listOf("news"),
            listOf("xxx") to listOf("general"),
            listOf("xxx", "general") to listOf("general"),
            listOf("interactive") to listOf("entertainment"),
            listOf("culture", "education") to listOf("entertainment", "education"),
            listOf("auto", "relax") to listOf("lifestyle"),
            listOf("undefined") to listOf("general"),
            listOf("legislative", "public") to listOf("legislative"),
            listOf("shop", "entertainment", "music") to listOf("shop", "entertainment"),
            listOf("news", "sports", "movies") to listOf("news", "sports"),
            listOf("general", "general") to listOf("general"),
            listOf("relax", "lifestyle", "news") to listOf("lifestyle", "news"),
            listOf("weather") to listOf("weather"),
            listOf("series", "comedy") to listOf("series", "entertainment"),
            listOf("religious", "family", "kids") to listOf("religious", "entertainment"),
        )
        for ((input, expected) in cases) assertEquals("fold($input)", expected, CategoryTaxonomy.fold(input))
    }

    @Test
    fun foldOneMapsOrDrops() {
        assertEquals("kids", CategoryTaxonomy.foldOne("animation"))
        assertEquals("news", CategoryTaxonomy.foldOne("news"))
        assertNull(CategoryTaxonomy.foldOne("xxx"))
        assertTrue(CategoryTaxonomy.isCurated("legislative"))
        assertFalse(CategoryTaxonomy.isCurated("comedy"))
    }

    @Test
    fun parseOverridesSkipsBadRows() {
        val text = """
            # comment
            a.us	news
            b.us	news;sports
            c.us	news;sports;music
            d.us	comedy
            e.us	news;news

            a.us	movies
            	news
            f.us
            g.us	series
        """.trimIndent()
        val o = CategoryTaxonomy.parseOverrides(text)
        assertEquals(mapOf("a.us" to listOf("news"), "b.us" to listOf("news", "sports"), "g.us" to listOf("series")), o.byKey)
        assertEquals(6, o.skipped)
        assertEquals(listOf("news"), o.categoriesFor("a.us", listOf("movies")))
        assertEquals(listOf("kids"), o.categoriesFor("zz.us", listOf("animation")))
    }

    @Test
    fun parseOverridesIsBoundedInRows() {
        val text = (0..CategoryTaxonomy.MAX_OVERRIDE_ROWS).joinToString("\n") { "k$it.us\tnews" }
        val o = CategoryTaxonomy.parseOverrides(text)
        assertEquals(CategoryTaxonomy.MAX_OVERRIDE_ROWS, o.byKey.size)
        assertEquals(1, o.skipped)
    }

    /** The shipped asset: every row valid, only curated ids, no key twice, and it differs from the plain fold. */
    @Test
    fun shippedAssetIsValid() {
        val file = File("../data/src/main/assets/channel_categories.tsv")
        assertTrue("asset not found at ${file.absolutePath}", file.isFile)
        assertTrue(file.length() <= CategoryTaxonomy.MAX_OVERRIDE_BYTES)
        val rows = file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val keys = rows.map { it.substringBefore('\t') }
        assertEquals("duplicate keys", keys.size, keys.toSet().size)
        for (row in rows) {
            val ids = row.substringAfter('\t').split(';')
            assertTrue(row, ids.all { CategoryTaxonomy.isCurated(it) } && ids.size in 1..CategoryTaxonomy.MAX_PER_CHANNEL)
        }
        val parsed = CategoryTaxonomy.parseOverrides(file.readText())
        assertEquals(0, parsed.skipped)
        assertTrue("only ${parsed.byKey.size} rows", parsed.byKey.size >= 1_400)
        assertEquals(rows.size, parsed.byKey.size)
    }
}
