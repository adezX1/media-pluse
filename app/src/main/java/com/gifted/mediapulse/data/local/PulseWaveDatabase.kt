package com.gifted.mediapulse.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DownloadedTrackEntity::class,
        ImportedAudioEntity::class,
        SearchHistoryEntity::class,
        VideoProgressEntity::class,
        ImportedVideoEntity::class,
        DeviceFolderEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class PulseWaveDatabase : RoomDatabase() {
    abstract fun audioDao(): AudioDao

    companion object {
        @Volatile
        private var instance: PulseWaveDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `imported_audio` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `durationText` TEXT NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `importedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `video_progress` (
                        `mediaUri` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `lastPositionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaUri`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `imported_videos` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `folderName` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `contentUri` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `importedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `device_folders` (
                        `treeUri` TEXT NOT NULL,
                        `folderName` TEXT NOT NULL,
                        `addedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`treeUri`)
                    )
                    """.trimIndent(),
                )
            }
        }

        fun getInstance(context: Context): PulseWaveDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulseWaveDatabase::class.java,
                    "pulsewave_db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
