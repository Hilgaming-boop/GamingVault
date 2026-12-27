package com.example

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.ai.ArticleTranslationRepository
import com.example.analytics.VaultAnalytics
import com.example.ads.InterstitialAdManager
import com.example.ads.RewardedAdGate
import com.example.ads.UnityRewardedAdGate
import com.example.data.local.GamingVaultDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.HilGamingFeedClient
import com.example.data.repository.GamingVaultRepository
import com.example.notifications.NotificationHelper
import com.example.notifications.UpdateCheckWorker
import com.example.update.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    private val database = GamingVaultDatabase.getInstance(application)
    val preferencesRepository = PreferencesRepository(application)
    private val feedClient = HilGamingFeedClient()
    val rewardedAdGate: RewardedAdGate = UnityRewardedAdGate()
    val interstitialAdManager = InterstitialAdManager()
    val articleTranslationRepository = ArticleTranslationRepository()
    val appUpdateManager = AppUpdateManager(application)
    val vaultRepository = GamingVaultRepository(
        context = application,
        dao = database.vaultDao(),
        feedClient = feedClient,
        preferencesRepository = preferencesRepository,
    )
}

class GamingVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        VaultAnalytics.init(this)
        NotificationHelper.createChannels(this)
        container.rewardedAdGate.initialize(this) {
            container.interstitialAdManager.preload()
        }

        appScope.launch {
            container.appUpdateManager.cleanupOldApks()
            container.vaultRepository.ensureSeeded()
            val prefs = container.preferencesRepository.current()
            UpdateCheckWorker.schedule(
                context = this@GamingVaultApp,
                frequency = prefs.alertFrequency,
                enabled = prefs.notificationsEnabled,
            )
        }

        // Foreground resume check: if > 5 minutes elapsed since last sync, refresh & notify newest post
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    appScope.launch {
                        container.vaultRepository.syncIfStale(
                            minIntervalMs = GamingVaultRepository.FIVE_MINUTES_MS,
                            notifyOnNew = true,
                        )
                    }
                }
            }
        )
    }
}
