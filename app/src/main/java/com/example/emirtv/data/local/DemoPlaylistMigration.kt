package com.example.emirtv.data.local

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.emirtv.data.DemoPlaylistConfig
import com.example.emirtv.model.PlaylistType

/** Updates only historical demo records, before Room exposes them to observers. */
internal object DemoPlaylistMigration : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        if (!DemoPlaylistConfig.isEnabled) return
        val legacyUrls = DemoPlaylistConfig.legacyUrls
        if (legacyUrls.isEmpty()) return
        val placeholders = legacyUrls.joinToString(",") { "?" }
        db.execSQL(
            "UPDATE playlists SET url = ? " +
                "WHERE name = ? AND type = ? COLLATE NOCASE AND url IN ($placeholders)",
            arrayOf(DemoPlaylistConfig.URL, DemoPlaylistConfig.NAME, PlaylistType.M3U.name, *legacyUrls.toTypedArray())
        )
    }
}
