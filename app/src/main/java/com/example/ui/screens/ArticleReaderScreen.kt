package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.ads.UnityBannerSlot
import com.example.ads.computeArticleBannerIndices
import com.example.analytics.VaultAnalytics
import com.example.data.model.Article
import com.example.data.model.ArticleBlock
import com.example.data.model.ReaderTextSize
import com.example.data.model.formatRemainingUnlock
import com.example.data.remote.BloggerArticleParser
import com.example.i18n.AppLanguage
import com.example.navigation.AppLinkHelper
import com.example.ui.ArticleTranslationUiState
import com.example.ui.components.EditorialArticleRow
import com.example.ui.components.InlineYouTubePlayerCard
import com.example.ui.components.LabelText
import com.example.ui.components.NativeDataTableBlock
import com.example.ui.components.NativeDownloadButtonCard
import com.example.ui.components.NativeImageBlock
import com.example.ui.components.RichTextParagraph
import com.example.ui.components.TranslateArticleDialog
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleReaderScreen(
    article: Article?,
    relatedArticles: List<Article>,
    textSize: ReaderTextSize,
    isAdGatingActive: Boolean,
    unlockExpiryEpochMs: Long?,
    translationState: ArticleTranslationUiState = ArticleTranslationUiState.Original,
    onTranslateArticle: (Article, AppLanguage) -> Unit = { _, _ -> },
    onShowOriginal: () -> Unit = {},
    onBack: () -> Unit,
    onBookmarkToggle: (Article) -> Unit,
    onCycleTextSize: () -> Unit,
    onOpenArticle: (Article) -> Unit,
    onLinkClick: (String) -> Unit,
    onOpenYouTubeApp: (String) -> Unit,
    onDownloadClick: (ArticleBlock.DownloadButton) -> Unit,
    onMarkRead: (String) -> Unit,
    onSyncFeed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showTranslateDialog by remember { mutableStateOf(false) }

    val rawReadProgress by remember {
        derivedStateOf {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems <= 1) return@derivedStateOf 0f
            val visible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            (visible.toFloat() / (totalItems - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
        }
    }
    val readProgress by animateFloatAsState(
        targetValue = rawReadProgress,
        animationSpec = tween(durationMillis = 200),
        label = "reader_progress",
    )

    LaunchedEffect(article?.id) {
        if (article != null) {
            onMarkRead(article.id)
            listState.scrollToItem(0)
        }
    }

    var showMissingFallback by remember(article?.id) { mutableStateOf(false) }
    LaunchedEffect(article) {
        if (article == null) {
            delay(2500L)
            showMissingFallback = true
        } else {
            showMissingFallback = false
        }
    }

    if (article == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!showMissingFallback) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.reader_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.reader_not_found_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.reader_not_found_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = onBack) {
                            Text(stringResource(R.string.reader_back_to_vault))
                        }
                        Button(onClick = onSyncFeed) {
                            Text(stringResource(R.string.action_refresh))
                        }
                    }
                }
            }
        }
        return
    }

    val activeTranslatedLanguage = (translationState as? ArticleTranslationUiState.Translated)?.targetLanguage
    val displayedArticle = (translationState as? ArticleTranslationUiState.Translated)?.article?.copy(
        isBookmarked = article.isBookmarked,
        isRead = article.isRead,
    ) ?: article
    val baseLayoutDirection = LocalLayoutDirection.current
    val articleLayoutDirection = activeTranslatedLanguage?.layoutDirection() ?: baseLayoutDirection

    val scaledBodyStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = (16.5f * textSize.scale).sp,
        lineHeight = (26.5f * textSize.scale).sp,
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Minimal sticky reader bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("reader_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showTranslateDialog = true },
                        modifier = Modifier.testTag("reader_translate_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Translate,
                            contentDescription = stringResource(R.string.action_translate),
                            tint = if (activeTranslatedLanguage != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onCycleTextSize,
                        modifier = Modifier.testTag("reader_text_size_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TextFields,
                            contentDescription = stringResource(R.string.action_text_size),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { onBookmarkToggle(article) },
                        modifier = Modifier.testTag("reader_bookmark_button"),
                    ) {
                        Icon(
                            imageVector = if (article.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = stringResource(R.string.action_bookmark),
                            tint = if (article.isBookmarked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            VaultAnalytics.logArticleShared(
                                articleId = article.id,
                                title = article.title,
                            )
                            val shareText = AppLinkHelper.buildShareMessage(context, article)
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, article.title)
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, context.getString(R.string.action_share))
                            )
                        },
                        modifier = Modifier.testTag("reader_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.action_share),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { readProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        // Scrollable publication reader
        val bannerIndices = remember(displayedArticle.blocks) {
            computeArticleBannerIndices(displayedArticle.blocks)
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("article_reader_scroll"),
                contentPadding = PaddingValues(top = 18.dp, bottom = 44.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LabelText(
                                label = article.primaryLabel,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                text = "· ${article.publishedLabel} · ${stringResource(R.string.min_read_format, article.readTimeMinutes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides articleLayoutDirection) {
                            Text(
                                text = displayedArticle.title,
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Text(
                            text = displayedArticle.author,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                when (translationState) {
                    is ArticleTranslationUiState.Loading -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .testTag("reader_translation_loading"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val baseText = stringResource(
                                        R.string.translate_translating,
                                        translationState.targetLanguage.nativeLabel,
                                    )
                                    val displayLabel = if (translationState.totalChunks > 1) {
                                        "$baseText (${translationState.completedChunks}/${translationState.totalChunks})"
                                    } else {
                                        baseText
                                    }
                                    Text(
                                        text = displayLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = onShowOriginal,
                                        modifier = Modifier.testTag("reader_translation_cancel_button"),
                                    ) {
                                        Text(stringResource(R.string.action_close))
                                    }
                                }
                            }
                        }
                    }

                    is ArticleTranslationUiState.Translated -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .testTag("reader_translation_banner"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.translate_banner_label,
                                            translationState.targetLanguage.nativeLabel,
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = onShowOriginal,
                                        modifier = Modifier.testTag("reader_show_original_button"),
                                    ) {
                                        Text(stringResource(R.string.translate_show_original))
                                    }
                                }
                            }
                        }
                    }

                    is ArticleTranslationUiState.Error -> {
                        item {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .testTag("reader_translation_error"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.translate_error_prefix,
                                            translationState.message,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            onTranslateArticle(article, translationState.targetLanguage)
                                        },
                                        modifier = Modifier.testTag("reader_translation_retry_button"),
                                    ) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }
                    }

                    ArticleTranslationUiState.Original -> Unit
                }

                // Cover image rendered ONLY for real live Blogger cover images (upgraded to crisp 1600px HD)
                val hdCoverUrl = article.remoteImageUrl
                    ?.takeIf { it.isNotBlank() }
                    ?.let { BloggerArticleParser.upgradeBloggerImageSize(it) }
                if (hdCoverUrl != null) {
                    item {
                        AsyncImage(
                            model = remember(hdCoverUrl) {
                                ImageRequest.Builder(context)
                                    .data(hdCoverUrl)
                                    .crossfade(320)
                                    .build()
                            },
                            contentDescription = displayedArticle.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .animateContentSize(),
                        )
                    }
                }

                item {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }

                // Native Content Blocks with up to 3 evenly spaced inline banners
                itemsIndexed(displayedArticle.blocks) { blockIndex, block ->
                    CompositionLocalProvider(LocalLayoutDirection provides articleLayoutDirection) {
                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        when (block) {
                            is ArticleBlock.Heading -> {
                                RichTextParagraph(
                                    richText = block.richText,
                                    style = if (block.level <= 2) {
                                        MaterialTheme.typography.headlineMedium
                                    } else {
                                        MaterialTheme.typography.titleLarge
                                    },
                                    color = MaterialTheme.colorScheme.onBackground,
                                    onLinkClick = onLinkClick,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }

                            is ArticleBlock.Paragraph -> {
                                RichTextParagraph(
                                    richText = block.richText,
                                    style = scaledBodyStyle,
                                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
                                    onLinkClick = onLinkClick,
                                )
                            }

                            is ArticleBlock.Callout -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = block.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = block.body,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontSize = (14.5f * textSize.scale).sp,
                                                lineHeight = (22f * textSize.scale).sp,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            is ArticleBlock.BulletList -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    block.title?.let {
                                        Text(
                                            text = it,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                        )
                                    }
                                    block.items.forEachIndexed { idx, itemRichText ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Text(
                                                text = if (block.ordered) "${idx + 1}." else "•",
                                                style = scaledBodyStyle.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            RichTextParagraph(
                                                richText = itemRichText,
                                                style = scaledBodyStyle,
                                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
                                                onLinkClick = onLinkClick,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }

                            is ArticleBlock.StepList -> {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = block.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                    )
                                    block.steps.forEach { step ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Text(
                                                text = "${step.number}.",
                                                style = scaledBodyStyle.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = step.heading,
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                )
                                                Text(
                                                    text = step.detail,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            is ArticleBlock.ImageBlock -> NativeImageBlock(block = block)

                            is ArticleBlock.YouTubeVideo -> InlineYouTubePlayerCard(
                                video = block,
                                onOpenInYouTube = onOpenYouTubeApp,
                            )

                            is ArticleBlock.DownloadButton -> {
                                val now = System.currentTimeMillis()
                                val isUnlocked24h = unlockExpiryEpochMs != null && unlockExpiryEpochMs > now
                                val isLocked = isAdGatingActive && !isUnlocked24h
                                val unlockText = if (isAdGatingActive && isUnlocked24h && unlockExpiryEpochMs != null) {
                                    formatRemainingUnlock(unlockExpiryEpochMs, now)
                                } else {
                                    null
                                }
                                NativeDownloadButtonCard(
                                    block = block,
                                    isLocked = isLocked,
                                    unlockStatusText = unlockText,
                                    onClick = { onDownloadClick(block) },
                                )
                            }

                            is ArticleBlock.DataTable -> NativeDataTableBlock(block = block)

                            is ArticleBlock.SpecTable -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                                        .padding(14.dp),
                                ) {
                                    Text(
                                        text = block.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(bottom = 8.dp),
                                    )
                                    block.rows.forEachIndexed { idx, row ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = row.label,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(0.45f),
                                            )
                                            Text(
                                                text = row.value,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(0.55f),
                                            )
                                        }
                                        if (idx < block.rows.lastIndex) {
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                    if (blockIndex in bannerIndices) {
                        Spacer(Modifier.height(4.dp))
                        UnityBannerSlot(slotKey = "article_${displayedArticle.id}_$blockIndex")
                    }
                }

                if (article.tags.isNotEmpty()) {
                    item {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            article.tags.forEach { tag ->
                                Text(
                                    text = "#$tag",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (relatedArticles.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Text(
                            text = stringResource(R.string.reader_up_next),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                        )
                    }
                    itemsIndexed(relatedArticles, key = { _, rel -> "rel-${rel.id}" }) { idx, rel ->
                        EditorialArticleRow(
                            article = rel,
                            onClick = { onOpenArticle(rel) },
                            onBookmarkClick = { onBookmarkToggle(rel) },
                        )
                        if (idx < relatedArticles.lastIndex) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTranslateDialog) {
        TranslateArticleDialog(
            activeLanguage = activeTranslatedLanguage,
            onSelectLanguage = { selected ->
                onTranslateArticle(article, selected)
            },
            onShowOriginal = onShowOriginal,
            onDismiss = { showTranslateDialog = false },
        )
    }
}
