package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.Article
import com.example.data.model.ArticleBlockSerializer
import com.example.data.model.ArticleCategory
import com.example.data.model.normalizeArticleUrl

@Entity(tableName = "articles")
data class ArticleEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val categoryId: String,
    val author: String,
    val publishedLabel: String,
    val publishedEpochMs: Long,
    val readTimeMinutes: Int,
    val coverKey: String,
    val remoteImageUrl: String?,
    val versionTag: String,
    val platformLabel: String,
    val isOfflineReady: Boolean,
    val isFeatured: Boolean,
    val isBookmarked: Boolean,
    val isRead: Boolean,
    val lastReadEpochMs: Long,
    val isLiveSynced: Boolean,
    val isStarterSeed: Boolean,
    val sourcePath: String,
    val normalizedUrl: String,
    val tagsCsv: String,
    val blocksJson: String,
) {
    fun toDomain(): Article = Article(
        id = id,
        title = title,
        subtitle = subtitle,
        category = ArticleCategory.fromId(categoryId),
        author = author,
        publishedLabel = publishedLabel,
        publishedEpochMs = publishedEpochMs,
        readTimeMinutes = readTimeMinutes,
        coverKey = coverKey,
        remoteImageUrl = remoteImageUrl,
        versionTag = versionTag,
        platformLabel = platformLabel,
        isOfflineReady = isOfflineReady,
        isFeatured = isFeatured,
        isBookmarked = isBookmarked,
        isRead = isRead,
        lastReadEpochMs = lastReadEpochMs,
        isLiveSynced = isLiveSynced,
        isStarterSeed = isStarterSeed,
        sourcePath = sourcePath,
        normalizedUrl = normalizedUrl.ifBlank { normalizeArticleUrl(sourcePath) },
        tags = tagsCsv.split("|").map { it.trim() }.filter { it.isNotEmpty() },
        blocks = ArticleBlockSerializer.decode(blocksJson),
    )

    companion object {
        fun fromDomain(article: Article): ArticleEntity = ArticleEntity(
            id = article.id,
            title = article.title,
            subtitle = article.subtitle,
            categoryId = article.category.id,
            author = article.author,
            publishedLabel = article.publishedLabel,
            publishedEpochMs = article.publishedEpochMs,
            readTimeMinutes = article.readTimeMinutes,
            coverKey = article.coverKey,
            remoteImageUrl = article.remoteImageUrl,
            versionTag = article.versionTag,
            platformLabel = article.platformLabel,
            isOfflineReady = article.isOfflineReady,
            isFeatured = article.isFeatured,
            isBookmarked = article.isBookmarked,
            isRead = article.isRead,
            lastReadEpochMs = article.lastReadEpochMs,
            isLiveSynced = article.isLiveSynced,
            isStarterSeed = article.isStarterSeed,
            sourcePath = article.sourcePath,
            normalizedUrl = article.normalizedUrl.ifBlank { normalizeArticleUrl(article.sourcePath) },
            tagsCsv = article.tags.joinToString("|"),
            blocksJson = ArticleBlockSerializer.encode(article.blocks),
        )
    }
}
