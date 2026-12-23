package com.riyadm.tellybari.core.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.riyadm.tellybari.core.data.db.Migrations
import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.model.PlaylistSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Updates of installed apps must keep every favorite, choice and source. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TellyBariDatabase::class.java)

    private fun SupportSQLiteDatabase.seedVersion1() {
        execSQL(
            "INSERT INTO playlist_sources (id, name, url, enabled, is_built_in, etag, channel_count, last_success_at) " +
                "VALUES (1, 'IPTV-org', '${PlaylistSource.DEFAULT_URL}', 1, 1, 'tag', 9000, 5)",
        )
        execSQL(
            "INSERT INTO playlist_sources (id, name, url, enabled, is_built_in, channel_count) " +
                "VALUES (2, 'Mine', 'http://example.com/a.m3u', 0, 0, 12)",
        )
        execSQL("INSERT INTO favorite_groups (id, name, position) VALUES (1, 'Favorites', 0)")
        execSQL("INSERT INTO favorite_items (group_id, channel_key, position, added_at) VALUES (1, 'bbc.uk', 0, 7)")
        execSQL(
            "INSERT INTO channel_prefs (channel_key, hidden, blocked, custom_number, updated_at) VALUES ('x.y', 1, 0, 42, 7)",
        )
    }

    /** Room compares the migrated tables with the ones the entities describe, down to defaults and indices. */
    @Test
    fun `version 1 migrates to the current schema`() {
        helper.createDatabase(DB, 1).use { it.seedVersion1() }
        helper.runMigrationsAndValidate(DB, 2, true, *Migrations.ALL).close()
    }

    @Test
    fun `sources, favorites and choices survive the update`() = runBlocking<Unit> {
        helper.createDatabase(TellyBariDatabase.FILE_NAME, 1).use { it.seedVersion1() }
        val db = TellyBariDatabase.build(ApplicationProvider.getApplicationContext())
        try {
            val sources = db.sourceDao().playlists()
            assertEquals(listOf(1L, 2L), sources.map { it.id })
            assertEquals(listOf("M3U", "M3U"), sources.map { it.type })
            assertEquals(listOf("", ""), sources.map { it.accountKey })
            assertEquals("tag", sources[0].etag)
            assertEquals(9000, sources[0].channelCount)
            assertEquals(false, sources[1].enabled)
            assertNull(sources[1].password)
            assertEquals(listOf("bbc.uk"), db.favoriteDao().allItems().map { it.channelKey })
            val pref = db.prefsDao().all().single()
            assertTrue(pref.hidden)
            assertEquals(42, pref.customNumber)
            // Two accounts on one server are possible now, the same playlist link twice still is not.
            val server = PlaylistSourceEntity(name = "S", url = "http://s.example", type = "XTREAM", username = "a", accountKey = "XTREAM:a")
            assertTrue(db.sourceDao().insertPlaylist(server) > 0)
            assertTrue(db.sourceDao().insertPlaylist(server.copy(username = "b", accountKey = "XTREAM:b")) > 0)
            assertEquals(-1L, db.sourceDao().insertPlaylist(server))
            assertEquals(-1L, db.sourceDao().insertPlaylist(PlaylistSourceEntity(name = "Again", url = "http://example.com/a.m3u")))
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
