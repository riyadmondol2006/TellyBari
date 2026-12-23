package com.riyadm.tellybari.core.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Every schema change since the first release. There is no destructive fallback: a missing migration must fail a test,
 * never wipe a viewer's favorites. Released migrations are never edited.
 */
internal object Migrations {
    /** Accounts (Xtream, Stalker) next to playlist links; several accounts may use one server address. */
    private val V1_TO_V2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE playlist_sources ADD COLUMN type TEXT NOT NULL DEFAULT 'M3U'")
            db.execSQL("ALTER TABLE playlist_sources ADD COLUMN account_key TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE playlist_sources ADD COLUMN username TEXT")
            db.execSQL("ALTER TABLE playlist_sources ADD COLUMN password TEXT")
            db.execSQL("ALTER TABLE playlist_sources ADD COLUMN mac_address TEXT")
            db.execSQL("DROP INDEX IF EXISTS index_playlist_sources_url")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_sources_url_account_key " +
                    "ON playlist_sources (url, account_key)",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(V1_TO_V2)
}
