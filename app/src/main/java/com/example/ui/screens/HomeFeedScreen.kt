package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ads.UnityBannerSlot
import com.example.data.model.Article
import com.example.data.model.SyncBannerState
import com.example.ui.VaultUiState
import com.example.ui.components.EditorialArticleRow
import com.example.ui.components.EmptyVaultState
import com.example.ui.components.FeaturedLeadCard
import com.example.ui.components.SkeletonArticleRow
import com.example.ui.components.SkeletonLeadCard
import com.example.ui.components.rememberSkeletonPulseAlpha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeFeedScreen(
    state: VaultUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onLabelSelected: (String?) -> Unit,
    onArticleClick: (Article) -> Unit,
    onBookmarkToggle: (Article) -> Unit,
    onSyncClick: () -> Unit,
    onPullRefresh: () -> Unit,
    onOpenHubInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSyncing = state.syncState is SyncBannerState.Syncing
    val showSkeleton = state.isInitialLoading && state.articles.isEmpty()
    val filtered = state.filteredHomeArticles
    val lead = if (state.selectedLabel == null) filtered.firstOrNull() else null
    val listArticles = if (lead != null) filtered.drop(1) else filtered
    val topLabels = state.availableLabels.take(12)
    val pulseAlpha = rememberSkeletonPulseAlpha()

    PullToRefreshBox(
        isRefreshing = state.isPullRefreshing,
        onRefresh = onPullRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("home_feed_list"),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // Clean minimalist header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onSyncClick,
                                enabled = !isSyncing,
                                modifier = Modifier.testTag("sync_status_chip"),
                            ) {
                                if (isSyncing && !state.isPullRefreshing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = stringResource(R.string.cd_sync_indicator),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = onOpenHubInfo,
                                modifier = Modifier.testTag("hub_info_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Settings,
                                    contentDescription = stringResource(R.string.cd_hub_info),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Quiet sync progress or offline retry line
                item {
                    AnimatedVisibility(
                        visible = isSyncing && !state.isPullRefreshing,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        val progress = (state.syncState as? SyncBannerState.Syncing)?.progressText.orEmpty()
                        Text(
                            text = progress,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    AnimatedVisibility(
                        visible = !isSyncing && state.preferences.retryQueued,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Text(
                            text = stringResource(R.string.home_retry_status),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 20.dp, vertical = 4.dp)
                                .testTag("home_retry_status"),
                        )
                    }
                }

                // Clean inline notification prompt (only when needed)
                if (!hasNotificationPermission) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.home_alerts_prompt),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onRequestNotificationPermission,
                                    modifier = Modifier.testTag("home_enable_alerts_button"),
                                ) {
                                    Text(stringResource(R.string.action_enable_notifications))
                                }
                            }
                        }
                    }
                }

                // Real Blogger labels strip
                if (topLabels.isNotEmpty() || !showSkeleton) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            item {
                                val allSelected = state.selectedLabel == null
                                FilterChip(
                                    selected = allSelected,
                                    onClick = { onLabelSelected(null) },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.label_all),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    border = null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("filter_chip_all"),
                                )
                            }
                            items(topLabels, key = { it.label }) { labelCount ->
                                val selected = state.selectedLabel?.equals(labelCount.label, ignoreCase = true) == true
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onLabelSelected(if (selected) null else labelCount.label)
                                    },
                                    label = {
                                        Text(
                                            text = labelCount.label,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                    border = null,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.testTag("filter_chip_${labelCount.label}"),
                                )
                            }
                        }
                    }
                }

                if (showSkeleton) {
                    item {
                        SkeletonLeadCard(
                            pulseAlpha = pulseAlpha,
                            modifier = Modifier
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .testTag("home_skeleton_lead"),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    items(5) { idx ->
                        SkeletonArticleRow(pulseAlpha = pulseAlpha)
                        if (idx < 4) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                } else {
                    if (lead != null) {
                        item(key = "lead-${lead.id}") {
                            Column(modifier = Modifier.animateItem()) {
                                FeaturedLeadCard(
                                    article = lead,
                                    onClick = { onArticleClick(lead) },
                                    onBookmarkClick = { onBookmarkToggle(lead) },
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                        item(key = "home-inline-banner") {
                            UnityBannerSlot(slotKey = "home_feed")
                        }
                    }

                    if (filtered.isEmpty()) {
                        item {
                            EmptyVaultState(
                                icon = Icons.Outlined.SportsSoccer,
                                title = stringResource(R.string.home_empty_title),
                                subtitle = stringResource(R.string.home_empty_subtitle),
                            )
                        }
                    } else {
                        itemsIndexed(listArticles, key = { _, a -> a.id }) { idx, article ->
                            Column(modifier = Modifier.animateItem()) {
                                EditorialArticleRow(
                                    article = article,
                                    onClick = { onArticleClick(article) },
                                    onBookmarkClick = { onBookmarkToggle(article) },
                                )
                                if (idx < listArticles.lastIndex) {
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
        }
    }
}
