package com.example.data.remote

import com.example.data.model.Article
import com.example.data.model.ArticleBlock
import com.example.data.model.ArticleCategory
import com.example.data.model.normalizeArticleUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class HilGamingFeedClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val baseUrl = "https://www.hilgaming.online"
    private val batchSize = 50
    private val maxPosts = 300

    sealed interface FetchResult {
        data class Success(
            val articles: List<Article>,
            val totalAvailable: Int,
            val batchesLoaded: Int,
            val usedRssFallback: Boolean = false,
        ) : FetchResult

        data class Unavailable(val reason: String) : FetchResult
    }

    fun fetchAllBloggerPosts(
        onProgress: ((loaded: Int, totalEstimate: Int, batchIndex: Int) -> Unit)? = null,
    ): FetchResult {
        val jsonResult = fetchJsonFeed(onProgress)
        if (jsonResult != null) return jsonResult

        val rssResult = fetchRssFallback(onProgress)
        if (rssResult != null) return rssResult

        return FetchResult.Unavailable(
            "Could not reach hilgaming.online right now. Showing your cached offline library."
        )
    }

    private fun fetchJsonFeed(
        onProgress: ((loaded: Int, totalEstimate: Int, batchIndex: Int) -> Unit)?,
    ): FetchResult.Success? {
        val collected = LinkedHashMap<String, Article>()
        var startIndex = 1
        var totalAvailable = 0
        var batchIndex = 0
        var anyBatchSucceeded = false

        while (collected.size < maxPosts) {
            batchIndex++
            val url = "$baseUrl/feeds/posts/default?alt=json&max-results=$batchSize&start-index=$startIndex"
            val body = executeGet(url, "application/json") ?: break
            val parsed = parseBloggerBatch(body) ?: break

            anyBatchSucceeded = true
            if (parsed.totalResults > 0) {
                totalAvailable = minOf(parsed.totalResults, maxPosts)
            }

            if (parsed.articles.isEmpty()) break

            parsed.articles.forEach { article ->
                if (collected.size < maxPosts) {
                    collected.putIfAbsent(article.id, article)
                }
            }

            onProgress?.invoke(collected.size, totalAvailable.coerceAtLeast(collected.size), batchIndex)

            if (parsed.articles.size < batchSize) break
            if (parsed.totalResults > 0 && startIndex + batchSize > parsed.totalResults) break
            startIndex += batchSize
        }

        return if (anyBatchSucceeded && collected.isNotEmpty()) {
            FetchResult.Success(
                articles = collected.values.toList(),
                totalAvailable = totalAvailable.coerceAtLeast(collected.size),
                batchesLoaded = batchIndex,
                usedRssFallback = false,
            )
        } else {
            null
        }
    }

    private fun fetchRssFallback(
        onProgress: ((loaded: Int, totalEstimate: Int, batchIndex: Int) -> Unit)?,
    ): FetchResult.Success? {
        val collected = LinkedHashMap<String, Article>()
        var startIndex = 1
        var batchIndex = 0

        while (collected.size < maxPosts) {
            batchIndex++
            val url = "$baseUrl/feeds/posts/default?alt=rss&max-results=$batchSize&start-index=$startIndex"
            val body = executeGet(url, "application/rss+xml, application/xml, text/xml") ?: break
            val batch = parseRssBatch(body) ?: break
            if (batch.isEmpty()) break

            batch.forEach { article ->
                if (collected.size < maxPosts) {
                    collected.putIfAbsent(article.id, article)
                }
            }
            onProgress?.invoke(collected.size, collected.size, batchIndex)
            if (batch.size < batchSize) break
            startIndex += batchSize
        }

        return if (collected.isNotEmpty()) {
            FetchResult.Success(
                articles = collected.values.toList(),
                totalAvailable = collected.size,
                batchesLoaded = batchIndex,
                usedRssFallback = true,
            )
        } else {
            null
        }
    }

    private data class BatchResult(val articles: List<Article>, val totalResults: Int)

    private fun executeGet(url: String, accept: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GamingVault-Android/2.1 (+https://www.hilgaming.online/)")
            .header("Accept", accept)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    private fun parseBloggerBatch(json: String): BatchResult? = runCatching {
        val root = JSONObject(json)
        val feed = root.optJSONObject("feed") ?: return null
        val total = feed.optJSONObject("openSearch\$totalResults")
            ?.optString("\$t")?.toIntOrNull() ?: 0
        val entries = feed.optJSONArray("entry") ?: return BatchResult(emptyList(), total)

        val articles = buildList {
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val title = entry.optJSONObject("title")?.optString("\$t")?.trim().orEmpty()
                if (title.isBlank()) continue

                val rawHtml = entry.optJSONObject("content")?.optString("\$t")
                    ?: entry.optJSONObject("summary")?.optString("\$t")
                    ?: ""

                val link = extractBloggerAlternateLink(entry) ?: baseUrl
                val postIdRaw = entry.optJSONObject("id")?.optString("\$t")?.ifBlank { link } ?: link
                val published = entry.optJSONObject("published")?.optString("\$t")
                    ?: entry.optJSONObject("updated")?.optString("\$t")
                    ?: ""
                val epochMs = parseDateString(published)

                val author = entry.optJSONArray("author")
                    ?.optJSONObject(0)
                    ?.optJSONObject("name")
                    ?.optString("\$t")
                    ?.trim()
                    ?.ifBlank { "HilGaming" }
                    ?: "HilGaming"

                val labels = buildList {
                    val cats = entry.optJSONArray("category")
                    if (cats != null) {
                        for (c in 0 until cats.length()) {
                            cats.optJSONObject(c)?.optString("term")?.trim()
                                ?.takeIf { it.isNotBlank() }
                                ?.let { add(it) }
                        }
                    }
                }

                val rawThumb = entry.optJSONObject("media\$thumbnail")?.optString("url")
                    ?.let { BloggerArticleParser.normalizeSafeHttpsUrl(it) }
                    ?.let { BloggerArticleParser.upgradeBloggerImageSize(it) }

                add(
                    buildArticle(
                        postIdRaw = postIdRaw,
                        title = title,
                        rawHtml = rawHtml,
                        link = link,
                        epochMs = epochMs,
                        author = author,
                        labels = labels,
                        rawThumb = rawThumb,
                        isFeatured = i == 0 && total >= 0,
                    )
                )
            }
        }
        BatchResult(articles = articles, totalResults = total)
    }.getOrNull()

    private fun parseRssBatch(xml: String): List<Article>? = runCatching {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
            // Disable external entities for safe XML parsing
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val articles = mutableListOf<Article>()
        var insideItem = false
        var currentTag = ""
        var title = ""
        var rawHtml = ""
        var link = ""
        var guid = ""
        var pubDate = ""
        var author = "HilGaming"
        var thumbUrl: String? = null
        val labels = mutableListOf<String>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    currentTag = tag
                    if (tag == "item") {
                        insideItem = true
                        title = ""
                        rawHtml = ""
                        link = ""
                        guid = ""
                        pubDate = ""
                        author = "HilGaming"
                        thumbUrl = null
                        labels.clear()
                    } else if (insideItem && tag == "media:thumbnail") {
                        val urlAttr = parser.getAttributeValue(null, "url")
                        thumbUrl = urlAttr?.let { BloggerArticleParser.normalizeSafeHttpsUrl(it) }
                            ?.let { BloggerArticleParser.upgradeBloggerImageSize(it) }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideItem) {
                        val text = parser.text.orEmpty()
                        when (currentTag) {
                            "title" -> title += text
                            "description", "content:encoded" -> rawHtml += text
                            "link" -> link += text
                            "guid" -> guid += text
                            "pubdate" -> pubDate += text
                            "author", "dc:creator" -> {
                                val cleaned = text.trim()
                                if (cleaned.isNotBlank()) author = cleaned
                            }
                            "category" -> {
                                val cleaned = text.trim()
                                if (cleaned.isNotBlank()) labels.add(cleaned)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                    if (tag == "item" && insideItem) {
                        insideItem = false
                        val cleanTitle = title.trim()
                        val cleanLink = link.trim().ifBlank { baseUrl }
                        val postIdRaw = guid.trim().ifBlank { cleanLink }
                        if (cleanTitle.isNotBlank()) {
                            articles.add(
                                buildArticle(
                                    postIdRaw = postIdRaw,
                                    title = cleanTitle,
                                    rawHtml = rawHtml,
                                    link = cleanLink,
                                    epochMs = parseDateString(pubDate.trim()),
                                    author = author,
                                    labels = labels.distinct(),
                                    rawThumb = thumbUrl,
                                    isFeatured = articles.isEmpty(),
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        articles
    }.getOrNull()

    private fun buildArticle(
        postIdRaw: String,
        title: String,
        rawHtml: String,
        link: String,
        epochMs: Long,
        author: String,
        labels: List<String>,
        rawThumb: String?,
        isFeatured: Boolean,
    ): Article {
        val articleId = "post-${abs(postIdRaw.hashCode())}"
        val coverUrl = BloggerArticleParser.extractFirstImageUrl(rawHtml) ?: rawThumb
        val blocks = BloggerArticleParser.parseHtmlToBlocks(
            rawHtml = rawHtml,
            articleTitle = title,
            coverImageUrl = coverUrl,
            articleId = articleId,
        )

        val subtitle = blocks
            .firstOrNull { it is ArticleBlock.Paragraph }
            ?.let { (it as ArticleBlock.Paragraph).richText.text.take(165) }
            ?: BloggerArticleParser.extractPlainSummary(rawHtml, 165).ifBlank {
                "Read the full mobile-formatted update inside GamingVault."
            }

        val wordCount = blocks.sumOf { block ->
            when (block) {
                is ArticleBlock.Paragraph -> block.richText.text.split(' ').size
                is ArticleBlock.Heading -> block.richText.text.split(' ').size
                is ArticleBlock.BulletList -> block.items.sumOf { it.text.split(' ').size }
                is ArticleBlock.Callout -> block.body.split(' ').size
                else -> 0
            }
        }
        val readTime = (wordCount / 180).coerceIn(2, 15)
        val category = inferCategory(title, subtitle, labels)
        val fallbackCover = when (category) {
            ArticleCategory.EA_FC -> "fifa_mod"
            ArticleCategory.PES -> "pes_tactics"
            ArticleCategory.DLS -> "dls_club"
            ArticleCategory.PPSSPP -> "ppsspp_handheld"
            else -> "hero_stadium"
        }
        val dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(epochMs)

        return Article(
            id = articleId,
            title = title,
            subtitle = subtitle,
            category = category,
            author = author,
            publishedLabel = dateLabel,
            publishedEpochMs = epochMs,
            readTimeMinutes = readTime,
            coverKey = fallbackCover,
            remoteImageUrl = coverUrl,
            versionTag = labels.firstOrNull()?.uppercase()?.take(18) ?: "UPDATE",
            platformLabel = "hilgaming.online",
            isOfflineReady = true,
            isFeatured = isFeatured,
            isLiveSynced = true,
            isStarterSeed = false,
            sourcePath = link,
            normalizedUrl = normalizeArticleUrl(link),
            tags = labels.ifEmpty { listOf(category.shortLabel) },
            blocks = blocks,
        )
    }

    private fun extractBloggerAlternateLink(entry: JSONObject): String? {
        val links = entry.optJSONArray("link") ?: return null
        for (i in 0 until links.length()) {
            val l = links.optJSONObject(i) ?: continue
            if (l.optString("rel") == "alternate") {
                return l.optString("href").takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    private fun inferCategory(title: String, body: String, tags: List<String>): ArticleCategory {
        val hay = "$title $body ${tags.joinToString(" ")}".lowercase(Locale.ROOT)
        return when {
            hay.contains("ppsspp") || hay.contains("psp") || hay.contains("emulator") -> ArticleCategory.PPSSPP
            hay.contains("dls") || hay.contains("dream league") || hay.contains("fts") -> ArticleCategory.DLS
            hay.contains("pes") || hay.contains("efootball") || hay.contains("master league") -> ArticleCategory.PES
            hay.contains("fifa") || hay.contains("ea fc") || hay.contains("fc 2") || hay.contains("fc2") -> ArticleCategory.EA_FC
            hay.contains("fix") || hay.contains("guide") || hay.contains("setting") || hay.contains("install") || hay.contains("error") -> ArticleCategory.GUIDES
            else -> ArticleCategory.NEWS
        }
    }

    private fun parseDateString(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
        )
        for (fmt in formats) {
            runCatching {
                SimpleDateFormat(fmt, Locale.US).parse(raw)?.time?.let { return it }
            }
        }
        return System.currentTimeMillis()
    }
}
