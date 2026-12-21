package com.reel_library.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.reel_library.app.data.model.FolderEntity
import com.reel_library.app.data.model.ReelEntity
import com.reel_library.app.data.model.ReelFtsEntity
import com.reel_library.app.data.model.TokenUsageEntity

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ReelEntity::class, ReelFtsEntity::class, TokenUsageEntity::class, FolderEntity::class],
    version = 7,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun reelDao(): ReelDao
    abstract fun tokenUsageDao(): TokenUsageDao
    abstract fun folderDao(): FolderDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reels ADD COLUMN userNotes TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reels ADD COLUMN transcriptNote TEXT")
                db.execSQL(
                    """
                    UPDATE reels
                    SET transcript = NULL,
                        transcriptNote = 'Spoken audio was not transcribed on a previous import. Retry transcription.'
                    WHERE lower(transcript) = 'not available'
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reels ADD COLUMN isContentOverride INTEGER DEFAULT NULL")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS folders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        iconKey TEXT NOT NULL,
                        colorHex TEXT NOT NULL,
                        tagsJson TEXT NOT NULL,
                        isContentFolder INTEGER NOT NULL DEFAULT 0,
                        isDefault INTEGER NOT NULL DEFAULT 0,
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_folders_name ON folders (name)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_folders_sortOrder ON folders (sortOrder)")
                db.execSQL("ALTER TABLE reels ADD COLUMN folderId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE reels ADD COLUMN isFolderManual INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reels_folderId ON reels (folderId)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS token_usage_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        dateString TEXT NOT NULL,
                        monthString TEXT NOT NULL,
                        engineType TEXT NOT NULL,
                        provider TEXT NOT NULL,
                        promptTokens INTEGER NOT NULL,
                        completionTokens INTEGER NOT NULL,
                        totalTokens INTEGER NOT NULL,
                        latencyMs INTEGER NOT NULL,
                        statusCode TEXT NOT NULL,
                        errorDetails TEXT,
                        payloadSnippet TEXT
                    )
                    """
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val oldDb = appContext.getDatabasePath("reel_recall.db")
                val newDb = appContext.getDatabasePath("reel_library.db")

                // Seamlessly migrate existing database files if old exists and new does not yet
                if (oldDb.exists() && !newDb.exists()) {
                    try {
                        newDb.parentFile?.mkdirs()
                        oldDb.copyTo(newDb, overwrite = true)
                        val oldWal = java.io.File(oldDb.parentFile, "reel_recall.db-wal")
                        val newWal = java.io.File(newDb.parentFile, "reel_library.db-wal")
                        if (oldWal.exists()) oldWal.copyTo(newWal, overwrite = true)
                        val oldShm = java.io.File(oldDb.parentFile, "reel_recall.db-shm")
                        val newShm = java.io.File(newDb.parentFile, "reel_library.db-shm")
                        if (oldShm.exists()) oldShm.copyTo(newShm, overwrite = true)
                        android.util.Log.i("AppDatabase", "Successfully migrated reel_recall.db to reel_library.db")
                    } catch (e: Exception) {
                        android.util.Log.e("AppDatabase", "Error migrating database files", e)
                    }
                }

                val instance = Room.databaseBuilder(
                    appContext,
                    AppDatabase::class.java,
                    "reel_library.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

