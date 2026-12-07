package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.playlist.CuratedCategories
import com.riyadm.tellybari.core.model.RefreshResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** DECISIONS D42: curated categories for the built-in list only, and existing installs re-import when they change. */
@RunWith(RobolectricTestRunner::class)
class CuratedCategoriesTest {
    private val envs = ArrayList<TestEnv>()

    @After
    fun tearDown() = envs.reversed().forEach { it.close() }

    private fun curated(text: String) = CuratedCategories({ text.byteInputStream() })

    private fun env(curated: CuratedCategories, existing: TestEnv? = null) =
        TestEnv(curatedCategories = curated, existingDb = existing?.db).also { envs += it }

    private val entries = listOf(
        // IPTV-org says General; the curated file says News.
        E("NewsHour.us@SD", "News Hour", "https://s.example/newshour.m3u8", "General"),
        // Not in the curated file: folded (Animation -> Kids, General dropped).
        E("Toons.us@SD", "Toons", "https://s.example/toons.m3u8", "Animation;General"),
        E(null, "Nothing Declared", "https://s.example/none.m3u8", "Undefined"),
        E("Mixed.us@SD", "Mixed", "https://s.example/mixed.m3u8", "Comedy;Family;Classic"),
    )

    @Test
    fun builtInChannelsGetOverrideElseFoldedCategories() = runBlocking {
        val env = env(curated("# comment\nnewshour.us\tnews\n"))
        env.server.enqueue(ok(m3u(entries)))
        assertTrue(env.playlists.refresh() is RefreshResult.Updated)
        assertEquals(listOf("news"), env.channels.getChannelByKey("newshour.us")!!.categories)
        assertEquals(listOf("kids"), env.channels.getChannelByKey("toons.us")!!.categories)
        assertEquals(listOf("general"), env.channels.getChannelByKey("name:nothing declared|")!!.categories)
        assertEquals(listOf("entertainment", "movies"), env.channels.getChannelByKey("mixed.us")!!.categories)
        // Search still finds a channel by its (curated) category.
        assertTrue(env.channels.search("kids").first().any { it.key == "toons.us" })
    }

    @Test
    fun userPlaylistsKeepTheirOwnGroupTitles() = runBlocking {
        val env = env(curated("mine.us\tnews\n"))
        env.server.enqueue(ok(m3u(entries)))
        env.playlists.refresh()
        // Adding a list refreshes every enabled source: the built-in one answers 304, then the user's list.
        env.server.enqueue(status(304))
        env.server.enqueue(ok(m3u(listOf(E("Mine.us@SD", "Mine", "https://mine.example/1.m3u8", "Animation;Comedy")))))
        env.playlists.addSource("Mine", env.url("/mine.m3u")).getOrThrow()
        awaitCondition { env.channels.getChannelByKey("mine.us") != null }
        assertEquals(listOf("animation", "comedy"), env.channels.getChannelByKey("mine.us")!!.categories)
    }

    @Test
    fun newCuratedCategoriesReimportTheBuiltInListOnce() = runBlocking {
        val first = env(curated("newshour.us\tnews\n"))
        first.server.enqueue(ok(m3u(entries), etag = "\"v1\""))
        first.playlists.refresh()
        first.server.takeRequest()
        assertFalse(first.playlists.isStale())
        // Same version: the next refresh revalidates with the ETag and changes nothing.
        first.server.enqueue(status(304))
        assertEquals(RefreshResult.NotModified, first.playlists.refresh())
        assertEquals("\"v1\"", first.server.takeRequest().headers["If-None-Match"])

        // An app update ships other curated categories; IPTV-org's file did not change.
        val upgraded = env(curated("newshour.us\tdocumentary\ntoons.us\tkids;education\n"), existing = first)
        assertTrue(upgraded.playlists.categoriesOutdated())
        assertTrue("stale until the list was imported with the new categories", upgraded.playlists.isStale())
        upgraded.server.enqueue(ok(m3u(entries), etag = "\"v1\""))
        assertTrue(upgraded.playlists.refresh() is RefreshResult.Updated)
        assertNull("full download, no validators", upgraded.server.takeRequest().headers["If-None-Match"])
        assertEquals(listOf("documentary"), upgraded.channels.getChannelByKey("newshour.us")!!.categories)
        assertEquals(listOf("kids", "education"), upgraded.channels.getChannelByKey("toons.us")!!.categories)
        assertFalse(upgraded.playlists.categoriesOutdated())
        assertFalse(upgraded.playlists.isStale())
    }

    @Test
    fun anInstallFromBeforeCuratedCategoriesIsReimportedAndKeepsParentalLocks() = runBlocking {
        // Before this version: the built-in list was imported with IPTV-org's own categories and no version stamp.
        val old = env(curated(""))
        old.server.enqueue(ok(m3u(entries), etag = "\"v1\""))
        old.playlists.refresh()
        old.db.metaDao().delete("categories.version")
        old.settings.update { it.copy(restrictedCategories = setOf("animation", "comedy", "news", "mygroup")) }

        val upgraded = env(curated("newshour.us\tnews\n"), existing = old)
        upgraded.settings.update { old.settings.settings.value }
        assertTrue(upgraded.playlists.isStale())
        upgraded.server.enqueue(ok(m3u(entries), etag = "\"v1\""))
        upgraded.playlists.refresh()
        assertEquals(listOf("kids"), upgraded.channels.getChannelByKey("toons.us")!!.categories)
        // A lock never stops applying: the curated id of a folded category is locked too; nothing is removed.
        assertEquals(
            setOf("animation", "comedy", "news", "mygroup", "kids", "entertainment"),
            upgraded.settings.settings.value.restrictedCategories,
        )
    }

    @Test
    fun shippedAssetLoadsThroughTheAppPath() = runBlocking {
        val env = TestEnv().also { envs += it }
        val loaded = CuratedCategories.fromAssets(env.context).load()
        assertEquals(0, loaded.overrides.skipped)
        assertTrue(loaded.overrides.byKey.size >= 1_400)
        assertTrue(loaded.version.startsWith("${CuratedCategories.RULES_VERSION}:"))
        assertNotEquals("${CuratedCategories.RULES_VERSION}:none", loaded.version)
    }

    @Test
    fun oversizedOrMissingAssetFallsBackToFoldOnly() = runBlocking {
        val big = CuratedCategories({ ByteArray(300 * 1024) { 'a'.code.toByte() }.inputStream() }).load()
        assertTrue(big.overrides.byKey.isEmpty())
        val missing = CuratedCategories({ throw java.io.FileNotFoundException("channel_categories.tsv") }).load()
        assertTrue(missing.overrides.byKey.isEmpty())
        assertEquals("${CuratedCategories.RULES_VERSION}:none", missing.version)
    }
}
