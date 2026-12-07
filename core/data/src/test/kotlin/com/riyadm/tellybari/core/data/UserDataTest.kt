package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.backup.DefaultBackupRepository
import com.riyadm.tellybari.core.data.settings.DefaultSettingsRepository
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class UserDataTest {
    private val env = TestEnv()

    private val entries = listOf(
        E("A.us@SD", "Alpha", "https://s.example/a.m3u8"),
        E("B.us@SD", "Bravo", "https://s.example/b.m3u8"),
        E("C.us@SD", "Charlie", "https://s.example/c.m3u8"),
        E("D.us@SD", "Delta", "https://s.example/d.m3u8"),
    )

    @Before
    fun setUp() = runBlocking {
        env.server.enqueue(ok(m3u(entries)))
        env.playlists.refresh()
        Unit
    }

    @After
    fun tearDown() = env.close()

    private suspend fun id(key: String) = env.channels.getChannelByKey(key)!!.id

    @Test
    fun favoriteGroupsToggleReorderAndDelete() = runBlocking {
        val groups = env.favorites.observeGroups().first()
        assertEquals(listOf(FavoriteGroup.DEFAULT_ID), groups.map { it.id })

        assertTrue(env.favorites.toggleFavorite(id("a.us")))
        assertTrue(env.favorites.toggleFavorite(id("c.us")))
        assertTrue(env.favorites.toggleFavorite(id("b.us")))
        assertFalse(env.favorites.toggleFavorite(id("c.us")))
        assertEquals(listOf("a.us", "b.us"), env.favorites.observeFavorites().first().map { it.key })

        val sports = env.favorites.createGroup("  My   Sports ")
        assertEquals("My Sports", sports.name)
        env.favorites.addToGroup(id("d.us"), sports.id)
        env.favorites.addToGroup(id("a.us"), sports.id)
        env.favorites.addToGroup(id("a.us"), sports.id)
        assertEquals(listOf("d.us", "a.us"), env.favorites.observeFavorites(sports.id).first().map { it.key })
        assertEquals(setOf(FavoriteGroup.DEFAULT_ID, sports.id), env.favorites.groupsOf(id("a.us")))

        env.favorites.reorder(sports.id, listOf(id("a.us"), id("d.us")))
        assertEquals(listOf("a.us", "d.us"), env.favorites.observeFavorites(sports.id).first().map { it.key })
        assertEquals(listOf("a.us", "d.us"), env.channels.observeLineup(ChannelFilter.Favorites(sports.id), SortMode.PLAYLIST).first().map { it.key })

        env.favorites.renameGroup(sports.id, "Sport")
        assertEquals(listOf(2, 2), env.favorites.observeGroups().first().map { it.channelCount })
        assertEquals("Sport", env.favorites.observeGroups().first()[1].name)

        env.favorites.removeFromGroup(id("d.us"), sports.id)
        assertEquals(listOf("a.us"), env.favorites.observeFavorites(sports.id).first().map { it.key })

        // The default group cannot be deleted; others can.
        env.favorites.deleteGroup(FavoriteGroup.DEFAULT_ID)
        env.favorites.deleteGroup(sports.id)
        assertEquals(listOf(FavoriteGroup.DEFAULT_ID), env.favorites.observeGroups().first().map { it.id })
        assertEquals(setOf(FavoriteGroup.DEFAULT_ID), env.favorites.groupsOf(id("a.us")))
        try {
            env.favorites.createGroup("   ")
            throw AssertionError("blank names must be rejected")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun historyIsDeduplicatedNewestFirst() = runBlocking {
        assertNull(env.history.lastWatched())
        for (key in listOf("a.us", "b.us", "a.us", "c.us")) {
            env.history.recordWatched(id(key))
            env.clock.advance(1_000)
        }
        assertEquals(listOf("c.us", "a.us", "b.us"), env.history.observeRecent().first().map { it.key })
        assertEquals("c.us", env.history.lastWatched()!!.key)
        assertEquals("a.us", env.history.previousWatched(id("c.us"))!!.key)
        assertEquals(listOf("c.us", "a.us"), env.history.observeRecent(limit = 2).first().map { it.key })
        env.history.clear()
        assertEquals(emptyList<String>(), env.history.observeRecent().first().map { it.key })
    }

    @Test
    fun settingsPersistAndCorruptFileFallsBackToDefaults() = runBlocking {
        val dir = Files.createTempDirectory("settings").toFile()
        val file = File(dir, "settings.json")
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val first = DefaultSettingsRepository(file, scope1)
        assertEquals(AppSettings(), first.current())
        first.update { it.copy(theme = ThemeMode.TRUE_BLACK, preferredCountry = "bd", playlistRefreshHours = 1) }
        val saved = first.current()
        assertEquals(ThemeMode.TRUE_BLACK, saved.theme)
        assertEquals("BD", saved.preferredCountry)
        assertEquals(6, saved.playlistRefreshHours) // clamped
        scope1.coroutineContext[Job]!!.cancelAndJoin()

        // A new instance (app restart) reads the same values; unknown keys and enum values are tolerated.
        val stored = file.readText()
        assertTrue(stored.contains("\"aspectMode\":\"FIT\""))
        file.writeText(stored.replace("\"aspectMode\":\"FIT\"", "\"aspectMode\":\"HOLOGRAM\"").dropLast(1) + ",\"futureSetting\":true}")
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val second = DefaultSettingsRepository(file, scope2)
        assertEquals(ThemeMode.TRUE_BLACK, second.current().theme)
        assertEquals(AppSettings().aspectMode, second.current().aspectMode)
        scope2.coroutineContext[Job]!!.cancelAndJoin()

        // Corrupt file -> defaults, and the app keeps working.
        file.writeText("{ this is not json")
        val scope3 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val third = DefaultSettingsRepository(file, scope3)
        assertEquals(AppSettings(), third.current())
        third.update { it.copy(simpleMode = true) }
        assertTrue(third.current().simpleMode)
        scope3.coroutineContext[Job]!!.cancelAndJoin()
        dir.deleteRecursively()
        Unit
    }

    @Test
    fun backupRoundTripRestoresEverything() = runBlocking {
        val backup = DefaultBackupRepository(env.db, env.settings, env.clock)
        env.favorites.toggleFavorite(id("b.us"))
        env.favorites.toggleFavorite(id("a.us"))
        val group = env.favorites.createGroup("Kids")
        env.favorites.addToGroup(id("d.us"), group.id)
        env.channels.setHidden(id("c.us"), true)
        env.channels.setBlocked(id("d.us"), true)
        env.channels.setCustomNumber(id("a.us"), 77)
        env.settings.update { it.copy(theme = ThemeMode.TRUE_BLACK, preferredCountry = "BD") }
        env.playlists.addSource("Mine", env.url("/mine.m3u"))
        env.epg.addSource("https://guide.example/epg.xml")
        val json = backup.exportJson()

        // Wipe user choices, then import.
        env.favorites.deleteGroup(group.id)
        env.favorites.toggleFavorite(id("b.us"))
        env.channels.setHidden(id("c.us"), false)
        env.channels.setBlocked(id("d.us"), false)
        env.channels.setCustomNumber(id("a.us"), null)
        env.settings.resetToDefaults()

        assertTrue(backup.importJson(json).isSuccess)
        assertEquals(listOf("b.us", "a.us"), env.favorites.observeFavorites().first().map { it.key })
        val groups = env.favorites.observeGroups().first()
        assertEquals(listOf("Favorites", "Kids"), groups.map { it.name })
        assertEquals(listOf("d.us"), env.favorites.observeFavorites(groups[1].id).first().map { it.key })
        assertTrue(env.channels.getChannelByKey("c.us")!!.isHidden)
        assertTrue(env.channels.getChannelByKey("d.us")!!.isBlocked)
        assertEquals(77, env.channels.getChannelByKey("a.us")!!.number)
        assertEquals(ThemeMode.TRUE_BLACK, env.settings.settings.value.theme)
        assertEquals("BD", env.settings.settings.value.preferredCountry)
        assertEquals(2, env.db.sourceDao().playlists().size)
        assertEquals(listOf("https://guide.example/epg.xml"), env.db.sourceDao().epgSources().map { it.url })

        // Importing the same backup twice does not duplicate anything.
        assertTrue(backup.importJson(json).isSuccess)
        assertEquals(2, env.db.sourceDao().playlists().size)
        assertEquals(2, env.favorites.observeGroups().first().size)
    }

    @Test
    fun backupForChannelsNotYetDownloadedAppliesWhenTheyArrive() = runBlocking {
        val backup = DefaultBackupRepository(env.db, env.settings, env.clock)
        val json = """
            {"format":"tellybari-backup","version":1,"favoriteGroups":[{"id":1,"name":"Favorites","position":0,
            "channelKeys":["e.us"]}],"hidden":[],"blocked":[],"customNumbers":{"e.us":900}}
        """.trimIndent()
        assertTrue(backup.importJson(json).isSuccess)
        env.server.enqueue(ok(m3u(entries + E("E.us@SD", "Echo", "https://s.example/e.m3u8"))))
        env.playlists.refresh(force = true)
        val echo = env.channels.getChannelByKey("e.us")!!
        assertTrue(echo.isFavorite)
        assertEquals(900, echo.number)
    }

    @Test
    fun invalidBackupsAreRejectedWithoutChangingAnything() = runBlocking {
        val backup = DefaultBackupRepository(env.db, env.settings, env.clock)
        env.favorites.toggleFavorite(id("a.us"))
        env.settings.update { it.copy(theme = ThemeMode.TRUE_BLACK) }
        val invalid = listOf(
            "",
            "not json",
            "[]",
            """{"format":"something-else","version":1}""",
            """{"format":"tellybari-backup","version":99}""",
            """{"format":"tellybari-backup","version":1,"playlists":[{"name":"x","url":"file:///etc/passwd"}]}""",
            """{"format":"tellybari-backup","version":1,"epgSources":[{"url":"javascript:alert(1)"}]}""",
            """{"format":"tellybari-backup","version":1,"customNumbers":{"a.us":5,"b.us":5}}""",
            """{"format":"tellybari-backup","version":1,"customNumbers":{"a.us":-3}}""",
            """{"format":"tellybari-backup","version":1,"hidden":[""]}""",
            """{"format":"tellybari-backup","version":1,"favoriteGroups":[{"id":1,"name":"","position":0,"channelKeys":[]}]}""",
            """{"format":"tellybari-backup","version":1,"favoriteGroups":[{"id":2,"name":"A","position":0,"channelKeys":[]},""" +
                """{"id":2,"name":"B","position":1,"channelKeys":[]}]}""",
        )
        for (json in invalid) {
            assertTrue("accepted: $json", backup.importJson(json).isFailure)
        }
        assertEquals(listOf("a.us"), env.favorites.observeFavorites().first().map { it.key })
        assertEquals(ThemeMode.TRUE_BLACK, env.settings.settings.value.theme)
        assertEquals(1, env.db.sourceDao().playlists().size)
        assertTrue(env.db.sourceDao().playlist(PlaylistSource.DEFAULT_ID)!!.enabled)
    }

    // --- Regression tests for review finding M1: resets and backups must not bypass the parental PIN ------------

    @Test
    fun restoreDefaultsKeepsParentalControls() = runBlocking {
        val file = File(Files.createTempDirectory("settings-reset").toFile(), "settings.json")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val repo = DefaultSettingsRepository(file, scope)
        repo.awaitLoaded()
        repo.update { it.copy(parentalPinHash = "salt:hash", restrictedCategories = setOf("movies"), simpleMode = true) }
        repo.resetToDefaults()
        val s = repo.settings.value
        scope.cancel()
        assertEquals("salt:hash", s.parentalPinHash)
        assertEquals(setOf("movies"), s.restrictedCategories)
        assertEquals(false, s.simpleMode)
    }

    @Test
    fun backupImportWithPinSetKeepsPinLocksAndBlocks() = runBlocking {
        val backup = DefaultBackupRepository(env.db, env.settings, env.clock)
        val clean = backup.exportJson() // made before any lock existed
        env.channels.setBlocked(id("b.us"), true)
        env.settings.update { it.copy(parentalPinHash = "salt:hash", restrictedCategories = setOf("news")) }

        assertTrue(backup.importJson(clean).isSuccess)

        val s = env.settings.awaitLoaded()
        assertEquals("salt:hash", s.parentalPinHash)
        assertEquals(setOf("news"), s.restrictedCategories)
        assertTrue("blocked channel stays blocked", env.channels.getChannelByKey("b.us")!!.isBlocked)
    }

    @Test
    fun firstImportNumbersHomeCountryChannelsFirst_andNumbersStayStable() = runBlocking {
        val local = TestEnv()
        try {
            local.numberingCountry = "BD"
            local.server.enqueue(
                ok(
                    m3u(
                        listOf(
                            E("Alpha.us@SD", "Alpha", "https://s.example/a.m3u8"),
                            E("Bangla.bd@SD", "Bangla TV", "https://s.example/b.m3u8"),
                            E("Charlie.us@SD", "Charlie", "https://s.example/c.m3u8"),
                            E("Dhaka.bd@SD", "Dhaka News", "https://s.example/d.m3u8"),
                        ),
                    ),
                ),
            )
            local.playlists.refresh()
            val numbers = listOf("bangla.bd", "dhaka.bd", "alpha.us", "charlie.us").map { local.channels.getChannelByKey(it)!!.number }
            assertEquals(listOf(1, 2, 3, 4), numbers)

            // Changing the region later never renumbers existing channels.
            local.numberingCountry = "US"
            local.server.enqueue(ok(m3u(listOf(E("Alpha.us@SD", "Alpha", "https://s.example/a.m3u8"), E("Bangla.bd@SD", "Bangla TV", "https://s.example/b.m3u8")))))
            local.playlists.refresh(force = true)
            assertEquals(1, local.channels.getChannelByKey("bangla.bd")!!.number)
            assertEquals(3, local.channels.getChannelByKey("alpha.us")!!.number)
        } finally {
            local.close()
        }
    }
}
