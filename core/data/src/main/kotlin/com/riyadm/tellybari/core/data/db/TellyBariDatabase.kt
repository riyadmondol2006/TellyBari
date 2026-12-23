package com.riyadm.tellybari.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.PlaylistSource

@Database(
    entities = [
        PlaylistSourceEntity::class,
        EpgSourceEntity::class,
        ChannelEntity::class,
        StreamEntity::class,
        ChannelCategoryEntity::class,
        ChannelLanguageEntity::class,
        ChannelNumberEntity::class,
        ChannelPrefEntity::class,
        FavoriteGroupEntity::class,
        FavoriteItemEntity::class,
        HistoryEntity::class,
        ProgramEntity::class,
        ReminderEntity::class,
        MetaEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class TellyBariDatabase : RoomDatabase() {
    abstract fun channelDao(): ChannelDao
    abstract fun categoryDao(): CategoryDao
    abstract fun languageDao(): LanguageDao
    abstract fun streamDao(): StreamDao
    abstract fun sourceDao(): SourceDao
    abstract fun numberDao(): NumberDao
    abstract fun prefsDao(): PrefsDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao
    abstract fun programDao(): ProgramDao
    abstract fun reminderDao(): ReminderDao
    abstract fun metaDao(): MetaDao

    companion object {
        const val FILE_NAME = "tellybari.db"

        fun build(context: Context): TellyBariDatabase =
            Room.databaseBuilder(context.applicationContext, TellyBariDatabase::class.java, FILE_NAME)
                // WAL even on low-RAM devices (AUTOMATIC would pick TRUNCATE there), so the UI keeps reading while
                // a playlist import transaction is running.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(SeedCallback)
                .addMigrations(*Migrations.ALL)
                .build()

        /** In-memory instance for tests. */
        fun inMemory(context: Context): TellyBariDatabase =
            Room.inMemoryDatabaseBuilder(context.applicationContext, TellyBariDatabase::class.java)
                .addCallback(SeedCallback)
                .build()
    }

    /**
     * Rows that must always exist: the built-in IPTV-org playlist (id 1) and the default favorites group (id 1).
     * Inserted with OR IGNORE on every open, so a damaged/older database is repaired too.
     */
    private object SeedCallback : Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.execSQL(
                "INSERT OR IGNORE INTO playlist_sources (id, name, url, enabled, is_built_in, channel_count) VALUES (?, ?, ?, 1, 1, 0)",
                arrayOf<Any>(PlaylistSource.DEFAULT_ID, PlaylistSource.DEFAULT_NAME, PlaylistSource.DEFAULT_URL),
            )
            db.execSQL(
                "INSERT OR IGNORE INTO favorite_groups (id, name, position) VALUES (?, ?, 0)",
                arrayOf<Any>(FavoriteGroup.DEFAULT_ID, DEFAULT_GROUP_NAME),
            )
        }
    }
}

/**
 * Stored name of the built-in group. The UI shows its own localised label for [FavoriteGroup.DEFAULT_ID];
 * this value is only what ends up in backups.
 */
const val DEFAULT_GROUP_NAME = "Favorites"
