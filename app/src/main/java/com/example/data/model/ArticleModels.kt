package com.example.data.model

import org.json.JSONArray
import org.json.JSONObject

data class RichSpan(
    val start: Int,
    val end: Int,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val linkUrl: String? = null,
)

data class RichText(
    val text: String,
    val spans: List<RichSpan> = emptyList(),
) {
    companion object {
        fun plain(text: String) = RichText(text = text, spans = emptyList())
    }
}

data class LabelCount(
    val label: String,
    val count: Int,
)

sealed interface ArticleBlock {
    data class Heading(val richText: RichText, val level: Int = 2) : ArticleBlock {
        constructor(text: String, level: Int = 2) : this(RichText.plain(text), level)
    }

    data class Paragraph(val richText: RichText) : ArticleBlock {
        constructor(text: String) : this(RichText.plain(text))
    }

    data class Callout(
        val title: String,
        val body: String,
        val tone: CalloutTone = CalloutTone.TIP,
    ) : ArticleBlock

    data class BulletList(
        val title: String? = null,
        val items: List<RichText>,
        val ordered: Boolean = false,
    ) : ArticleBlock

    data class StepList(val title: String, val steps: List<StepItem>) : ArticleBlock

    data class ImageBlock(val url: String, val caption: String? = null) : ArticleBlock

    data class YouTubeVideo(val videoId: String, val title: String? = null) : ArticleBlock

    data class DownloadButton(
        val label: String,
        val url: String,
        val subtitle: String? = null,
        val unlockKey: String,
    ) : ArticleBlock

    data class DataTable(
        val title: String? = null,
        val headers: List<String>,
        val rows: List<List<String>>,
    ) : ArticleBlock

    data class SpecTable(val title: String, val rows: List<SpecRow>) : ArticleBlock
}

enum class CalloutTone { TIP, UPDATE, NOTE }

data class StepItem(val number: Int, val heading: String, val detail: String)
data class SpecRow(val label: String, val value: String)

data class Article(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: ArticleCategory,
    val author: String,
    val publishedLabel: String,
    val publishedEpochMs: Long,
    val readTimeMinutes: Int,
    val coverKey: String,
    val remoteImageUrl: String? = null,
    val versionTag: String,
    val platformLabel: String,
    val isOfflineReady: Boolean = true,
    val isFeatured: Boolean = false,
    val isBookmarked: Boolean = false,
    val isRead: Boolean = false,
    val lastReadEpochMs: Long = 0L,
    val isLiveSynced: Boolean = false,
    val isStarterSeed: Boolean = false,
    val sourcePath: String = "https://www.hilgaming.online/",
    val normalizedUrl: String = normalizeArticleUrl(sourcePath),
    val tags: List<String> = emptyList(),
    val blocks: List<ArticleBlock> = emptyList(),
) {
    val primaryLabel: String
        get() = tags.firstOrNull { it.isNotBlank() } ?: category.shortLabel
}

data class UpdateAlert(
    val id: String,
    val articleId: String,
    val title: String,
    val message: String,
    val category: ArticleCategory,
    val timestampEpochMs: Long,
    val isUnread: Boolean = true,
    val isTestAlert: Boolean = false,
    val labelText: String = category.shortLabel,
)

enum class ReaderTextSize(val label: String, val scale: Float) {
    SMALL("S", 0.90f),
    MEDIUM("M", 1.00f),
    LARGE("L", 1.12f),
    XLARGE("XL", 1.24f);

    fun next(): ReaderTextSize = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String): ReaderTextSize =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

enum class AlertFrequency(val label: String, val hours: Long) {
    HOURLY("Every 1 hr", 1L),
    SIX_HOURS("Every 6 hrs", 6L),
    DAILY("Daily", 24L);

    companion object {
        fun fromHours(hours: Long): AlertFrequency =
            entries.firstOrNull { it.hours == hours } ?: SIX_HOURS
    }
}

data class UserPreferences(
    val darkTheme: Boolean = true,
    val textSize: ReaderTextSize = ReaderTextSize.MEDIUM,
    val notificationsEnabled: Boolean = true,
    val alertFrequency: AlertFrequency = AlertFrequency.SIX_HOURS,
    /** Empty means "all Blogger labels enabled" until user selectively toggles topics. */
    val mutedLabels: Set<String> = emptySet(),
    val lastSyncEpochMs: Long = 0L,
    val lastSyncSummary: String = "Offline ready",
    val retryQueued: Boolean = false,
    /** Per-article 24-hour rewarded unlock expiry timestamps: articleId -> expiresAtEpochMs. */
    val unlockedArticleExpiries: Map<String, Long> = emptyMap(),
    /** App UI language code ("system", "en", "es", "pt", "fr", "in", "ar"). */
    val appLanguageCode: String = "system",
    val lastUpdateCheckMs: Long = 0L,
    val dismissedVersionCode: Int = 0,
) {
    fun isLabelSubscribed(label: String): Boolean =
        label.lowercase() !in mutedLabels

    fun activeUnlockExpiry(articleId: String, nowMs: Long = System.currentTimeMillis()): Long? {
        val expiry = unlockedArticleExpiries[articleId] ?: return null
        return expiry.takeIf { it > nowMs }
    }
}

fun formatRemainingUnlock(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val remainingMs = (expiresAtMs - nowMs).coerceAtLeast(0L)
    val hours = remainingMs / 3_600_000L
    val minutes = (remainingMs % 3_600_000L) / 60_000L
    return when {
        hours >= 1L -> "Unlocked · ${hours}h left"
        minutes >= 1L -> "Unlocked · ${minutes}m left"
        else -> "Unlocked"
    }
}

sealed interface SyncBannerState {
    data object Idle : SyncBannerState
    data class Syncing(val progressText: String = "Syncing…") : SyncBannerState
    data class Success(val message: String) : SyncBannerState
    data class OfflineFallback(val message: String, val retryQueued: Boolean = true) : SyncBannerState
}

fun normalizeArticleUrl(rawUrl: String): String {
    val trimmed = rawUrl.trim().lowercase()
        .substringBefore('#')
        .substringBefore('?')
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .trimEnd('/')
    return trimmed
}

object ArticleBlockSerializer {

    private fun encodeRichText(rt: RichText): JSONObject {
        val spansArr = JSONArray()
        rt.spans.forEach { s ->
            spansArr.put(
                JSONObject()
                    .put("s", s.start)
                    .put("e", s.end)
                    .put("b", s.isBold)
                    .put("i", s.isItalic)
                    .put("u", s.linkUrl ?: "")
            )
        }
        return JSONObject()
            .put("t", rt.text)
            .put("sp", spansArr)
    }

    private fun decodeRichText(obj: JSONObject?, fallbackText: String = ""): RichText {
        if (obj == null) return RichText.plain(fallbackText)
        val text = obj.optString("t", fallbackText)
        val spansArr = obj.optJSONArray("sp") ?: return RichText.plain(text)
        val spans = buildList {
            for (i in 0 until spansArr.length()) {
                val s = spansArr.optJSONObject(i) ?: continue
                val start = s.optInt("s", 0).coerceIn(0, text.length)
                val end = s.optInt("e", 0).coerceIn(start, text.length)
                if (end > start) {
                    add(
                        RichSpan(
                            start = start,
                            end = end,
                            isBold = s.optBoolean("b", false),
                            isItalic = s.optBoolean("i", false),
                            linkUrl = s.optString("u").ifBlank { null },
                        )
                    )
                }
            }
        }
        return RichText(text, spans)
    }

    fun encode(blocks: List<ArticleBlock>): String {
        val arr = JSONArray()
        blocks.forEach { block ->
            val obj = JSONObject()
            when (block) {
                is ArticleBlock.Heading -> {
                    obj.put("type", "heading")
                    obj.put("rt", encodeRichText(block.richText))
                    obj.put("level", block.level)
                }
                is ArticleBlock.Paragraph -> {
                    obj.put("type", "paragraph")
                    obj.put("rt", encodeRichText(block.richText))
                }
                is ArticleBlock.Callout -> {
                    obj.put("type", "callout")
                    obj.put("title", block.title)
                    obj.put("body", block.body)
                    obj.put("tone", block.tone.name)
                }
                is ArticleBlock.BulletList -> {
                    obj.put("type", "bullets")
                    obj.put("title", block.title ?: "")
                    obj.put("ordered", block.ordered)
                    val items = JSONArray()
                    block.items.forEach { items.put(encodeRichText(it)) }
                    obj.put("items", items)
                }
                is ArticleBlock.StepList -> {
                    obj.put("type", "steps")
                    obj.put("title", block.title)
                    val items = JSONArray()
                    block.steps.forEach { s ->
                        items.put(
                            JSONObject()
                                .put("n", s.number)
                                .put("h", s.heading)
                                .put("d", s.detail)
                        )
                    }
                    obj.put("steps", items)
                }
                is ArticleBlock.ImageBlock -> {
                    obj.put("type", "image")
                    obj.put("url", block.url)
                    obj.put("cap", block.caption ?: "")
                }
                is ArticleBlock.YouTubeVideo -> {
                    obj.put("type", "youtube")
                    obj.put("vid", block.videoId)
                    obj.put("title", block.title ?: "")
                }
                is ArticleBlock.DownloadButton -> {
                    obj.put("type", "download")
                    obj.put("label", block.label)
                    obj.put("url", block.url)
                    obj.put("sub", block.subtitle ?: "")
                    obj.put("key", block.unlockKey)
                }
                is ArticleBlock.DataTable -> {
                    obj.put("type", "table")
                    obj.put("title", block.title ?: "")
                    val headers = JSONArray()
                    block.headers.forEach { headers.put(it) }
                    obj.put("headers", headers)
                    val rows = JSONArray()
                    block.rows.forEach { row ->
                        val rArr = JSONArray()
                        row.forEach { rArr.put(it) }
                        rows.put(rArr)
                    }
                    obj.put("rows", rows)
                }
                is ArticleBlock.SpecTable -> {
                    obj.put("type", "specs")
                    obj.put("title", block.title)
                    val rows = JSONArray()
                    block.rows.forEach { r ->
                        rows.put(JSONObject().put("l", r.label).put("v", r.value))
                    }
                    obj.put("rows", rows)
                }
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(json: String): List<ArticleBlock> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    when (obj.optString("type")) {
                        "heading" -> add(
                            ArticleBlock.Heading(
                                richText = decodeRichText(obj.optJSONObject("rt"), obj.optString("text")),
                                level = obj.optInt("level", 2),
                            )
                        )
                        "paragraph" -> add(
                            ArticleBlock.Paragraph(
                                richText = decodeRichText(obj.optJSONObject("rt"), obj.optString("text")),
                            )
                        )
                        "callout" -> {
                            val tone = runCatching {
                                CalloutTone.valueOf(obj.optString("tone", CalloutTone.TIP.name))
                            }.getOrDefault(CalloutTone.TIP)
                            add(
                                ArticleBlock.Callout(
                                    title = obj.optString("title"),
                                    body = obj.optString("body"),
                                    tone = tone,
                                )
                            )
                        }
                        "bullets" -> {
                            val title = obj.optString("title").ifBlank { null }
                            val ordered = obj.optBoolean("ordered", false)
                            val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                            val items = List(itemsArr.length()) { idx ->
                                val itemObj = itemsArr.optJSONObject(idx)
                                if (itemObj != null) {
                                    decodeRichText(itemObj)
                                } else {
                                    RichText.plain(itemsArr.optString(idx))
                                }
                            }
                            add(ArticleBlock.BulletList(title = title, items = items, ordered = ordered))
                        }
                        "steps" -> {
                            val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                            val steps = List(stepsArr.length()) { idx ->
                                val s = stepsArr.getJSONObject(idx)
                                StepItem(
                                    number = s.optInt("n", idx + 1),
                                    heading = s.optString("h"),
                                    detail = s.optString("d"),
                                )
                            }
                            add(ArticleBlock.StepList(obj.optString("title"), steps))
                        }
                        "image" -> {
                            val url = obj.optString("url")
                            if (url.isNotBlank()) {
                                add(
                                    ArticleBlock.ImageBlock(
                                        url = url,
                                        caption = obj.optString("cap").ifBlank { null },
                                    )
                                )
                            }
                        }
                        "youtube" -> {
                            val vid = obj.optString("vid")
                            if (vid.isNotBlank()) {
                                add(
                                    ArticleBlock.YouTubeVideo(
                                        videoId = vid,
                                        title = obj.optString("title").ifBlank { null },
                                    )
                                )
                            }
                        }
                        "download" -> {
                            val url = obj.optString("url")
                            if (url.isNotBlank()) {
                                add(
                                    ArticleBlock.DownloadButton(
                                        label = obj.optString("label", "Download"),
                                        url = url,
                                        subtitle = obj.optString("sub").ifBlank { null },
                                        unlockKey = obj.optString("key", url.hashCode().toString()),
                                    )
                                )
                            }
                        }
                        "table" -> {
                            val hArr = obj.optJSONArray("headers") ?: JSONArray()
                            val headers = List(hArr.length()) { idx -> hArr.optString(idx) }
                            val rArr = obj.optJSONArray("rows") ?: JSONArray()
                            val rows = List(rArr.length()) { rIdx ->
                                val inner = rArr.optJSONArray(rIdx) ?: JSONArray()
                                List(inner.length()) { cIdx -> inner.optString(cIdx) }
                            }
                            add(
                                ArticleBlock.DataTable(
                                    title = obj.optString("title").ifBlank { null },
                                    headers = headers,
                                    rows = rows,
                                )
                            )
                        }
                        "specs" -> {
                            val rowsArr = obj.optJSONArray("rows") ?: JSONArray()
                            val rows = List(rowsArr.length()) { idx ->
                                val r = rowsArr.getJSONObject(idx)
                                SpecRow(label = r.optString("l"), value = r.optString("v"))
                            }
                            add(ArticleBlock.SpecTable(obj.optString("title"), rows))
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
