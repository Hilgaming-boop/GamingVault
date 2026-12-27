package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.analytics.VaultAnalytics
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Unity Ads configuration wired directly from `.env` / Secrets panel via BuildConfig.
 * When `UNITY_GAME_ID` is empty, GamingVault leaves download buttons unlocked and hides
 * all banner/interstitial slots with zero fake ad walls.
 */
object UnityAdsConfig {
    val gameId: String
        get() = BuildConfig.UNITY_GAME_ID.trim()

    val rewardedPlacementId: String
        get() = BuildConfig.UNITY_REWARDED_PLACEMENT_ID.trim().ifBlank { "Rewarded_Android" }

    val interstitialPlacementId: String
        get() = BuildConfig.UNITY_INTERSTITIAL_PLACEMENT_ID.trim().ifBlank { "Interstitial_Android" }

    val bannerPlacementId: String
        get() = BuildConfig.UNITY_BANNER_PLACEMENT_ID.trim().ifBlank { "Banner_Android" }

    val testMode: Boolean
        get() = BuildConfig.UNITY_ADS_TEST_MODE.trim().equals("true", ignoreCase = true)

    val isConfigured: Boolean
        get() = gameId.isNotBlank()

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    internal fun markInitialized() {
        _isInitialized.value = true
    }
}

interface RewardedAdGate {
    val isAdGatingActive: Boolean
    fun initialize(context: Context, onInitialized: (() -> Unit)? = null)
    fun unlockOrProceed(
        activity: Activity?,
        unlockKey: String,
        alreadyUnlocked: Boolean,
        onUnlocked: () -> Unit,
        onStatusMessage: (String) -> Unit,
    )
}

class UnityRewardedAdGate : RewardedAdGate {

    override val isAdGatingActive: Boolean
        get() = UnityAdsConfig.isConfigured

    private var initialized = false

    override fun initialize(context: Context, onInitialized: (() -> Unit)?) {
        if (!UnityAdsConfig.isConfigured) return
        if (initialized && UnityAds.isInitialized) {
            UnityAdsConfig.markInitialized()
            onInitialized?.invoke()
            return
        }
        runCatching {
            UnityAds.initialize(
                context.applicationContext,
                UnityAdsConfig.gameId,
                UnityAdsConfig.testMode,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() {
                        initialized = true
                        UnityAdsConfig.markInitialized()
                        Log.d("UnityRewardedAdGate", "Unity Ads initialized")
                        onInitialized?.invoke()
                    }

                    override fun onInitializationFailed(
                        error: UnityAds.UnityAdsInitializationError?,
                        message: String?,
                    ) {
                        Log.w("UnityRewardedAdGate", "Init failed: $error $message")
                    }
                },
            )
        }.onFailure {
            Log.w("UnityRewardedAdGate", "Unity Ads init exception", it)
        }
    }

    override fun unlockOrProceed(
        activity: Activity?,
        unlockKey: String,
        alreadyUnlocked: Boolean,
        onUnlocked: () -> Unit,
        onStatusMessage: (String) -> Unit,
    ) {
        // Pass straight through when unlocked or when Unity Game ID is not yet set in Secrets
        if (alreadyUnlocked || !UnityAdsConfig.isConfigured || activity == null) {
            onUnlocked()
            return
        }

        if (!UnityAds.isInitialized) {
            initialize(activity)
            onStatusMessage("Preparing Unity Ads… please tap again in a moment.")
            return
        }

        val placementId = UnityAdsConfig.rewardedPlacementId
        onStatusMessage("Loading rewarded video…")
        UnityAds.load(
            placementId,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(pid: String?) {
                    UnityAds.show(
                        activity,
                        pid ?: placementId,
                        UnityAdsShowOptions(),
                        object : IUnityAdsShowListener {
                            override fun onUnityAdsShowFailure(
                                pid: String?,
                                error: UnityAds.UnityAdsShowError?,
                                message: String?,
                            ) {
                                VaultAnalytics.logAdEvent("rewarded", "show_failed", placementId, error?.name)
                                onStatusMessage("Ad unavailable right now — please try again.")
                            }

                            override fun onUnityAdsShowStart(pid: String?) {
                                VaultAnalytics.logAdEvent("rewarded", "show", placementId)
                            }

                            override fun onUnityAdsShowClick(pid: String?) {
                                VaultAnalytics.logAdEvent("rewarded", "click", placementId)
                            }

                            override fun onUnityAdsShowComplete(
                                pid: String?,
                                state: UnityAds.UnityAdsShowCompletionState?,
                            ) {
                                VaultAnalytics.logAdEvent("rewarded", "complete", placementId, state?.name)
                                if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                                    onUnlocked()
                                } else {
                                    onStatusMessage("Watch the full video to unlock this download.")
                                }
                            }
                        },
                    )
                }

                override fun onUnityAdsFailedToLoad(
                    pid: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?,
                ) {
                    VaultAnalytics.logAdEvent("rewarded", "load_failed", placementId, error?.name)
                    onStatusMessage("Could not load rewarded ad right now.")
                }
            },
        )
    }
}
