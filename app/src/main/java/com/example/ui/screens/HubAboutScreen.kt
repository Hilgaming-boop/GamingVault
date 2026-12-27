package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AlertFrequency
import com.example.data.model.ReaderTextSize
import com.example.i18n.AppLanguage
import com.example.ui.VaultUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HubAboutScreen(
    state: VaultUiState,
    hasNotificationPermission: Boolean,
    onRequestPermission: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSelectFrequency: (AlertFrequency) -> Unit,
    onToggleLabelSubscription: (String) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    onSendPreviewAlert: () -> Unit,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectTextSize: (ReaderTextSize) -> Unit,
    onBack: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    isCheckingAppUpdate: Boolean = false,
    onCheckAppUpdate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val prefs = state.preferences
    val currentLanguage = AppLanguage.fromCode(prefs.appLanguageCode)
    val languageLabel = if (currentLanguage == AppLanguage.SYSTEM) {
        stringResource(R.string.language_system_default)
    } else {
        currentLanguage.nativeLabel
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("hub_about_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Appearance & Language
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_dark_mode),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Switch(
                                    checked = prefs.darkTheme,
                                    onCheckedChange = onToggleDarkTheme,
                                    modifier = Modifier.testTag("theme_mode_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_text_size),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ReaderTextSize.entries.forEach { size ->
                                        val selected = prefs.textSize == size
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectTextSize(size) },
                                            label = { Text(size.label, style = MaterialTheme.typography.labelMedium) },
                                            border = null,
                                            shape = RoundedCornerShape(8.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            ),
                                            modifier = Modifier.testTag("text_size_${size.label}"),
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenLanguagePicker)
                                    .padding(vertical = 8.dp)
                                    .testTag("language_selector_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.alerts_language),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = languageLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Notification Permission Banner (only when disabled)
                if (!hasNotificationPermission) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_disabled_notice),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = onRequestPermission,
                                    modifier = Modifier.testTag("settings_grant_permission_button"),
                                ) {
                                    Text(stringResource(R.string.action_allow))
                                }
                            }
                        }
                    }
                }

                // Notification Settings
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_update_alerts),
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Switch(
                                    checked = prefs.notificationsEnabled,
                                    onCheckedChange = onToggleNotifications,
                                    modifier = Modifier.testTag("notifications_master_switch"),
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(R.string.alerts_background_checks),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AlertFrequency.entries.forEach { freq ->
                                        val selected = prefs.alertFrequency == freq
                                        val freqLabel = when (freq) {
                                            AlertFrequency.HOURLY -> stringResource(R.string.freq_hourly)
                                            AlertFrequency.SIX_HOURS -> stringResource(R.string.freq_six_hours)
                                            AlertFrequency.DAILY -> stringResource(R.string.freq_daily)
                                        }
                                        FilterChip(
                                            selected = selected,
                                            onClick = { onSelectFrequency(freq) },
                                            label = { Text(freqLabel, style = MaterialTheme.typography.labelMedium) },
                                            border = null,
                                            shape = RoundedCornerShape(8.dp),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            ),
                                            modifier = Modifier.testTag("freq_chip_${freq.hours}h"),
                                        )
                                    }
                                }
                            }

                            if (state.availableLabels.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(R.string.alerts_topics),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        state.availableLabels.take(16).forEach { labelCount ->
                                            val subscribed = prefs.isLabelSubscribed(labelCount.label)
                                            FilterChip(
                                                selected = subscribed,
                                                onClick = { onToggleLabelSubscription(labelCount.label) },
                                                label = { Text(labelCount.label, style = MaterialTheme.typography.labelMedium) },
                                                border = null,
                                                shape = RoundedCornerShape(8.dp),
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                ),
                                                modifier = Modifier.testTag("sub_chip_${labelCount.label}"),
                                            )
                                        }
                                    }
                                }
                            }

                            if (prefs.retryQueued) {
                                Text(
                                    text = stringResource(R.string.alerts_retry_waiting),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("settings_retry_status"),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onCheckUpdatesNow,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("check_updates_now_button"),
                                ) {
                                    Text(stringResource(R.string.action_check_updates), maxLines = 1)
                                }
                                Button(
                                    onClick = {
                                        if (!hasNotificationPermission) onRequestPermission() else onSendPreviewAlert()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("send_preview_alert_button"),
                                ) {
                                    Text(stringResource(R.string.action_send_test_alert), maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Sync & Cache Summary (Source, App share links, and Rewarded ads removed)
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsInfoRow(stringResource(R.string.about_app_version), "v${BuildConfig.VERSION_NAME}")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsInfoRow(stringResource(R.string.about_cached_posts), "${state.articles.size}")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsInfoRow(stringResource(R.string.about_bookmarks), "${state.bookmarkedArticles.size}")
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            SettingsInfoRow(stringResource(R.string.about_last_sync), prefs.lastSyncSummary)
                            if (prefs.retryQueued) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                SettingsInfoRow(
                                    stringResource(R.string.about_retry_queue),
                                    stringResource(R.string.about_waiting_connection),
                                )
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onSyncNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_about_sync_button"),
                        ) {
                            Text(stringResource(R.string.about_sync_now))
                        }
                        OutlinedButton(
                            onClick = onCheckAppUpdate,
                            enabled = !isCheckingAppUpdate,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hub_check_app_update_button"),
                        ) {
                            Text(
                                text = stringResource(
                                    if (isCheckingAppUpdate) R.string.update_checking_now else R.string.about_check_app_update,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
