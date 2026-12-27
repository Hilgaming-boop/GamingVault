package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ArticleEntity::class, UpdateAlertEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class GamingVaultDatabase : RoomDatabase() {
    abstract fun vaultDao(): GamingVaultDao

    companion object {
        @Volatile
        private var instance: GamingVaultDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE articles ADD COLUMN isStarterSeed INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE articles ADD COLUMN normalizedUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE articles ADD COLUMN rawHtml TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE articles SET isStarterSeed = 0 WHERE isLiveSynced = 1")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS articles_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        subtitle TEXT NOT NULL,
                        categoryId TEXT NOT NULL,
                        author TEXT NOT NULL,
                        publishedLabel TEXT NOT NULL,
                        publishedEpochMs INTEGER NOT NULL,
                        readTimeMinutes INTEGER NOT NULL,
                        coverKey TEXT NOT NULL,
                        remoteImageUrl TEXT,
                        versionTag TEXT NOT NULL,
                        platformLabel TEXT NOT NULL,
                        isOfflineReady INTEGER NOT NULL,
                        isFeatured INTEGER NOT NULL,
                        isBookmarked INTEGER NOT NULL,
                        isRead INTEGER NOT NULL,
                        lastReadEpochMs INTEGER NOT NULL,
                        isLiveSynced INTEGER NOT NULL,
                        isStarterSeed INTEGER NOT NULL,
                        sourcePath TEXT NOT NULL,
                        normalizedUrl TEXT NOT NULL,
                        tagsCsv TEXT NOT NULL,
                        blocksJson TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO articles_new (
                        id, title, subtitle, categoryId, author, publishedLabel, publishedEpochMs,
                        readTimeMinutes, coverKey, remoteImageUrl, versionTag, platformLabel,
                        isOfflineReady, isFeatured, isBookmarked, isRead, lastReadEpochMs,
                        isLiveSynced, isStarterSeed, sourcePath, normalizedUrl, tagsCsv, blocksJson
                    )
                    SELECT
                        id, title, subtitle, categoryId, author, publishedLabel, publishedEpochMs,
                        readTimeMinutes, coverKey, remoteImageUrl, versionTag, platformLabel,
                        isOfflineReady, isFeatured, isBookmarked, isRead, lastReadEpochMs,
                        isLiveSynced, isStarterSeed, sourcePath, normalizedUrl, tagsCsv, blocksJson
                    FROM articles
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE articles")
                db.execSQL("ALTER TABLE articles_new RENAME TO articles")
                db.execSQL("ALTER TABLE update_alerts ADD COLUMN labelText TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): GamingVaultDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GamingVaultDatabase::class.java,
                    "gaming_vault.db",
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
    }
}
