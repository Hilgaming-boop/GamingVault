package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AlertFrequency
import com.example.data.model.ReaderTextSize
import com.example.data.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.gamingVaultPrefs: DataStore<Preferences> by preferencesDataStore(
    name = "gaming_vault_prefs"
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val TEXT_SIZE = stringPreferencesKey("reader_text_size")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val ALERT_FREQUENCY_HOURS = longPreferencesKey("alert_frequency_hours")
        val MUTED_LABELS = stringSetPreferencesKey("muted_blogger_labels")
        val LAST_SYNC_EPOCH = longPreferencesKey("last_sync_epoch_ms")
        val LAST_SYNC_SUMMARY = stringPreferencesKey("last_sync_summary")
        val RETRY_QUEUED = booleanPreferencesKey("sync_retry_queued")
        val UNLOCK_EXPIRIES_JSON = stringPreferencesKey("article_unlock_expiries_json")
        val APP_LANGUAGE = stringPreferencesKey("app_language_code")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_VERSION_CODE = intPreferencesKey("dismissed_version_code")
    }

    val preferencesFlow: Flow<UserPreferences> = context.gamingVaultPrefs.data.map { prefs ->
        val now = System.currentTimeMillis()
        UserPreferences(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            textSize = ReaderTextSize.fromName(prefs[Keys.TEXT_SIZE] ?: ReaderTextSize.MEDIUM.name),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            alertFrequency = AlertFrequency.fromHours(prefs[Keys.ALERT_FREQUENCY_HOURS] ?: 6L),
            mutedLabels = prefs[Keys.MUTED_LABELS] ?: emptySet(),
            lastSyncEpochMs = prefs[Keys.LAST_SYNC_EPOCH] ?: 0L,
            lastSyncSummary = prefs[Keys.LAST_SYNC_SUMMARY] ?: "Offline ready",
            retryQueued = prefs[Keys.RETRY_QUEUED] ?: false,
            unlockedArticleExpiries = decodeUnlockMap(prefs[Keys.UNLOCK_EXPIRIES_JSON], now),
            appLanguageCode = prefs[Keys.APP_LANGUAGE] ?: "system",
            lastUpdateCheckMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedVersionCode = prefs[Keys.DISMISSED_VERSION_CODE] ?: 0,
        )
    }

    suspend fun current(): UserPreferences = preferencesFlow.first()

    suspend fun setDarkTheme(enabled: Boolean) {
        context.gamingVaultPrefs.edit { it[Keys.DARK_THEME] = enabled }
    }

    suspend fun setTextSize(size: ReaderTextSize) {
        context.gamingVaultPrefs.edit { it[Keys.TEXT_SIZE] = size.name }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.gamingVaultPrefs.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setAlertFrequency(frequency: AlertFrequency) {
        context.gamingVaultPrefs.edit { it[Keys.ALERT_FREQUENCY_HOURS] = frequency.hours }
    }

    suspend fun toggleLabelSubscription(label: String) {
        val key = label.trim().lowercase()
        if (key.isEmpty()) return
        context.gamingVaultPrefs.edit { prefs ->
            val muted = (prefs[Keys.MUTED_LABELS] ?: emptySet()).toMutableSet()
            if (key in muted) muted.remove(key) else muted.add(key)
            prefs[Keys.MUTED_LABELS] = muted
        }
    }

    suspend fun unlockArticleFor24Hours(articleId: String) {
        val now = System.currentTimeMillis()
        val expiresAt = now + TWENTY_FOUR_HOURS_MS
        context.gamingVaultPrefs.edit { prefs ->
            val active = decodeUnlockMap(prefs[Keys.UNLOCK_EXPIRIES_JSON], now).toMutableMap()
            active[articleId] = expiresAt
            prefs[Keys.UNLOCK_EXPIRIES_JSON] = encodeUnlockMap(active)
        }
    }

    suspend fun recordSyncResult(timestampMs: Long, summary: String, retryQueued: Boolean) {
        context.gamingVaultPrefs.edit {
            it[Keys.LAST_SYNC_EPOCH] = timestampMs
            it[Keys.LAST_SYNC_SUMMARY] = summary
            it[Keys.RETRY_QUEUED] = retryQueued
        }
    }

    suspend fun setAppLanguage(code: String) {
        context.gamingVaultPrefs.edit { it[Keys.APP_LANGUAGE] = code }
    }

    suspend fun recordUpdateCheckTime(timestampMs: Long) {
        context.gamingVaultPrefs.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setDismissedVersionCode(versionCode: Int) {
        context.gamingVaultPrefs.edit { it[Keys.DISMISSED_VERSION_CODE] = versionCode }
    }

    private fun decodeUnlockMap(rawJson: String?, nowMs: Long): Map<String, Long> {
        if (rawJson.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(rawJson)
            buildMap {
                obj.keys().forEach { key ->
                    val expiry = obj.optLong(key, 0L)
                    if (expiry > nowMs) {
                        put(key, expiry)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeUnlockMap(map: Map<String, Long>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    companion object {
        const val TWENTY_FOUR_HOURS_MS = 24 * 60 * 60_000L
    }
}
