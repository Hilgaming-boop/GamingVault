package com.example.data.repository

import android.content.Context
import com.example.data.local.ArticleEntity
import com.example.data.local.GamingVaultDao
import com.example.data.local.PreferencesRepository
import com.example.data.local.UpdateAlertEntity
import com.example.data.model.Article
import com.example.data.model.SyncBannerState
import com.example.data.model.UpdateAlert
import com.example.data.model.normalizeArticleUrl
import com.example.data.remote.HilGamingFeedClient
import com.example.data.seed.HilGamingSeedCatalog
import com.example.notifications.NotificationHelper
import com.example.notifications.UpdateCheckWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GamingVaultRepository(
    private val context: Context,
    private val dao: GamingVaultDao,
    private val feedClient: HilGamingFeedClient,
    private val preferencesRepository: PreferencesRepository,
) {
    private val syncMutex = Mutex()

    val allArticles: Flow<List<Article>> = dao.observeAllArticles().map { list ->
        list.map { it.toDomain() }
    }

    val bookmarkedArticles: Flow<List<Article>> = dao.observeBookmarkedArticles().map { list ->
        list.map { it.toDomain() }
    }

    val recentlyReadArticles: Flow<List<Article>> = dao.observeRecentlyRead().map { list ->
        list.map { it.toDomain() }
    }

    val alerts: Flow<List<UpdateAlert>> = dao.observeAllAlerts().map { list ->
        list.map { it.toDomain() }
    }

    val unreadAlertCount: Flow<Int> = dao.observeUnreadAlertCount()

    fun observeArticle(articleId: String): Flow<Article?> =
        dao.observeArticleById(articleId).map { it?.toDomain() }

    suspend fun articleExists(articleId: String): Boolean = withContext(Dispatchers.IO) {
        dao.getArticleById(articleId) != null
    }

    suspend fun findArticleIdByUrl(rawUrl: String): String? = withContext(Dispatchers.IO) {
        val norm = normalizeArticleUrl(rawUrl)
        if (norm.isBlank()) return@withContext null
        dao.findByNormalizedUrl(norm)?.id
    }

    suspend fun ensureSeeded() {
        withContext(Dispatchers.IO) {
            if (dao.getArticleCount() == 0) {
                dao.insertArticlesIgnore(HilGamingSeedCatalog.articles.map { ArticleEntity.fromDomain(it) })
            }
            if (dao.getAlertCount() == 0) {
                dao.insertAlertsIgnore(HilGamingSeedCatalog.initialAlerts.map { UpdateAlertEntity.fromDomain(it) })
            }
        }
    }

    suspend fun setBookmarked(articleId: String, bookmarked: Boolean) {
        withContext(Dispatchers.IO) { dao.setBookmarked(articleId, bookmarked) }
    }

    suspend fun markArticleRead(articleId: String) {
        withContext(Dispatchers.IO) { dao.markRead(articleId, System.currentTimeMillis()) }
    }

    suspend fun clearReadingHistory() {
        withContext(Dispatchers.IO) { dao.clearReadingHistory() }
    }

    suspend fun markAlertRead(alertId: String) {
        withContext(Dispatchers.IO) { dao.markAlertRead(alertId) }
    }

    suspend fun markAllAlertsRead() {
        withContext(Dispatchers.IO) { dao.markAllAlertsRead() }
    }

    suspend fun unlockArticleFor24Hours(articleId: String) {
        preferencesRepository.unlockArticleFor24Hours(articleId)
    }

    suspend fun triggerPreviewNotification(article: Article): Boolean {
        val now = System.currentTimeMillis()
        val alert = UpdateAlert(
            id = "preview-$now",
            articleId = article.id,
            title = "GamingVault Update Alert",
            message = article.title,
            category = article.category,
            timestampEpochMs = now,
            isUnread = true,
            isTestAlert = true,
            labelText = article.primaryLabel,
        )
        withContext(Dispatchers.IO) {
            dao.insertAlert(UpdateAlertEntity.fromDomain(alert))
        }
        return NotificationHelper.showArticleNotification(
            context = context,
            article = article,
            badgeText = "Preview Alert",
            notificationId = now.toInt(),
        )
    }

    suspend fun syncIfStale(
        minIntervalMs: Long = FIVE_MINUTES_MS,
        notifyOnNew: Boolean = true,
        onProgress: ((String) -> Unit)? = null,
    ): SyncBannerState? {
        val prefs = preferencesRepository.current()
        val now = System.currentTimeMillis()
        val hasOnlyStarter = withContext(Dispatchers.IO) { dao.getLiveArticleCount() == 0 }
        if (!hasOnlyStarter && !prefs.retryQueued && now - prefs.lastSyncEpochMs < minIntervalMs) {
            return null
        }
        return syncFromWebsite(notifyOnNew = notifyOnNew, onProgress = onProgress)
    }

    suspend fun syncFromWebsite(
        notifyOnNew: Boolean = true,
        onProgress: ((String) -> Unit)? = null,
    ): SyncBannerState = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            ensureSeeded()
            val prefs = preferencesRepository.current()
            val now = System.currentTimeMillis()
            val timeStamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))

            onProgress?.invoke("Connecting to hilgaming.online…")
            when (
                val result = feedClient.fetchAllBloggerPosts { loaded, total, batch ->
                    onProgress?.invoke("Syncing batch $batch • $loaded/$total posts")
                }
            ) {
                is HilGamingFeedClient.FetchResult.Success -> {
                    UpdateCheckWorker.cancelPendingRetry(context)

                    val hadStarterOnly = dao.getLiveArticleCount() == 0
                    val existingIds = dao.getAllArticleIds().toSet()
                    val bookmarkedIds = dao.getBookmarkedIds().toSet()

                    val mergedEntities = result.articles.map { remote ->
                        val existing = if (remote.id in existingIds) dao.getArticleById(remote.id) else null
                        ArticleEntity.fromDomain(
                            remote.copy(
                                isBookmarked = existing?.isBookmarked ?: (remote.id in bookmarkedIds),
                                isRead = existing?.isRead ?: false,
                                lastReadEpochMs = existing?.lastReadEpochMs ?: 0L,
                                isStarterSeed = false,
                                isLiveSynced = true,
                            )
                        )
                    }

                    if (hadStarterOnly) {
                        dao.deleteStarterAlerts()
                        dao.deleteStarterSeeds()
                    }
                    dao.upsertArticles(mergedEntities)

                    val trulyNew = if (hadStarterOnly) {
                        result.articles.sortedByDescending { it.publishedEpochMs }.take(5)
                    } else {
                        result.articles
                            .filter { it.id !in existingIds }
                            .sortedByDescending { it.publishedEpochMs }
                    }

                    if (trulyNew.isNotEmpty()) {
                        trulyNew.take(5).forEach { article ->
                            dao.insertAlert(
                                UpdateAlertEntity.fromDomain(
                                    UpdateAlert(
                                        id = "live-alert-${article.id}",
                                        articleId = article.id,
                                        title = "New ${article.primaryLabel} Post",
                                        message = article.title,
                                        category = article.category,
                                        timestampEpochMs = article.publishedEpochMs,
                                        isUnread = true,
                                        labelText = article.primaryLabel,
                                    )
                                )
                            )
                        }

                        if (!hadStarterOnly && notifyOnNew && prefs.notificationsEnabled) {
                            val newest = trulyNew.firstOrNull { article ->
                                article.tags.any { prefs.isLabelSubscribed(it) } ||
                                    prefs.isLabelSubscribed(article.primaryLabel)
                            }
                            if (newest != null) {
                                NotificationHelper.showArticleNotification(
                                    context = context,
                                    article = newest,
                                    badgeText = "New on HilGaming",
                                )
                            }
                        }
                    }

                    val sourceSuffix = if (result.usedRssFallback) " (RSS)" else ""
                    val summary = if (hadStarterOnly) {
                        "Loaded ${result.articles.size} live posts$sourceSuffix ($timeStamp)"
                    } else if (trulyNew.isNotEmpty()) {
                        "${trulyNew.size} new post(s) • ${result.articles.size} cached$sourceSuffix ($timeStamp)"
                    } else {
                        "Up to date • ${result.articles.size} posts$sourceSuffix ($timeStamp)"
                    }
                    preferencesRepository.recordSyncResult(now, summary, retryQueued = false)
                    SyncBannerState.Success(summary)
                }

                is HilGamingFeedClient.FetchResult.Unavailable -> {
                    UpdateCheckWorker.enqueueImmediateRetry(context)
                    val summary = "Offline · retrying automatically ($timeStamp)"
                    preferencesRepository.recordSyncResult(now, summary, retryQueued = true)
                    SyncBannerState.OfflineFallback(result.reason, retryQueued = true)
                }
            }
        }
    }

    companion object {
        const val FIVE_MINUTES_MS = 5 * 60_000L
    }
}
