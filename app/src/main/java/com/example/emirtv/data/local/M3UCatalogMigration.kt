package com.example.emirtv.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val M3U_CATALOG_MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS m3u_catalogs (playlistId TEXT NOT NULL PRIMARY KEY, generation TEXT NOT NULL, entryCount INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS m3u_entries (generation TEXT NOT NULL, position INTEGER NOT NULL, channelId TEXT NOT NULL, name TEXT NOT NULL, category TEXT NOT NULL, logoUrl TEXT, streamUrl TEXT NOT NULL, userAgent TEXT, referer TEXT, sourceType TEXT, resolverKey TEXT, isFavorite INTEGER NOT NULL, PRIMARY KEY(generation, position))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_m3u_entries_generation_category_position ON m3u_entries(generation, category, position)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_m3u_entries_generation_channelId ON m3u_entries(generation, channelId)")
    }
}
