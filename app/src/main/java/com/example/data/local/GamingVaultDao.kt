package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GamingVaultDao {

    @Query("SELECT * FROM articles ORDER BY publishedEpochMs DESC")
    fun observeAllArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE id = :articleId LIMIT 1")
    fun observeArticleById(articleId: String): Flow<ArticleEntity?>

    @Query("SELECT * FROM articles WHERE isBookmarked = 1 ORDER BY publishedEpochMs DESC")
    fun observeBookmarkedArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE lastReadEpochMs > 0 ORDER BY lastReadEpochMs DESC LIMIT 12")
    fun observeRecentlyRead(): Flow<List<ArticleEntity>>

    @Query("SELECT COUNT(*) FROM articles")
    suspend fun getArticleCount(): Int

    @Query("SELECT COUNT(*) FROM articles WHERE isStarterSeed = 1")
    suspend fun getStarterSeedCount(): Int

    @Query("SELECT COUNT(*) FROM articles WHERE isLiveSynced = 1")
    suspend fun getLiveArticleCount(): Int

    @Query("SELECT id FROM articles")
    suspend fun getAllArticleIds(): List<String>

    @Query("SELECT id FROM articles WHERE isBookmarked = 1")
    suspend fun getBookmarkedIds(): List<String>

    @Query("SELECT * FROM articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: String): ArticleEntity?

    @Query("SELECT * FROM articles WHERE normalizedUrl = :normalizedUrl LIMIT 1")
    suspend fun findByNormalizedUrl(normalizedUrl: String): ArticleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArticlesIgnore(articles: List<ArticleEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticles(articles: List<ArticleEntity>)

    @Query("DELETE FROM articles WHERE isStarterSeed = 1")
    suspend fun deleteStarterSeeds()

    @Query("DELETE FROM update_alerts WHERE articleId IN (SELECT id FROM articles WHERE isStarterSeed = 1)")
    suspend fun deleteStarterAlerts()

    @Query("UPDATE articles SET isBookmarked = :bookmarked WHERE id = :articleId")
    suspend fun setBookmarked(articleId: String, bookmarked: Boolean)

    @Query("UPDATE articles SET isRead = 1, lastReadEpochMs = :timestamp WHERE id = :articleId")
    suspend fun markRead(articleId: String, timestamp: Long)

    @Query("UPDATE articles SET lastReadEpochMs = 0, isRead = 0")
    suspend fun clearReadingHistory()

    @Query("SELECT * FROM update_alerts ORDER BY timestampEpochMs DESC")
    fun observeAllAlerts(): Flow<List<UpdateAlertEntity>>

    @Query("SELECT COUNT(*) FROM update_alerts WHERE isUnread = 1")
    fun observeUnreadAlertCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM update_alerts")
    suspend fun getAlertCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlert(alert: UpdateAlertEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlertsIgnore(alerts: List<UpdateAlertEntity>)

    @Query("UPDATE update_alerts SET isUnread = 0 WHERE id = :alertId")
    suspend fun markAlertRead(alertId: String)

    @Query("UPDATE update_alerts SET isUnread = 0")
    suspend fun markAllAlertsRead()
}
