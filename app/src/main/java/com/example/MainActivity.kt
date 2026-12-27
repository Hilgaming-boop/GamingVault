package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ai.configureAppCheck
import com.example.analytics.VaultAnalytics
import com.example.i18n.AppLanguage
import com.example.i18n.createLocalizedContext
import com.example.navigation.AppLinkHelper
import com.example.navigation.SmartLinkRouter
import com.example.notifications.NotificationHelper
import com.example.ui.ArticleTranslationUiState
import com.example.ui.GamingVaultViewModel
import com.example.ui.components.AppUpdateDialog
import com.example.ui.components.LanguagePickerDialog
import com.example.update.AppUpdateUiState
import com.example.ui.screens.AlertsScreen
import com.example.ui.screens.ArticleReaderScreen
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.HomeFeedScreen
import com.example.ui.screens.HubAboutScreen
import com.example.ui.screens.InAppLinkViewerScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.theme.GamingVaultTheme

private object Routes {
    const val VAULT = "vault"
    const val EXPLORE = "explore"
    const val SAVED = "saved"
    const val ALERTS = "alerts"
    const val ARTICLE = "article/{articleId}"
    const val HUB_ABOUT = "hub_about"
    const val VIEWER = "viewer?url={url}&title={title}"

    fun article(id: String): String = "article/$id"
    fun viewer(url: String, title: String): String =
        "viewer?url=${Uri.encode(url)}&title=${Uri.encode(title)}"
}

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val topDestinations = listOf(
    NavDestination(Routes.VAULT, R.string.nav_vault, Icons.Filled.Home, Icons.Outlined.Home, "nav_vault"),
    NavDestination(Routes.EXPLORE, R.string.nav_explore, Icons.Filled.Explore, Icons.Outlined.Explore, "nav_explore"),
    NavDestination(Routes.SAVED, R.string.nav_saved, Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder, "nav_saved"),
    NavDestination(Routes.ALERTS, R.string.nav_alerts, Icons.Filled.Notifications, Icons.Outlined.Notifications, "nav_alerts"),
)

class MainActivity : ComponentActivity() {
    private val viewModel: GamingVaultViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI, ViewModels, or AI calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        handleDeepLink(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val appLanguage = AppLanguage.fromCode(state.preferences.appLanguageCode)
            val baseContext = LocalContext.current
            val baseConfig = androidx.compose.ui.platform.LocalConfiguration.current
            val localizedConfig = remember(baseConfig, appLanguage) {
                android.content.res.Configuration(baseConfig).apply {
                    val locale = appLanguage.resolveLocale()
                    setLocale(locale)
                    setLayoutDirection(locale)
                }
            }
            val localizedContext = remember(baseContext, appLanguage) {
                createLocalizedContext(baseContext, appLanguage)
            }
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                androidx.compose.ui.platform.LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides appLanguage.layoutDirection(),
            ) {
                GamingVaultTheme(darkTheme = state.preferences.darkTheme) {
                    GamingVaultRoot(viewModel = viewModel, activity = this)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun handleDeepLink(intent: Intent?) {
        val deepLink = AppLinkHelper.parseIncomingIntent(intent)
        if (deepLink != null) {
            viewModel.setDeepLink(deepLink)
        }
    }
}

@Composable
private fun GamingVaultRoot(
    viewModel: GamingVaultViewModel,
    activity: Activity,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pendingDeepLink by viewModel.pendingDeepLinkArticleId.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var hasNotificationPermission by remember {
        mutableStateOf(NotificationHelper.hasNotificationPermission(context))
    }
    var showLanguagePicker by remember { mutableStateOf(false) }

    val installPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.onReturnFromInstallPermission()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotificationPermission = granted || NotificationHelper.hasNotificationPermission(context)
        if (granted) {
            viewModel.setNotificationsEnabled(true)
        }
    }

    val requestNotificationPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotificationPermission = NotificationHelper.hasNotificationPermission(context)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(pendingDeepLink) {
        val targetId = pendingDeepLink
        if (!targetId.isNullOrBlank()) {
            VaultAnalytics.logArticleOpened(articleId = targetId, source = "deep_link")
            navController.navigate(Routes.article(targetId)) {
                launchSingleTop = true
            }
            viewModel.consumeDeepLinkArticle()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelChrome = currentRoute in topDestinations.map { it.route }

    val interstitialAdManager = remember(activity) {
        (activity.application as GamingVaultApp).container.interstitialAdManager
    }

    val openArticle: (String, String, String?) -> Unit = { articleId, source, label ->
        VaultAnalytics.logArticleOpened(articleId = articleId, source = source, label = label)
        navController.navigate(Routes.article(articleId))
        interstitialAdManager.onArticleOpened(activity)
    }

    val navigateToTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = if (showTopLevelChrome) WindowInsets.safeDrawing else WindowInsets(0),
            bottomBar = {
                if (showTopLevelChrome && !useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = if (dest.route == Routes.ALERTS) state.unreadAlertCount else 0,
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showTopLevelChrome && useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        unreadCount = if (dest.route == Routes.ALERTS) state.unreadAlertCount else 0,
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    val topRoutes = remember { topDestinations.map { it.route }.toSet() }
                    NavHost(
                        navController = navController,
                        startDestination = Routes.VAULT,
                        enterTransition = {
                            if (initialState.destination.route in topRoutes && targetState.destination.route in topRoutes) {
                                fadeIn(animationSpec = tween(220))
                            } else {
                                slideInHorizontally(
                                    animationSpec = tween(280, easing = FastOutSlowInEasing),
                                    initialOffsetX = { it / 5 },
                                ) + fadeIn(animationSpec = tween(260))
                            }
                        },
                        exitTransition = {
                            if (initialState.destination.route in topRoutes && targetState.destination.route in topRoutes) {
                                fadeOut(animationSpec = tween(160))
                            } else {
                                slideOutHorizontally(
                                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                                    targetOffsetX = { -it / 8 },
                                ) + fadeOut(animationSpec = tween(200))
                            }
                        },
                        popEnterTransition = {
                            if (initialState.destination.route in topRoutes && targetState.destination.route in topRoutes) {
                                fadeIn(animationSpec = tween(220))
                            } else {
                                slideInHorizontally(
                                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                                    initialOffsetX = { -it / 8 },
                                ) + fadeIn(animationSpec = tween(220))
                            }
                        },
                        popExitTransition = {
                            if (initialState.destination.route in topRoutes && targetState.destination.route in topRoutes) {
                                fadeOut(animationSpec = tween(160))
                            } else {
                                slideOutHorizontally(
                                    animationSpec = tween(260, easing = FastOutSlowInEasing),
                                    targetOffsetX = { it / 5 },
                                ) + fadeOut(animationSpec = tween(220))
                            }
                        },
                    ) {
                        composable(Routes.VAULT) {
                            HomeFeedScreen(
                                state = state,
                                hasNotificationPermission = hasNotificationPermission,
                                onRequestNotificationPermission = requestNotificationPermission,
                                onLabelSelected = viewModel::selectLabel,
                                onArticleClick = { article ->
                                    openArticle(article.id, "home", article.primaryLabel)
                                },
                                onBookmarkToggle = viewModel::toggleBookmark,
                                onSyncClick = { viewModel.syncNow(fromPull = false) },
                                onPullRefresh = viewModel::refreshFromPull,
                                onOpenHubInfo = { navController.navigate(Routes.HUB_ABOUT) },
                            )
                        }

                        composable(Routes.EXPLORE) {
                            ExploreScreen(
                                state = state,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectExploreLabel = viewModel::selectExploreLabel,
                                onArticleClick = { article ->
                                    openArticle(article.id, "explore", article.primaryLabel)
                                },
                                onBookmarkToggle = viewModel::toggleBookmark,
                                onBack = { navigateToTab(Routes.VAULT) },
                            )
                        }

                        composable(Routes.SAVED) {
                            SavedScreen(
                                state = state,
                                onArticleClick = { article ->
                                    openArticle(article.id, "saved", article.primaryLabel)
                                },
                                onBookmarkToggle = viewModel::toggleBookmark,
                                onClearHistory = viewModel::clearHistory,
                                onExploreClick = { navigateToTab(Routes.EXPLORE) },
                                onBack = { navigateToTab(Routes.VAULT) },
                            )
                        }

                        composable(Routes.ALERTS) {
                            AlertsScreen(
                                state = state,
                                onAlertClick = { alert ->
                                    viewModel.markAlertRead(alert.id)
                                    openArticle(alert.articleId, "alerts", alert.labelText)
                                },
                                onMarkAllRead = viewModel::markAllAlertsRead,
                                onBack = { navigateToTab(Routes.VAULT) },
                            )
                        }

                        composable(
                            route = Routes.ARTICLE,
                            arguments = listOf(navArgument("articleId") { type = NavType.StringType }),
                        ) { entry ->
                            val articleId = entry.arguments?.getString("articleId").orEmpty()
                            val articleFlow = remember(articleId) { viewModel.observeArticle(articleId) }
                            val article by articleFlow.collectAsStateWithLifecycle(initialValue = null)
                            val translationFlow = remember(articleId) { viewModel.observeTranslationState(articleId) }
                            val translationState by translationFlow.collectAsStateWithLifecycle(
                                initialValue = ArticleTranslationUiState.Original,
                            )
                            val related = remember(state.articles, articleId) {
                                state.articles.filter { it.id != articleId }.take(3)
                            }
                            val unlockExpiry = state.preferences.activeUnlockExpiry(articleId)
                            ArticleReaderScreen(
                                article = article,
                                relatedArticles = related,
                                textSize = state.preferences.textSize,
                                isAdGatingActive = state.isAdGatingActive,
                                unlockExpiryEpochMs = unlockExpiry,
                                translationState = translationState,
                                onTranslateArticle = { target, language ->
                                    viewModel.translateArticle(target, language)
                                },
                                onShowOriginal = {
                                    viewModel.showOriginalArticle(articleId)
                                },
                                onBack = { navController.popBackStack() },
                                onBookmarkToggle = viewModel::toggleBookmark,
                                onCycleTextSize = viewModel::cycleTextSize,
                                onOpenArticle = { next ->
                                    openArticle(next.id, "related", next.primaryLabel)
                                },
                                onLinkClick = { rawUrl ->
                                    viewModel.handleArticleLinkClick(
                                        context = context,
                                        rawUrl = rawUrl,
                                        onOpenInternalArticle = { targetId ->
                                            openArticle(targetId, "internal_link", null)
                                        },
                                        onOpenInAppViewer = { url, title ->
                                            navController.navigate(Routes.viewer(url, title))
                                        },
                                    )
                                },
                                onOpenYouTubeApp = { videoId ->
                                    SmartLinkRouter.openYouTubeApp(context, videoId)
                                },
                                onDownloadClick = { block ->
                                    viewModel.handleDownloadClick(
                                        activity = activity,
                                        articleId = articleId,
                                        block = block,
                                        onOpenInAppViewer = { url, title ->
                                            navController.navigate(Routes.viewer(url, title))
                                        },
                                    )
                                },
                                onMarkRead = viewModel::markArticleRead,
                                onSyncFeed = { viewModel.syncNow(fromPull = false) },
                            )
                        }

                        composable(
                            route = Routes.VIEWER,
                            arguments = listOf(
                                navArgument("url") { type = NavType.StringType; defaultValue = "" },
                                navArgument("title") { type = NavType.StringType; defaultValue = "Download" },
                            ),
                        ) { entry ->
                            val url = entry.arguments?.getString("url").orEmpty()
                            val title = entry.arguments?.getString("title").orEmpty()
                            InAppLinkViewerScreen(
                                url = url,
                                title = title,
                                onBack = { navController.popBackStack() },
                            )
                        }

                        composable(Routes.HUB_ABOUT) {
                            HubAboutScreen(
                                state = state,
                                hasNotificationPermission = hasNotificationPermission,
                                onRequestPermission = requestNotificationPermission,
                                onToggleNotifications = viewModel::setNotificationsEnabled,
                                onSelectFrequency = viewModel::setAlertFrequency,
                                onToggleLabelSubscription = viewModel::toggleLabelSubscription,
                                onCheckUpdatesNow = { viewModel.syncNow(fromPull = false) },
                                onSendPreviewAlert = viewModel::sendPreviewAlert,
                                onToggleDarkTheme = viewModel::setDarkTheme,
                                onSelectTextSize = viewModel::setTextSize,
                                onBack = { navController.popBackStack() },
                                onSyncNow = { viewModel.syncNow(fromPull = false) },
                                onOpenLanguagePicker = { showLanguagePicker = true },
                                isCheckingAppUpdate = appUpdateState is AppUpdateUiState.Checking,
                                onCheckAppUpdate = { viewModel.checkForAppUpdate(manual = true) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLanguagePicker) {
        val currentLanguage = AppLanguage.fromCode(state.preferences.appLanguageCode)
        LanguagePickerDialog(
            currentLanguage = currentLanguage,
            onSelectLanguage = { selected ->
                viewModel.setAppLanguage(selected)
            },
            onDismiss = { showLanguagePicker = false },
        )
    }

    AppUpdateDialog(
        state = appUpdateState,
        onStartUpdate = viewModel::startAppUpdateDownload,
        onRemindLater = viewModel::remindUpdateLater,
        onSkipVersion = viewModel::skipAppUpdateVersion,
        onCancelDownload = viewModel::cancelAppUpdateDownload,
        onGrantInstallPermission = {
            installPermissionLauncher.launch(viewModel.createUnknownSourcesSettingsIntent())
        },
        onInstallNow = viewModel::installDownloadedApk,
        onOpenInBrowser = { viewModel.openUpdateFallbackInBrowser(context) },
        onDismiss = viewModel::dismissAppUpdateDialog,
    )
}

@Composable
private fun NavTabIcon(
    dest: NavDestination,
    selected: Boolean,
    unreadCount: Int,
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (unreadCount > 0) {
        BadgedBox(
            badge = {
                AnimatedContent(
                    targetState = if (unreadCount > 9) "9+" else "$unreadCount",
                    transitionSpec = {
                        (scaleIn(tween(180)) + fadeIn(tween(160))) togetherWith
                            (scaleOut(tween(120)) + fadeOut(tween(120)))
                    },
                    label = "badge_count",
                ) { text ->
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ) {
                        Text(text)
                    }
                }
            },
        ) {
            Icon(imageVector = icon, contentDescription = null)
        }
    } else {
        Icon(imageVector = icon, contentDescription = null)
    }
}
