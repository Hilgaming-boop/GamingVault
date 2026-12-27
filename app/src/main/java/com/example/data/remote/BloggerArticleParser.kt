package com.example.data.remote

import com.example.data.model.ArticleBlock
import com.example.data.model.RichSpan
import com.example.data.model.RichText
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import kotlin.math.abs

object BloggerArticleParser {

    private val youtubeIdRegex = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val youtubeUrlPatterns = listOf(
        Regex("""(?:youtube(?:-nocookie)?\.com/embed/)([A-Za-z0-9_-]{11})"""),
        Regex("""(?:youtube\.com/watch\?v=)([A-Za-z0-9_-]{11})"""),
        Regex("""(?:youtube\.com/shorts/)([A-Za-z0-9_-]{11})"""),
        Regex("""(?:youtu\.be/)([A-Za-z0-9_-]{11})"""),
    )

    private val stripSelectors = listOf(
        "script",
        "style",
        "noscript",
        "svg",
        "form",
        "input",
        "select",
        "textarea",
        ".countdown",
        "#countdown",
        "[class*=countdown]",
        "[id*=countdown]",
        "[class*=timer]",
        "[id*=timer]",
        ".toc",
        "#toc",
        "[class*=table-of-contents]",
        "[id*=table-of-contents]",
        ".table-of-content",
        ".post-footer",
        ".post-share-buttons",
        ".post-labels",
        ".blog-pager",
        ".comments",
        "#comments",
        ".blogger-footer",
        ".related-posts",
        "[class*=related-post]",
        "[class*=share-button]",
        "[class*=social-share]",
        "[class*=slideshow-nav]",
        "[class*=carousel-control]",
        "[class*=slider-arrow]",
        "[class*=author-box]",
        "a.prev",
        "a.next",
        "button.prev",
        "button.next",
        ".prev",
        ".next",
    )

    private val downloadClassHints = listOf("download", "btn", "button", "dl-btn", "cta", "get-link", "dwn")
    private val ignoredButtonText = listOf("❮", "❯", "‹", "›", "previous", "next", "prev", "←", "→")

    fun parseHtmlToBlocks(
        rawHtml: String,
        articleTitle: String,
        coverImageUrl: String?,
        articleId: String,
    ): List<ArticleBlock> {
        if (rawHtml.isBlank()) return emptyList()

        val doc: Document = Jsoup.parseBodyFragment(rawHtml, "https://www.hilgaming.online/")
        val body = doc.body()

        // 1. Strip website-only clutter before walking DOM
        stripSelectors.forEach { selector ->
            runCatching { body.select(selector).remove() }
        }

        // Remove inline styles and dangerous event handlers
        body.allElements.forEach { el ->
            el.removeAttr("style")
            val attrsToRemove = el.attributes().map { it.key }.filter { it.startsWith("on", ignoreCase = true) }
            attrsToRemove.forEach { el.removeAttr(it) }
        }

        // Remove headings/containers that are purely "Table of Contents"
        body.select("div, section, nav, aside").toList().forEach { el ->
            val clsId = "${el.className()} ${el.id()}".lowercase()
            if (clsId.contains("toc") && el.text().length < 800) {
                el.remove()
            }
        }

        val blocks = mutableListOf<ArticleBlock>()
        walkChildren(body, blocks, articleId)

        // 2. Clean leading duplicate title, cover image, TOC headings & slideshow artifacts
        val cleaned = deduplicateLeadingAndNoise(blocks, articleTitle, coverImageUrl)
        return cleaned
    }

    private val imageExtRegex = Regex("""\.(?:jpg|jpeg|png|webp|avif)(?:\?|$)""", RegexOption.IGNORE_CASE)
    private val bloggerPathSizeRegex = Regex(
        """/(?:s\d{2,4}(?:-[a-zA-Z0-9]+)*|w\d{2,4}(?:-h\d{2,4})?(?:-[a-zA-Z0-9]+)*|h\d{2,4}(?:-[a-zA-Z0-9]+)*)/"""
    )
    private val bloggerParamSizeRegex = Regex(
        """=(?:s\d{2,4}(?:-[a-zA-Z0-9]+)*|w\d{2,4}(?:-h\d{2,4})?(?:-[a-zA-Z0-9]+)*|h\d{2,4}(?:-[a-zA-Z0-9]+)*)(?=$|[&?#])"""
    )

    fun extractFirstImageUrl(rawHtml: String): String? {
        if (rawHtml.isBlank()) return null
        return runCatching {
            val doc = Jsoup.parseBodyFragment(rawHtml, "https://www.hilgaming.online/")
            val img = doc.select("img").firstOrNull() ?: return@runCatching null
            val parentHref = img.parent()
                ?.takeIf { it.tagName().equals("a", ignoreCase = true) }
                ?.absUrl("href")
                ?.takeIf { href ->
                    imageExtRegex.containsMatchIn(href) ||
                        href.contains("googleusercontent.com", ignoreCase = true) ||
                        href.contains("blogspot.com", ignoreCase = true)
                }
            val candidate = parentHref
                ?: img.attr("data-original").ifBlank { null }
                ?: img.attr("data-src").ifBlank { null }
                ?: img.absUrl("src").ifBlank { img.attr("src") }
            normalizeSafeHttpsUrl(candidate)?.let { upgradeBloggerImageSize(it) }
        }.getOrNull()
    }

    fun extractPlainSummary(rawHtml: String, maxChars: Int = 160): String {
        if (rawHtml.isBlank()) return ""
        val doc = Jsoup.parseBodyFragment(rawHtml, "https://www.hilgaming.online/")
        stripSelectors.forEach { selector -> runCatching { doc.body().select(selector).remove() } }
        val text = doc.body().text().replace(Regex("\\s+"), " ").trim()
        return if (text.length <= maxChars) text else text.take(maxChars - 1).substringBeforeLast(' ') + "…"
    }

    fun extractYouTubeId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        for (pattern in youtubeUrlPatterns) {
            val match = pattern.find(url)?.groupValues?.getOrNull(1)
            if (match != null && youtubeIdRegex.matches(match)) return match
        }
        return null
    }

    fun upgradeBloggerImageSize(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return trimmed
        // Strip square-crop modifiers (-c, -p-k-no-nu) and request crisp 1600px uncropped HD images.
        return trimmed
            .replace(bloggerPathSizeRegex, "/s1600/")
            .replace(bloggerParamSizeRegex, "=s1600")
    }

    private fun walkChildren(parent: Element, out: MutableList<ArticleBlock>, articleId: String) {
        val inlineBuffer = mutableListOf<Node>()

        fun flushInlineBuffer() {
            if (inlineBuffer.isEmpty()) return
            val rt = buildRichTextFromNodes(inlineBuffer)
            inlineBuffer.clear()
            if (rt.text.isNotBlank() && !isNoiseText(rt.text)) {
                out.add(ArticleBlock.Paragraph(rt))
            }
        }

        for (child in parent.childNodes()) {
            when (child) {
                is TextNode -> {
                    if (child.text().isNotBlank() || inlineBuffer.isNotEmpty()) {
                        inlineBuffer.add(child)
                    }
                }
                is Element -> {
                    val tag = child.tagName().lowercase()
                    when {
                        tag == "br" -> {
                            flushInlineBuffer()
                        }
                        tag in setOf("h1", "h2", "h3", "h4", "h5", "h6") -> {
                            flushInlineBuffer()
                            val rt = buildRichTextFromElement(child)
                            if (rt.text.isNotBlank() && !isTocHeading(rt.text) && !isNoiseText(rt.text)) {
                                val level = tag.removePrefix("h").toIntOrNull()?.coerceIn(1, 4) ?: 2
                                out.add(ArticleBlock.Heading(rt, level))
                            }
                        }
                        tag == "p" -> {
                            flushInlineBuffer()
                            handleParagraphLike(child, out, articleId)
                        }
                        tag == "ul" || tag == "ol" -> {
                            flushInlineBuffer()
                            val items = child.select("> li").mapNotNull { li ->
                                val rt = buildRichTextFromElement(li)
                                rt.takeIf { it.text.isNotBlank() && !isNoiseText(it.text) }
                            }
                            if (items.isNotEmpty()) {
                                out.add(ArticleBlock.BulletList(items = items, ordered = tag == "ol"))
                            }
                        }
                        tag == "table" -> {
                            flushInlineBuffer()
                            handleTable(child, out, articleId)
                        }
                        tag == "figure" -> {
                            flushInlineBuffer()
                            handleFigure(child, out)
                        }
                        tag == "img" -> {
                            flushInlineBuffer()
                            handleImageElement(child, null, out)
                        }
                        tag == "iframe" -> {
                            flushInlineBuffer()
                            handleIframe(child, out)
                        }
                        tag == "blockquote" -> {
                            flushInlineBuffer()
                            val text = child.text().trim()
                            if (text.isNotBlank()) {
                                out.add(ArticleBlock.Callout(title = "Note", body = text))
                            }
                        }
                        tag == "a" -> {
                            if (isDownloadAnchor(child)) {
                                flushInlineBuffer()
                                handleDownloadAnchor(child, out, articleId)
                            } else if (child.selectFirst("img") != null && child.text().isBlank()) {
                                flushInlineBuffer()
                                val img = child.selectFirst("img")!!
                                handleImageElement(img, child.attr("title").ifBlank { null }, out)
                            } else {
                                val ytId = extractYouTubeId(child.absUrl("href"))
                                if (ytId != null && child.parent() == parent && child.text().length < 60 && parent.children().size > 1) {
                                    // Keep inline link if embedded in a sentence; otherwise emit card
                                    if (inlineBuffer.isEmpty()) {
                                        out.add(ArticleBlock.YouTubeVideo(ytId, child.text().ifBlank { null }))
                                    } else {
                                        inlineBuffer.add(child)
                                    }
                                } else {
                                    inlineBuffer.add(child)
                                }
                            }
                        }
                        tag in setOf("strong", "b", "em", "i", "span", "u", "code") -> {
                            // Blogger sometimes wraps block images/tables/downloads inside span/b
                            if (hasNestedBlockElements(child)) {
                                flushInlineBuffer()
                                walkChildren(child, out, articleId)
                            } else {
                                inlineBuffer.add(child)
                            }
                        }
                        tag == "div" || tag == "section" || tag == "article" || tag == "center" -> {
                            flushInlineBuffer()
                            // Blogger image + caption wrapper: <div class="separator"><a><img/></a></div> or tr-caption-container
                            if (child.hasClass("tr-caption-container")) {
                                val img = child.selectFirst("img")
                                val cap = child.selectFirst(".tr-caption")?.text()?.trim()
                                if (img != null) {
                                    handleImageElement(img, cap, out)
                                }
                            } else {
                                val clsLower = child.className().lowercase()
                                if (clsLower.contains("video") || clsLower.contains("youtube")) {
                                    val iframe = child.selectFirst("iframe")
                                    if (iframe != null) {
                                        handleIframe(iframe, out)
                                        continue
                                    }
                                }
                                walkChildren(child, out, articleId)
                            }
                        }
                        tag == "hr" -> flushInlineBuffer()
                        else -> {
                            flushInlineBuffer()
                            walkChildren(child, out, articleId)
                        }
                    }
                }
            }
        }
        flushInlineBuffer()
    }

    private fun hasNestedBlockElements(el: Element): Boolean =
        el.selectFirst("img, iframe, table, ul, ol, h1, h2, h3, h4, p, div") != null ||
            el.select("a").any { isDownloadAnchor(it) }

    private fun handleParagraphLike(p: Element, out: MutableList<ArticleBlock>, articleId: String) {
        if (hasNestedBlockElements(p)) {
            walkChildren(p, out, articleId)
            return
        }
        val rt = buildRichTextFromElement(p)
        if (rt.text.isBlank() || isNoiseText(rt.text)) return

        // Skip standalone TOC trigger lines
        if (isTocHeading(rt.text) && rt.text.length < 30) return

        out.add(ArticleBlock.Paragraph(rt))
    }

    private fun handleFigure(fig: Element, out: MutableList<ArticleBlock>) {
        val img = fig.selectFirst("img") ?: return
        val cap = fig.selectFirst("figcaption")?.text()?.trim()?.ifBlank { null }
        handleImageElement(img, cap, out)
    }

    private fun handleImageElement(img: Element, caption: String?, out: MutableList<ArticleBlock>) {
        val rawSrc = img.absUrl("src").ifBlank { img.attr("data-src") }.ifBlank { img.attr("src") }
        val safeUrl = normalizeSafeHttpsUrl(rawSrc) ?: return
        val upgraded = upgradeBloggerImageSize(safeUrl)
        val altCaption = caption ?: img.attr("alt").trim().takeIf {
            it.isNotBlank() && it.length > 3 && !it.startsWith("IMG_") && !it.startsWith("DSC_")
        }
        out.add(ArticleBlock.ImageBlock(url = upgraded, caption = altCaption))
    }

    private fun handleIframe(iframe: Element, out: MutableList<ArticleBlock>) {
        val src = iframe.absUrl("src").ifBlank { iframe.attr("data-src") }
        val ytId = extractYouTubeId(src) ?: return
        val title = iframe.attr("title").trim().ifBlank { null }
        out.add(ArticleBlock.YouTubeVideo(videoId = ytId, title = title))
    }

    private fun isDownloadAnchor(anchor: Element): Boolean {
        val href = normalizeSafeHttpUrl(anchor.absUrl("href").ifBlank { anchor.attr("href") }) ?: return false
        if (href.contains("hilgaming.online", ignoreCase = true) && !href.contains("download", ignoreCase = true)) {
            return false
        }
        val selfClass = anchor.className().lowercase()
        val parentClass = anchor.parent()?.className()?.lowercase().orEmpty()
        val label = anchor.text().trim()
        if (label.isBlank() || ignoredButtonText.any { label.equals(it, ignoreCase = true) }) return false
        if (label.length > 56) return false

        val hasBtnClass = downloadClassHints.any { hint ->
            selfClass.contains(hint) || parentClass.contains(hint)
        }
        val hasDownloadText = label.startsWith("download", ignoreCase = true) ||
            label.contains("download now", ignoreCase = true) ||
            label.contains("get file", ignoreCase = true) ||
            label.contains("mirror ", ignoreCase = true)

        return hasBtnClass || (hasDownloadText && !label.endsWith("."))
    }

    private fun handleDownloadAnchor(anchor: Element, out: MutableList<ArticleBlock>, articleId: String) {
        val safeUrl = normalizeSafeHttpUrl(anchor.absUrl("href").ifBlank { anchor.attr("href") }) ?: return
        val label = anchor.text().replace(Regex("\\s+"), " ").trim().ifBlank { "Download" }
        val host = runCatching { URI(safeUrl).host?.removePrefix("www.") }.getOrNull()
        val key = "dl_${articleId}_${abs(safeUrl.hashCode())}"
        out.add(
            ArticleBlock.DownloadButton(
                label = label,
                url = safeUrl,
                subtitle = host,
                unlockKey = key,
            )
        )
    }

    private fun handleTable(table: Element, out: MutableList<ArticleBlock>, articleId: String) {
        // Blogger's tr-caption-container is technically a <table> wrapping an image + caption!
        if (table.hasClass("tr-caption-container")) {
            val img = table.selectFirst("img")
            val cap = table.selectFirst(".tr-caption")?.text()?.trim()
            if (img != null) {
                handleImageElement(img, cap, out)
                return
            }
        }

        val allRows = table.select("tr")
        if (allRows.isEmpty()) return

        val parsedRows = mutableListOf<List<String>>()
        var headers: List<String> = emptyList()

        allRows.forEachIndexed { idx, tr ->
            val thCells = tr.select("> th")
            val tdCells = tr.select("> td")
            if (idx == 0 && thCells.isNotEmpty()) {
                headers = thCells.map { it.text().trim() }
            } else if (tdCells.isNotEmpty()) {
                val values = tdCells.map { it.text().trim() }
                if (values.any { it.isNotBlank() }) {
                    parsedRows.add(values)
                }
            } else if (thCells.isNotEmpty()) {
                parsedRows.add(thCells.map { it.text().trim() })
            }
        }

        if (headers.isEmpty() && parsedRows.size >= 2) {
            headers = parsedRows.removeAt(0)
        }

        if (headers.isEmpty() && parsedRows.isEmpty()) return

        val colCount = maxOf(headers.size, parsedRows.maxOfOrNull { it.size } ?: 0)
        if (colCount <= 1) {
            // Single-column layout table: flatten cells as regular content
            table.select("td").forEach { walkChildren(it, out, articleId) }
            return
        }

        val normalizedHeaders = if (headers.size < colCount) {
            headers + List(colCount - headers.size) { "" }
        } else {
            headers
        }
        val normalizedRows = parsedRows.map { r ->
            if (r.size < colCount) r + List(colCount - r.size) { "" } else r
        }

        out.add(
            ArticleBlock.DataTable(
                title = table.selectFirst("caption")?.text()?.trim()?.ifBlank { null },
                headers = normalizedHeaders,
                rows = normalizedRows,
            )
        )
    }

    private fun buildRichTextFromElement(el: Element): RichText =
        buildRichTextFromNodes(el.childNodes())

    private fun buildRichTextFromNodes(nodes: List<Node>): RichText {
        val sb = StringBuilder()
        val spans = mutableListOf<RichSpan>()

        fun appendCleanText(raw: String, bold: Boolean, italic: Boolean, link: String?) {
            val normalized = raw.replace('\u00A0', ' ').replace(Regex("\\s+"), " ")
            if (normalized.isEmpty()) return
            val toAppend = if (sb.isEmpty()) normalized.trimStart() else {
                if (sb.endsWith(" ") && normalized.startsWith(" ")) normalized.substring(1) else normalized
            }
            if (toAppend.isEmpty()) return
            val start = sb.length
            sb.append(toAppend)
            val end = sb.length
            if (bold || italic || link != null) {
                spans.add(RichSpan(start, end, isBold = bold, isItalic = italic, linkUrl = link))
            }
        }

        fun traverse(node: Node, bold: Boolean, italic: Boolean, link: String?) {
            when (node) {
                is TextNode -> appendCleanText(node.text(), bold, italic, link)
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag == "br") {
                        sb.append("\n")
                        return
                    }
                    val nextBold = bold || tag == "b" || tag == "strong"
                    val nextItalic = italic || tag == "i" || tag == "em"
                    val nextLink = if (tag == "a") {
                        val rawHref = node.absUrl("href").ifBlank { node.attr("href") }
                        normalizeSafeLinkUrl(rawHref) ?: link
                    } else {
                        link
                    }
                    node.childNodes().forEach { traverse(it, nextBold, nextItalic, nextLink) }
                }
            }
        }

        nodes.forEach { traverse(it, bold = false, italic = false, link = null) }

        val finalText = sb.toString().trimEnd()
        val trimmedSpans = spans.mapNotNull { s ->
            val start = s.start.coerceIn(0, finalText.length)
            val end = s.end.coerceIn(start, finalText.length)
            if (end > start) s.copy(start = start, end = end) else null
        }
        return RichText(finalText, trimmedSpans)
    }

    private fun deduplicateLeadingAndNoise(
        blocks: List<ArticleBlock>,
        articleTitle: String,
        coverImageUrl: String?,
    ): List<ArticleBlock> {
        val result = blocks.toMutableList()
        val normTitle = articleTitle.lowercase().replace(Regex("[^a-z0-9]"), "")
        val coverKey = imageFingerprint(coverImageUrl)

        var checks = 0
        while (result.isNotEmpty() && checks < 4) {
            when (val first = result.first()) {
                is ArticleBlock.Heading -> {
                    val normHead = first.richText.text.lowercase().replace(Regex("[^a-z0-9]"), "")
                    if (normHead == normTitle || (normTitle.length > 10 && normHead.contains(normTitle))) {
                        result.removeAt(0)
                        checks++
                        continue
                    }
                }
                is ArticleBlock.Paragraph -> {
                    val normP = first.richText.text.lowercase().replace(Regex("[^a-z0-9]"), "")
                    if (normP == normTitle) {
                        result.removeAt(0)
                        checks++
                        continue
                    }
                }
                is ArticleBlock.ImageBlock -> {
                    val imgKey = imageFingerprint(first.url)
                    if (coverKey != null && imgKey == coverKey) {
                        result.removeAt(0)
                        checks++
                        continue
                    }
                }
                else -> Unit
            }
            break
        }

        // Remove any lingering trailing Blogger footer/credit lines
        while (result.isNotEmpty()) {
            val last = result.last()
            if (last is ArticleBlock.Paragraph) {
                val lower = last.richText.text.lowercase()
                if (lower.startsWith("posted by ") || lower.startsWith("labels:") || lower.contains("powered by blogger")) {
                    result.removeAt(result.lastIndex)
                    continue
                }
            }
            break
        }

        return result
    }

    private fun imageFingerprint(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val cleaned = url
            .substringBefore('?')
            .substringBefore('=')
            .substringAfterLast('/')
            .lowercase()
        return cleaned.takeIf { it.length > 4 }
    }

    private fun isTocHeading(text: String): Boolean {
        val lower = text.trim().lowercase()
        return lower == "table of contents" || lower == "contents" || lower.startsWith("table of contents")
    }

    private fun isNoiseText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (ignoredButtonText.any { trimmed.equals(it, ignoreCase = true) }) return true
        val lower = trimmed.lowercase()
        return lower == "advertisement" || lower == "sponsored" || lower == "share this post"
    }

    fun normalizeSafeHttpsUrl(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> null
        }
    }

    fun normalizeSafeHttpUrl(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> null
        }
    }

    fun normalizeSafeLinkUrl(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            trimmed.startsWith("tg://", ignoreCase = true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            else -> null
        }
    }
}
