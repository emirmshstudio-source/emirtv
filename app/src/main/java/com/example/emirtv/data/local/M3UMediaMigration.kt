package com.example.emirtv.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.emirtv.data.parser.M3UMediaClassifier

/** Upgrades already downloaded catalogues without a network request or a catalogue-sized list. */
val M3U_MEDIA_MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN contentKind TEXT NOT NULL DEFAULT 'LIVE'")
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN mediaId TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN seriesKey TEXT")
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN seriesTitle TEXT")
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN season INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE m3u_entries ADD COLUMN episode INTEGER NOT NULL DEFAULT 1")
        db.compileStatement("UPDATE m3u_entries SET contentKind=?, mediaId=?, seriesKey=?, seriesTitle=?, season=?, episode=? WHERE generation=? AND position=?").use { update ->
            db.query("SELECT generation, position, name, category, streamUrl FROM m3u_entries").use { rows ->
                while (rows.moveToNext()) {
                    val media = M3UMediaClassifier.classify(rows.getString(2), rows.getString(3), rows.getString(4))
                    if (media.kind == M3UMediaClassifier.LIVE) continue
                    update.clearBindings()
                    update.bindString(1, media.kind); update.bindString(2, media.id)
                    media.seriesKey?.let { update.bindString(3, it) } ?: update.bindNull(3)
                    media.seriesTitle?.let { update.bindString(4, it) } ?: update.bindNull(4)
                    update.bindLong(5, media.season.toLong()); update.bindLong(6, media.episode.toLong())
                    update.bindString(7, rows.getString(0)); update.bindLong(8, rows.getLong(1))
                    update.executeUpdateDelete()
                }
            }
        }
        db.execSQL("CREATE INDEX index_m3u_entries_generation_contentKind_category_position ON m3u_entries(generation, contentKind, category, position)")
        db.execSQL("CREATE INDEX index_m3u_entries_generation_contentKind_position ON m3u_entries(generation, contentKind, position)")
        db.execSQL("CREATE INDEX index_m3u_entries_generation_mediaId ON m3u_entries(generation, mediaId)")
        db.execSQL("CREATE INDEX index_m3u_entries_generation_seriesKey_season_episode ON m3u_entries(generation, seriesKey, season, episode)")
        db.execSQL("CREATE TABLE m3u_series (generation TEXT NOT NULL, seriesKey TEXT NOT NULL, seriesId INTEGER NOT NULL, name TEXT NOT NULL, category TEXT NOT NULL, logoUrl TEXT, numSeasons INTEGER NOT NULL, PRIMARY KEY(generation, seriesKey))")
        db.execSQL("CREATE UNIQUE INDEX index_m3u_series_generation_seriesId ON m3u_series(generation, seriesId)")
        db.execSQL("CREATE INDEX index_m3u_series_generation_category_seriesId ON m3u_series(generation, category, seriesId)")
        db.execSQL("INSERT INTO m3u_series SELECT generation, seriesKey, MIN(position)+1, seriesTitle, category, MAX(logoUrl), COUNT(DISTINCT season) FROM m3u_entries WHERE contentKind='SERIES' GROUP BY generation, seriesKey")
    }
}
