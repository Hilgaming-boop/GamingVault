package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GamingVaultApp
import com.example.analytics.VaultAnalytics
import com.example.data.model.AlertFrequency
import com.example.data.model.Article
import com.example.data.model.ArticleBlock
import com.example.data.model.LabelCount
import com.example.data.model.ReaderTextSize
import com.example.data.model.SyncBannerState
import com.example.data.model.UpdateAlert
import com.example.data.model.UserPreferences
import com.example.data.repository.GamingVaultRepository
import com.example.i18n.AppLanguage
import com.example.navigation.AppLinkHelper
import com.example.navigation.IncomingDeepLink
import com.example.navigation.SmartLinkRouter
import android.util.Log
import com.example.BuildConfig
import com.example.notifications.NotificationHelper
import com.example.notifications.UpdateCheckWorker
import com.example.update.ApkDownloadResult
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

private const val TRANSLATION_TAG = "ArticleTranslationVM"

sealed interface ArticleTranslationUiState {
    data object Original : ArticleTranslationUiState
    data class Loading(
        val targetLanguage: AppLanguage,
        val completedChunks: Int = 0,
        val totalChunks: Int = 0,
    ) : ArticleTranslationUiState
    data class Translated(val article: Article, val targetLanguage: AppLanguage) : ArticleTranslationUiState
    data class Error(val targetLanguage: AppLanguage, val message: String) : ArticleTranslationUiState
}

data class VaultUiState(
    val articles: List<Article> = emptyList(),
    val bookmarkedArticles: List<Article> = emptyList(),
    val recentlyReadArticles: List<Article> = emptyList(),
    val alerts: List<UpdateAlert> = emptyList(),
    val unreadAlertCount: Int = 0,
    /** Null means "All" posts. */
    val selectedLabel: String? = null,
    val searchQuery: String = "",
    val exploreLabel: String? = null,
    val availableLabels: List<LabelCount> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val syncState: SyncBannerState = SyncBannerState.Idle,
    val isInitialLoading: Boolean = false,
    val isPullRefreshing: Boolean = false,
    val isAdGatingActive: Boolean = false,
) {
    val featuredArticles: List<Article>
        get() = articles.filter { it.isFeatured }.ifEmpty { articles.take(3) }

    val filteredHomeArticles: List<Article>
        get() {
            val labelKey = selectedLabel?.lowercase(Locale.ROOT) ?: return articles
            return articles.filter { article ->
                article.tags.any { it.equals(labelKey, ignoreCase = true) }
            }
        }

    val exploreResults: List<Article>
        get() {
            val base = if (exploreLabel != null) {
                articles.filter { article ->
                    article.tags.any { it.equals(exploreLabel, ignoreCase = true) }
                }
            } else {
                articles
            }
            val q = searchQuery.trim().lowercase(Locale.ROOT)
            if (q.isEmpty()) return base
            return base.filter { article ->
                article.title.lowercase(Locale.ROOT).contains(q) ||
                    article.subtitle.lowercase(Locale.ROOT).contains(q) ||
                    article.tags.any { it.lowercase(Locale.ROOT).contains(q) }
            }
        }
}

class GamingVaultViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as GamingVaultApp).container
    private val repository = container.vaultRepository
    private val prefsRepo = container.preferencesRepository
    private val rewardedAdGate = container.rewardedAdGate
    private val translationRepository = container.articleTranslationRepository
    private val appUpdateManager = container.appUpdateManager

    private val _selectedLabel = MutableStateFlow<String?>(null)
    private val _searchQuery = MutableStateFlow("")
    private val _exploreLabel = MutableStateFlow<String?>(null)
    private val _syncState = MutableStateFlow<SyncBannerState>(SyncBannerState.Idle)
    private val _isInitialLoading = MutableStateFlow(true)
    private val _isPullRefreshing = MutableStateFlow(false)

    private val translationCache = mutableMapOf<Pair<String, String>, Article>()
    private val _translationStates = MutableStateFlow<Map<String, ArticleTranslationUiState>>(emptyMap())
    private val translationJobs = mutableMapOf<String, Job>()

    private val _appUpdateState = MutableStateFlow<AppUpdateUiState>(AppUpdateUiState.Idle)
    val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState.asStateFlow()
    private var updateDownloadJob: Job? = null

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _pendingDeepLinkArticleId = MutableStateFlow<String?>(null)
    val pendingDeepLinkArticleId: StateFlow<String?> = _pendingDeepLinkArticleId.asStateFlow()

    private val filterFlow = combine(
        _selectedLabel,
        _searchQuery,
        _exploreLabel,
        _syncState,
    ) { label, query, exploreLabel, sync ->
        FilterBundle(label, query, exploreLabel, sync)
    }

    private val loadingFlow = combine(
        _isInitialLoading,
        _isPullRefreshing,
    ) { initLoading, pullRefreshing ->
        initLoading to pullRefreshing
    }

    private data class FilterBundle(
        val selectedLabel: String?,
        val searchQuery: String,
        val exploreLabel: String?,
        val syncState: SyncBannerState,
    )

    val uiState: StateFlow<VaultUiState> = combine(
        combine(
            repository.allArticles,
            repository.bookmarkedArticles,
            repository.recentlyReadArticles,
        ) { all, saved, recent -> Triple(all, saved, recent) },
        combine(
            repository.alerts,
            repository.unreadAlertCount,
            prefsRepo.preferencesFlow,
        ) { alerts, unread, prefs -> Triple(alerts, unread, prefs) },
        filterFlow,
        loadingFlow,
    ) { articlesBundle, alertsPrefsBundle, filters, loadingPair ->
        val articles = articlesBundle.first
        val labels = computeAvailableLabels(articles)
        val validSelected = filters.selectedLabel?.takeIf { sel ->
            labels.any { it.label.equals(sel, ignoreCase = true) }
        }
        val validExplore = filters.exploreLabel?.takeIf { sel ->
            labels.any { it.label.equals(sel, ignoreCase = true) }
        }

        VaultUiState(
            articles = articles,
            bookmarkedArticles = articlesBundle.second,
            recentlyReadArticles = articlesBundle.third,
            alerts = alertsPrefsBundle.first,
            unreadAlertCount = alertsPrefsBundle.second,
            preferences = alertsPrefsBundle.third,
            selectedLabel = validSelected,
            searchQuery = filters.searchQuery,
            exploreLabel = validExplore,
            availableLabels = labels,
            syncState = filters.syncState,
            isInitialLoading = loadingPair.first && articles.isEmpty(),
            isPullRefreshing = loadingPair.second,
            isAdGatingActive = rewardedAdGate.isAdGatingActive,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VaultUiState(isInitialLoading = true),
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            _isInitialLoading.value = false
            repository.syncIfStale(
                minIntervalMs = GamingVaultRepository.FIVE_MINUTES_MS,
                notifyOnNew = true,
                onProgress = { progress -> _syncState.value = SyncBannerState.Syncing(progress) },
            )?.let { result ->
                _syncState.value = result
            }
            checkForAppUpdate(manual = false)
        }
    }

    private fun computeAvailableLabels(articles: List<Article>): List<LabelCount> {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        articles.forEach { article ->
            article.tags
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
                .forEach { raw ->
                    val key = raw.lowercase(Locale.ROOT)
                    val existing = counts[key]
                    if (existing == null) {
                        counts[key] = raw to 1
                    } else {
                        counts[key] = existing.first to (existing.second + 1)
                    }
                }
        }
        return counts.values
            .map { (display, count) -> LabelCount(label = display, count = count) }
            .sortedWith(compareByDescending<LabelCount> { it.count }.thenBy { it.label.lowercase(Locale.ROOT) })
    }

    fun setDeepLink(deepLink: IncomingDeepLink?) {
        if (deepLink == null) return
        val safeId = deepLink.articleId?.takeIf { AppLinkHelper.isSafeArticleId(it) }
        val fallbackUrl = deepLink.fallbackUrl
        if (safeId == null && fallbackUrl.isNullOrBlank()) return

        viewModelScope.launch {
            suspend fun resolveCachedId(): String? {
                if (!fallbackUrl.isNullOrBlank()) {
                    repository.findArticleIdByUrl(fallbackUrl)?.let { return it }
                }
                if (safeId != null && repository.articleExists(safeId)) {
                    return safeId
                }
                return null
            }

            val cachedId = resolveCachedId()
            if (cachedId != null) {
                _pendingDeepLinkArticleId.value = cachedId
                return@launch
            }

            // Show the reader immediately when we have an ID, and sync in the background to fetch it.
            if (safeId != null) {
                _pendingDeepLinkArticleId.value = safeId
            }
            val result = repository.syncFromWebsite(
                notifyOnNew = false,
                onProgress = { progress -> _syncState.value = SyncBannerState.Syncing(progress) },
            )
            _syncState.value = result
            val postSyncId = resolveCachedId()
            if (postSyncId != null) {
                if (postSyncId != safeId) {
                    _pendingDeepLinkArticleId.value = postSyncId
                }
            } else if (safeId == null) {
                _messages.tryEmit("Shared article wasn't found in the latest feed.")
            }
        }
    }

    fun consumeDeepLinkArticle() {
        _pendingDeepLinkArticleId.value = null
    }

    fun observeArticle(articleId: String): Flow<Article?> = repository.observeArticle(articleId)

    fun observeTranslationState(articleId: String): Flow<ArticleTranslationUiState> =
        _translationStates.map { map -> map[articleId] ?: ArticleTranslationUiState.Original }

    fun translateArticle(article: Article, targetLanguage: AppLanguage) {
        val articleId = article.id
        val cacheKey = articleId to targetLanguage.code
        translationJobs.remove(articleId)?.cancel()

        val cached = translationCache[cacheKey]
        if (cached != null) {
            // Preserve live bookmark/read state from Room on cached translations
            val merged = cached.copy(
                isBookmarked = article.isBookmarked,
                isRead = article.isRead,
            )
            updateTranslationState(
                articleId,
                ArticleTranslationUiState.Translated(merged, targetLanguage),
            )
            return
        }

        updateTranslationState(articleId, ArticleTranslationUiState.Loading(targetLanguage))
        val job = viewModelScope.launch {
            try {
                val translated = translationRepository.translateArticle(
                    article = article,
                    targetLanguage = targetLanguage,
                    onProgress = { completed, total ->
                        updateTranslationState(
                            articleId,
                            ArticleTranslationUiState.Loading(
                                targetLanguage = targetLanguage,
                                completedChunks = completed,
                                totalChunks = total,
                            ),
                        )
                    },
                )
                translationCache[cacheKey] = translated
                updateTranslationState(
                    articleId,
                    ArticleTranslationUiState.Translated(translated, targetLanguage),
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TRANSLATION_TAG, "Translation timed out for article=$articleId", e)
                updateTranslationState(
                    articleId,
                    ArticleTranslationUiState.Error(
                        targetLanguage = targetLanguage,
                        message = "Translation timed out. Check your connection and try again.",
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val detail = com.example.ai.ArticleTranslationRepository.describeThrowable(e)
                Log.e(TRANSLATION_TAG, "Translation failed for article=$articleId -> $detail", e)
                updateTranslationState(
                    articleId,
                    ArticleTranslationUiState.Error(
                        targetLanguage = targetLanguage,
                        message = detail,
                    ),
                )
            } finally {
                translationJobs.remove(articleId)
            }
        }
        translationJobs[articleId] = job
    }

    fun showOriginalArticle(articleId: String) {
        translationJobs.remove(articleId)?.cancel()
        updateTranslationState(articleId, ArticleTranslationUiState.Original)
    }

    private fun updateTranslationState(articleId: String, state: ArticleTranslationUiState) {
        _translationStates.value = _translationStates.value.toMutableMap().apply {
            if (state is ArticleTranslationUiState.Original) {
                remove(articleId)
            } else {
                put(articleId, state)
            }
        }
    }

    fun selectLabel(label: String?) {
        _selectedLabel.value = label
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectExploreLabel(label: String?) {
        _exploreLabel.value = label
    }

    fun toggleBookmark(article: Article) {
        viewModelScope.launch {
            val next = !article.isBookmarked
            repository.setBookmarked(article.id, next)
            VaultAnalytics.logBookmarkChanged(
                articleId = article.id,
                bookmarked = next,
                label = article.primaryLabel,
            )
            _messages.tryEmit(if (next) "Saved to your Vault" else "Removed from Saved")
        }
    }

    fun markArticleRead(articleId: String) {
        viewModelScope.launch { repository.markArticleRead(articleId) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearReadingHistory()
            _messages.tryEmit("Reading history cleared")
        }
    }

    fun markAlertRead(alertId: String) {
        viewModelScope.launch { repository.markAlertRead(alertId) }
    }

    fun markAllAlertsRead() {
        viewModelScope.launch {
            repository.markAllAlertsRead()
            _messages.tryEmit("All alerts marked as read")
        }
    }

    fun handleArticleLinkClick(
        context: Context,
        rawUrl: String,
        onOpenInternalArticle: (String) -> Unit,
        onOpenInAppViewer: (url: String, title: String) -> Unit,
    ) {
        when (SmartLinkRouter.classifyUrl(rawUrl)) {
            SmartLinkRouter.LinkDestinationType.TELEGRAM -> {
                SmartLinkRouter.openTelegram(context, rawUrl)
            }
            SmartLinkRouter.LinkDestinationType.YOUTUBE -> {
                SmartLinkRouter.openYouTubeApp(context, rawUrl)
            }
            SmartLinkRouter.LinkDestinationType.HILGAMING_POST -> {
                viewModelScope.launch {
                    val internalId = repository.findArticleIdByUrl(rawUrl)
                    if (internalId != null) {
                        onOpenInternalArticle(internalId)
                    } else {
                        onOpenInAppViewer(rawUrl, "HilGaming Post")
                    }
                }
            }
            SmartLinkRouter.LinkDestinationType.EXTERNAL_BROWSER -> {
                SmartLinkRouter.openExternalBrowser(context, rawUrl)
            }
            SmartLinkRouter.LinkDestinationType.UNSUPPORTED -> {
                _messages.tryEmit("Unsupported link format")
            }
        }
    }

    fun handleDownloadClick(
        activity: Activity?,
        articleId: String,
        block: ArticleBlock.DownloadButton,
        onOpenInAppViewer: (url: String, title: String) -> Unit,
    ) {
        val alreadyUnlocked = uiState.value.preferences.activeUnlockExpiry(articleId) != null
        rewardedAdGate.unlockOrProceed(
            activity = activity,
            unlockKey = articleId,
            alreadyUnlocked = alreadyUnlocked,
            onUnlocked = {
                if (rewardedAdGate.isAdGatingActive && !alreadyUnlocked) {
                    viewModelScope.launch {
                        repository.unlockArticleFor24Hours(articleId)
                        _messages.tryEmit("Downloads unlocked for 24 hours")
                    }
                }
                onOpenInAppViewer(block.url, block.label)
            },
            onStatusMessage = { msg -> _messages.tryEmit(msg) },
        )
    }

    fun refreshFromPull() {
        syncNow(fromPull = true)
    }

    fun syncNow(fromPull: Boolean = false) {
        if (_syncState.value is SyncBannerState.Syncing) return
        viewModelScope.launch {
            if (fromPull) _isPullRefreshing.value = true
            _syncState.value = SyncBannerState.Syncing("Connecting to hilgaming.online…")
            try {
                val result = repository.syncFromWebsite(
                    notifyOnNew = true,
                    onProgress = { progress -> _syncState.value = SyncBannerState.Syncing(progress) },
                )
                _syncState.value = result
                when (result) {
                    is SyncBannerState.Success -> _messages.tryEmit(result.message)
                    is SyncBannerState.OfflineFallback -> _messages.tryEmit("Offline — retry queued")
                    else -> Unit
                }
            } finally {
                _isPullRefreshing.value = false
            }
        }
    }

    fun sendPreviewAlert() {
        viewModelScope.launch {
            val sample = uiState.value.featuredArticles.firstOrNull()
                ?: uiState.value.articles.firstOrNull()
                ?: return@launch
            val posted = repository.triggerPreviewNotification(sample)
            if (posted) {
                _messages.tryEmit("Update alert sent! Tap it to open the article.")
            } else if (!NotificationHelper.hasNotificationPermission(getApplication())) {
                _messages.tryEmit("Enable notification permission to show system alerts")
            } else {
                _messages.tryEmit("Alert added to your Updates feed")
            }
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDarkTheme(enabled) }
    }

    fun setTextSize(size: ReaderTextSize) {
        viewModelScope.launch { prefsRepo.setTextSize(size) }
    }

    fun cycleTextSize() {
        viewModelScope.launch {
            val next = uiState.value.preferences.textSize.next()
            prefsRepo.setTextSize(next)
            _messages.tryEmit("Text size: ${next.label}")
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setNotificationsEnabled(enabled)
            val freq = uiState.value.preferences.alertFrequency
            UpdateCheckWorker.schedule(getApplication(), freq, enabled)
            _messages.tryEmit(if (enabled) "Gaming update alerts enabled" else "Update alerts paused")
        }
    }

    fun setAlertFrequency(frequency: AlertFrequency) {
        viewModelScope.launch {
            prefsRepo.setAlertFrequency(frequency)
            UpdateCheckWorker.schedule(
                getApplication(),
                frequency,
                uiState.value.preferences.notificationsEnabled,
            )
            _messages.tryEmit("Checks scheduled: ${frequency.label}")
        }
    }

    fun toggleLabelSubscription(label: String) {
        viewModelScope.launch { prefsRepo.toggleLabelSubscription(label) }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setAppLanguage(language.code)
        }
    }

    fun checkForAppUpdate(manual: Boolean) {
        if (_appUpdateState.value is AppUpdateUiState.Checking ||
            _appUpdateState.value is AppUpdateUiState.Downloading
        ) {
            return
        }
        viewModelScope.launch {
            val prefs = prefsRepo.current()
            val now = System.currentTimeMillis()
            if (!manual && (now - prefs.lastUpdateCheckMs) < AppUpdateManager.CHECK_INTERVAL_MS) {
                return@launch
            }
            if (manual) {
                _appUpdateState.value = AppUpdateUiState.Checking
            }
            when (val result = appUpdateManager.checkForUpdate()) {
                is UpdateCheckResult.Available -> {
                    prefsRepo.recordUpdateCheckTime(now)
                    val info = result.info
                    if (manual || info.latestVersionCode > prefs.dismissedVersionCode) {
                        _appUpdateState.value = AppUpdateUiState.Available(info)
                        VaultAnalytics.logAppUpdateEvent(
                            eventName = "app_update_prompt",
                            targetVersionCode = info.latestVersionCode,
                            detail = if (manual) "manual" else "auto",
                        )
                    } else if (manual) {
                        _appUpdateState.value = AppUpdateUiState.Idle
                    }
                }
                UpdateCheckResult.UpToDate -> {
                    prefsRepo.recordUpdateCheckTime(now)
                    _appUpdateState.value = AppUpdateUiState.Idle
                    if (manual) {
                        _messages.tryEmit("GamingVault v${BuildConfig.VERSION_NAME} is up to date")
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        _appUpdateState.value = AppUpdateUiState.Idle
                        _messages.tryEmit("Could not check for updates right now")
                    }
                }
            }
        }
    }

    fun startAppUpdateDownload() {
        val info: AppUpdateInfo = when (val current = _appUpdateState.value) {
            is AppUpdateUiState.Available -> current.info
            is AppUpdateUiState.Error -> current.info
            is AppUpdateUiState.FallbackBrowser -> current.info
            else -> return
        }

        updateDownloadJob?.cancel()
        VaultAnalytics.logAppUpdateEvent("app_update_download_start", info.latestVersionCode)
        _appUpdateState.value = AppUpdateUiState.Downloading(
            info = info,
            progress = null,
            downloadedBytes = 0L,
            totalBytes = -1L,
        )

        updateDownloadJob = viewModelScope.launch {
            val result = appUpdateManager.downloadApk(
                info = info,
                onProgress = { downloaded, total ->
                    val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    _appUpdateState.value = AppUpdateUiState.Downloading(
                        info = info,
                        progress = fraction,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                    )
                },
            )
            when (result) {
                is ApkDownloadResult.Ready -> {
                    VaultAnalytics.logAppUpdateEvent("app_update_download_complete", info.latestVersionCode)
                    if (appUpdateManager.canInstallPackages()) {
                        _appUpdateState.value = AppUpdateUiState.ReadyToInstall(info, result.apkFile)
                        launchApkInstaller(info, result.apkFile)
                    } else {
                        _appUpdateState.value = AppUpdateUiState.NeedsPermission(info, result.apkFile)
                    }
                }
                is ApkDownloadResult.FallbackToBrowser -> {
                    VaultAnalytics.logAppUpdateEvent(
                        eventName = "app_update_fallback_browser",
                        targetVersionCode = info.latestVersionCode,
                        detail = result.reason,
                    )
                    _appUpdateState.value = AppUpdateUiState.FallbackBrowser(info, result.reason)
                }
                is ApkDownloadResult.Failed -> {
                    VaultAnalytics.logAppUpdateEvent(
                        eventName = "app_update_failed",
                        targetVersionCode = info.latestVersionCode,
                        detail = result.message,
                    )
                    _appUpdateState.value = AppUpdateUiState.Error(info, result.message)
                }
            }
        }
    }

    fun cancelAppUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        appUpdateManager.cleanupOldApks()
        _appUpdateState.value = AppUpdateUiState.Idle
    }

    fun remindUpdateLater() {
        _appUpdateState.value = AppUpdateUiState.Idle
    }

    fun skipAppUpdateVersion() {
        val info = (_appUpdateState.value as? AppUpdateUiState.Available)?.info ?: return
        viewModelScope.launch {
            prefsRepo.setDismissedVersionCode(info.latestVersionCode)
        }
        _appUpdateState.value = AppUpdateUiState.Idle
    }

    fun createUnknownSourcesSettingsIntent() = appUpdateManager.createUnknownSourcesSettingsIntent()

    fun onReturnFromInstallPermission() {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.NeedsPermission && appUpdateManager.canInstallPackages()) {
            _appUpdateState.value = AppUpdateUiState.ReadyToInstall(current.info, current.apkFile)
            launchApkInstaller(current.info, current.apkFile)
        }
    }

    fun installDownloadedApk() {
        val current = _appUpdateState.value
        if (current is AppUpdateUiState.ReadyToInstall) {
            if (!appUpdateManager.canInstallPackages()) {
                _appUpdateState.value = AppUpdateUiState.NeedsPermission(current.info, current.apkFile)
            } else {
                launchApkInstaller(current.info, current.apkFile)
            }
        }
    }

    private fun launchApkInstaller(info: AppUpdateInfo, apkFile: File) {
        val launched = appUpdateManager.launchInstaller(apkFile)
        if (launched) {
            VaultAnalytics.logAppUpdateEvent("app_update_install_launched", info.latestVersionCode)
        } else {
            VaultAnalytics.logAppUpdateEvent("app_update_failed", info.latestVersionCode, "installer_launch_failed")
            _appUpdateState.value = AppUpdateUiState.Error(info, "Could not launch the Android installer.")
        }
    }

    fun openUpdateFallbackInBrowser(context: Context) {
        val info = when (val current = _appUpdateState.value) {
            is AppUpdateUiState.Available -> current.info
            is AppUpdateUiState.FallbackBrowser -> current.info
            is AppUpdateUiState.Error -> current.info
            is AppUpdateUiState.NeedsPermission -> current.info
            is AppUpdateUiState.ReadyToInstall -> current.info
            else -> return
        }
        VaultAnalytics.logAppUpdateEvent("app_update_fallback_browser", info.latestVersionCode, "user_clicked")
        SmartLinkRouter.openExternalBrowser(context, info.browserFallbackUrl)
        _appUpdateState.value = AppUpdateUiState.Idle
    }

    fun dismissAppUpdateDialog() {
        if (_appUpdateState.value !is AppUpdateUiState.Downloading) {
            _appUpdateState.value = AppUpdateUiState.Idle
        }
    }
}
