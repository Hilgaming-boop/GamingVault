package com.example.ai

import android.util.Log
import com.example.data.model.Article
import com.example.data.model.ArticleBlock
import com.example.data.model.RichSpan
import com.example.data.model.RichText
import com.example.data.model.SpecRow
import com.example.data.model.StepItem
import com.example.i18n.AppLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "ArticleTranslation"
// Flash-Lite with MINIMAL thinking is dramatically faster for translation tasks than Hydrogen.
private const val PRIMARY_MODEL = "gemini-3.5-flash-lite"
private const val FALLBACK_MODEL = "gemini-4-hydrogen"
private const val PRIMARY_STREAM_TIMEOUT_MS = 12_000L
private const val PRIMARY_UNARY_TIMEOUT_MS = 18_000L
private const val FALLBACK_TIMEOUT_MS = 28_000L
private const val MAX_OUTPUT_TOKENS = 8192
private const val MAX_ITEMS_PER_CHUNK = 40
private const val MAX_CHARS_PER_CHUNK = 4_500

private val CONTROL_CHARS_REGEX = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")
private val URL_ONLY_REGEX = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
private val NUMERIC_OR_SIZE_REGEX = Regex("^[\\d.,:/\\-+%()\\s]+(?:kb|mb|gb|tb|fps|hz|p|x|v)?$", RegexOption.IGNORE_CASE)
private val HAS_LETTER_REGEX = Regex("\\p{L}")
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private data class IndexedSegment(
    val id: Int,
    val text: String,
)

class ArticleTranslationRepository {

    private val chunkResponseSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.integer("Exact integer id from the input item."),
                        "text" to Schema.string("Translated text for this item."),
                    ),
                ),
                description = "Translated items keyed by their original id.",
            ),
        ),
    )

    private val sharedSystemInstruction = content {
        text(
            "You translate mobile gaming article snippets cleanly and naturally into the requested target language. " +
                "Each input item has an integer id and text. Return JSON matching the schema with the exact same id values " +
                "and translated text values. Keep game names (EA FC, PES, eFootball, DLS, PPSSPP), brand names " +
                "(HilGaming, GamingVault), version numbers, file formats (APK, OBB, ISO, ZIP), URLs, and numbers intact."
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sharedSystemInstruction,
            generationConfig = generationConfig {
                maxOutputTokens = MAX_OUTPUT_TOKENS
                responseMimeType = "application/json"
                responseSchema = chunkResponseSchema
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
        )

    private val primaryModel by lazy {
        // Ultra-fast translation with MINIMAL thinking.
        createModel(modelName = PRIMARY_MODEL, level = ThinkingLevel.MINIMAL)
    }

    private val fallbackModel by lazy {
        // gemini-4-hydrogen rejects MINIMAL with HTTP 400; always use LOW.
        createModel(modelName = FALLBACK_MODEL, level = ThinkingLevel.LOW)
    }

    suspend fun translateArticle(
        article: Article,
        targetLanguage: AppLanguage,
        onProgress: (completedChunks: Int, totalChunks: Int) -> Unit = { _, _ -> },
    ): Article = withContext(Dispatchers.IO) {
        val targetName = targetLanguageName(targetLanguage)
        val segments = mutableListOf<String>()

        fun capture(text: String): Int {
            val idx = segments.size
            segments.add(text)
            return idx
        }

        val titleIdx = capture(article.title)
        val blockMappers = article.blocks.map { block ->
            buildBlockMapper(block, ::capture)
        }

        // Deduplicate identical strings and skip pure numbers, URLs, or symbols to reduce latency & tokens.
        val uniqueTextToId = LinkedHashMap<String, Int>()
        val segmentToUniqueId = IntArray(segments.size) { -1 }

        segments.forEachIndexed { idx, value ->
            val trimmed = value.trim()
            if (shouldTranslate(trimmed)) {
                val uniqueId = uniqueTextToId.getOrPut(trimmed) { uniqueTextToId.size }
                segmentToUniqueId[idx] = uniqueId
            }
        }

        val uniqueItems = uniqueTextToId.entries.map { (text, id) ->
            IndexedSegment(id = id, text = text)
        }

        val translatedById = HashMap<Int, String>(uniqueItems.size)

        if (uniqueItems.isNotEmpty()) {
            val chunks = chunkItems(uniqueItems)
            val totalChunks = chunks.size
            onProgress(0, totalChunks)

            // Execute sequentially so App Check token refreshes and streaming requests never race.
            chunks.forEachIndexed { index, chunk ->
                val result = translateChunkWithSplitRetry(
                    items = chunk,
                    targetLanguageName = targetName,
                    allowSplit = true,
                )
                translatedById.putAll(result)
                onProgress(index + 1, totalChunks)
            }
        }

        val translatedSegments = segments.mapIndexed { idx, original ->
            val uniqueId = segmentToUniqueId[idx]
            if (uniqueId < 0) {
                original
            } else {
                translatedById[uniqueId]?.takeIf { it.isNotBlank() } ?: original
            }
        }

        article.copy(
            title = translatedSegments[titleIdx],
            blocks = blockMappers.map { apply -> apply(translatedSegments) },
        )
    }

    private fun shouldTranslate(text: String): Boolean {
        if (text.length < 2) return false
        if (!HAS_LETTER_REGEX.containsMatchIn(text)) return false
        if (URL_ONLY_REGEX.matches(text)) return false
        if (NUMERIC_OR_SIZE_REGEX.matches(text)) return false
        return true
    }

    private fun targetLanguageName(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH -> "English"
        AppLanguage.SPANISH -> "Spanish"
        AppLanguage.PORTUGUESE -> "Portuguese"
        AppLanguage.FRENCH -> "French"
        AppLanguage.INDONESIAN -> "Indonesian (Bahasa Indonesia)"
        AppLanguage.ARABIC -> "Arabic"
        AppLanguage.SYSTEM -> language.resolveLocale().displayLanguage.ifBlank { "English" }
    }

    private fun chunkItems(items: List<IndexedSegment>): List<List<IndexedSegment>> {
        val result = mutableListOf<List<IndexedSegment>>()
        var current = mutableListOf<IndexedSegment>()
        var charCount = 0

        for (item in items) {
            val len = item.text.length
            val exceedsCount = current.size >= MAX_ITEMS_PER_CHUNK
            val exceedsChars = current.isNotEmpty() && (charCount + len) > MAX_CHARS_PER_CHUNK
            if (exceedsCount || exceedsChars) {
                result.add(current)
                current = mutableListOf()
                charCount = 0
            }
            current.add(item)
            charCount += len
        }
        if (current.isNotEmpty()) {
            result.add(current)
        }
        return result
    }

    private suspend fun translateChunkWithSplitRetry(
        items: List<IndexedSegment>,
        targetLanguageName: String,
        allowSplit: Boolean,
    ): Map<Int, String> {
        return try {
            translateChunk(items, targetLanguageName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val shouldSplit = allowSplit && items.size > 1 && (e is ResponseStoppedException || e is JSONException)
            if (!shouldSplit) {
                throw e
            }
            Log.w(TAG, "Chunk of ${items.size} hit ${e.javaClass.simpleName}; splitting in half and retrying", e)
            val mid = items.size / 2
            val left = translateChunkWithSplitRetry(items.subList(0, mid), targetLanguageName, allowSplit = false)
            val right = translateChunkWithSplitRetry(items.subList(mid, items.size), targetLanguageName, allowSplit = false)
            left + right
        }
    }

    private suspend fun translateChunk(
        items: List<IndexedSegment>,
        targetLanguageName: String,
    ): Map<Int, String> {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", sanitizeForJson(item.text)),
            )
        }
        val payload = JSONObject().put("items", arr)
        val prompt = "Translate every item's \"text\" field to $targetLanguageName while preserving each item's exact integer \"id\".\n\n$payload"

        val rawJson = requestJsonWithFallback(prompt)

        if (rawJson.isBlank()) {
            throw IllegalStateException("Translation returned an empty response.")
        }

        val allowedIds = items.mapTo(HashSet(items.size)) { it.id }
        val parsed = parseItemsJson(rawJson, allowedIds)
        if (parsed.isEmpty()) {
            throw IllegalStateException("Translation response did not contain any matching items.")
        }
        return parsed
    }

    private fun sanitizeForJson(value: String): String =
        CONTROL_CHARS_REGEX.replace(value, " ").trim()

    private suspend fun requestJsonWithFallback(prompt: String): String {
        // 1. Primary streaming call (fast TTFT on Flash-Lite)
        try {
            return withTimeout(PRIMARY_STREAM_TIMEOUT_MS) { streamText(primaryModel, prompt) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary stream ($PRIMARY_MODEL) timed out; retrying unary", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonTransientFailure(e)) {
                Log.e(TAG, "Primary stream non-transient error: ${describeThrowable(e)}", e)
                throw e
            }
            Log.w(TAG, "Primary stream error (${describeThrowable(e)}); retrying unary", e)
        }

        // 2. Primary unary retry (bypasses SSE streaming parser errors surfaced as UnknownException)
        try {
            return withTimeout(PRIMARY_UNARY_TIMEOUT_MS) {
                primaryModel.generateContent(prompt).text.orEmpty()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary unary ($PRIMARY_MODEL) timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isNonTransientFailure(e)) {
                Log.e(TAG, "Primary unary non-transient error: ${describeThrowable(e)}", e)
                throw e
            }
            Log.w(TAG, "Primary unary error (${describeThrowable(e)}); falling back to $FALLBACK_MODEL", e)
        }

        // 3. Fallback model (gemini-4-hydrogen, ThinkingLevel.LOW) unary
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            fallbackModel.generateContent(prompt).text.orEmpty()
        }
    }

    private suspend fun streamText(model: GenerativeModel, prompt: String): String {
        val builder = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val text = chunk.text
            if (!text.isNullOrEmpty()) {
                builder.append(text)
            }
        }
        return builder.toString()
    }

    private fun parseItemsJson(rawJson: String, allowedIds: Set<Int>): Map<Int, String> {
        val root = JSONObject(rawJson)
        val arr = root.getJSONArray("items")
        val result = HashMap<Int, String>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("id", -1)
            val text = obj.optString("text", "")
            if (id in allowedIds && text.isNotBlank()) {
                result[id] = text
            }
        }
        return result
    }

    private fun isNonTransientFailure(e: Throwable): Boolean {
        val combined = describeThrowable(e).lowercase()
        if ("app check" in combined || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combined)) {
            return true
        }
        if ("api key" in combined || "permission denied" in combined || "unauthenticated" in combined) {
            return true
        }
        // Only fall back on known transient exceptions, RequestTimeout, Quota, 429/503/504, or UnknownException
        // wrapping network/SSE issues.
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return false
        }
        if (e is ServerException) {
            val transientServer = TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combined) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combined }
            return !transientServer
        }
        // Allow retry when UnknownException wraps a transport/SSE failure (not auth/400/403 above).
        if (e.javaClass.simpleName == "UnknownException" || e is java.io.IOException) {
            return false
        }
        return true
    }

    companion object {
        fun describeThrowable(t: Throwable): String {
            val parts = mutableListOf<String>()
            var current: Throwable? = t
            var depth = 0
            while (current != null && depth < 3) {
                val msg = current.message?.takeIf { it.isNotBlank() }
                parts.add(
                    if (msg != null) "${current.javaClass.simpleName}: $msg"
                    else current.javaClass.simpleName,
                )
                current = current.cause?.takeIf { it !== current }
                depth++
            }
            return parts.joinToString(" -> ")
        }
    }

    private fun buildBlockMapper(
        block: ArticleBlock,
        capture: (String) -> Int,
    ): (List<String>) -> ArticleBlock = when (block) {
        is ArticleBlock.Heading -> {
            val idx = capture(block.richText.text)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(richText = remapRichText(block.richText, out[idx]))
            }
            mapper
        }
        is ArticleBlock.Paragraph -> {
            val idx = capture(block.richText.text)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(richText = remapRichText(block.richText, out[idx]))
            }
            mapper
        }
        is ArticleBlock.Callout -> {
            val titleIdx = capture(block.title)
            val bodyIdx = capture(block.body)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(title = out[titleIdx], body = out[bodyIdx])
            }
            mapper
        }
        is ArticleBlock.BulletList -> {
            val titleIdx = block.title?.let(capture)
            val itemIndices = block.items.map { capture(it.text) }
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(
                    title = titleIdx?.let { out[it] },
                    items = block.items.mapIndexed { i, original ->
                        remapRichText(original, out[itemIndices[i]])
                    },
                )
            }
            mapper
        }
        is ArticleBlock.StepList -> {
            val titleIdx = capture(block.title)
            val stepPairs = block.steps.map { step ->
                Triple(step, capture(step.heading), capture(step.detail))
            }
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(
                    title = out[titleIdx],
                    steps = stepPairs.map { (step, hIdx, dIdx) ->
                        StepItem(number = step.number, heading = out[hIdx], detail = out[dIdx])
                    },
                )
            }
            mapper
        }
        is ArticleBlock.ImageBlock -> {
            val capIdx = block.caption?.let(capture)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(caption = capIdx?.let { out[it] })
            }
            mapper
        }
        is ArticleBlock.YouTubeVideo -> {
            val titleIdx = block.title?.let(capture)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(title = titleIdx?.let { out[it] })
            }
            mapper
        }
        is ArticleBlock.DownloadButton -> {
            val labelIdx = capture(block.label)
            val subIdx = block.subtitle?.let(capture)
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(
                    label = out[labelIdx],
                    subtitle = subIdx?.let { out[it] },
                )
            }
            mapper
        }
        is ArticleBlock.DataTable -> {
            val titleIdx = block.title?.let(capture)
            val headerIndices = block.headers.map(capture)
            val rowIndices = block.rows.map { row -> row.map(capture) }
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(
                    title = titleIdx?.let { out[it] },
                    headers = headerIndices.map { out[it] },
                    rows = rowIndices.map { row -> row.map { out[it] } },
                )
            }
            mapper
        }
        is ArticleBlock.SpecTable -> {
            val titleIdx = capture(block.title)
            val rowPairs = block.rows.map { row -> capture(row.label) to capture(row.value) }
            val mapper: (List<String>) -> ArticleBlock = { out ->
                block.copy(
                    title = out[titleIdx],
                    rows = rowPairs.map { (lIdx, vIdx) ->
                        SpecRow(label = out[lIdx], value = out[vIdx])
                    },
                )
            }
            mapper
        }
    }

    /**
     * Re-attaches link URLs when the exact linked substring still exists in the translated text
     * (e.g. URLs, brand names, game titles). Drops stale UTF-16 character offsets safely to prevent
     * index corruption or crashes on translated text of different lengths.
     */
    private fun remapRichText(original: RichText, translated: String): RichText {
        if (original.spans.isEmpty()) return RichText.plain(translated)
        val preservedSpans = buildList {
            original.spans.forEach { span ->
                val url = span.linkUrl ?: return@forEach
                val safeStart = span.start.coerceIn(0, original.text.length)
                val safeEnd = span.end.coerceIn(safeStart, original.text.length)
                val token = original.text.substring(safeStart, safeEnd).trim()
                if (token.isNotEmpty()) {
                    val matchIndex = translated.indexOf(token, ignoreCase = true)
                    if (matchIndex >= 0 && matchIndex + token.length <= translated.length) {
                        add(
                            RichSpan(
                                start = matchIndex,
                                end = matchIndex + token.length,
                                isBold = span.isBold,
                                isItalic = span.isItalic,
                                linkUrl = url,
                            ),
                        )
                    }
                }
            }
        }
        return RichText(text = translated, spans = preservedSpans)
    }
}
