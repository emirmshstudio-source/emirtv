package com.example.emirtv.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChannelEntity::class, EpgProgramEntity::class, PlaylistEntity::class, MediaResumeEntity::class,
        M3UCatalogEntity::class, M3UEntryEntity::class, M3USeriesEntity::class],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun channelDao(): ChannelDao
    abstract fun epgDao(): EpgDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun mediaResumeDao(): MediaResumeDao
    abstract fun m3uCatalogDao(): M3UCatalogDao

    companion object {
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `media_resume` (`contentKey` TEXT NOT NULL, " +
                    "`entryJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`contentKey`))")
            }
        }
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase? {
            return try {
                INSTANCE ?: synchronized(this) {
                    val instance = Room.databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        "emirtv_database"
                    ).addMigrations(MIGRATION_3_4, M3U_CATALOG_MIGRATION_4_5, M3U_MEDIA_MIGRATION_5_6)
                        .addCallback(DemoPlaylistMigration)
                        .build()
                    INSTANCE = instance
                    instance
                }
            } catch (t: Throwable) {
                // Room compiler (KSP/kapt) bytecode eksik olsa dahi uygulamanın çökmesini engelle
                t.printStackTrace()
                null
            }
        }
    }
}
