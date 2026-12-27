package com.example.ads

import android.app.Activity
import android.util.Log
import com.example.analytics.VaultAnalytics
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions

/**
 * Manages Unity Ads interstitial preloading and frequency capping so full-screen ads
 * never disrupt reading or block navigation.
 *
 * Policy: every 3 article opens, with at least a 2-minute cooldown between interstitials.
 */
class InterstitialAdManager(
    private val articlesPerAd: Int = DEFAULT_ARTICLES_PER_AD,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {
    private var articlesOpenedSinceAd: Int = 0
    private var lastShownEpochMs: Long = 0L
    private var isLoaded: Boolean = false
    private var isLoading: Boolean = false
    private var isShowing: Boolean = false
    private var placementMissing: Boolean = false
    private var consecutiveFailures: Int = 0
    private var nextRetryAllowedAtMs: Long = 0L

    fun preload() {
        if (!UnityAdsConfig.isConfigured || !UnityAds.isInitialized) return
        if (placementMissing || isLoaded || isLoading || isShowing) return

        val now = System.currentTimeMillis()
        if (now < nextRetryAllowedAtMs) return

        val placementId = UnityAdsConfig.interstitialPlacementId
        isLoading = true
        runCatching {
            UnityAds.load(
                placementId,
                object : IUnityAdsLoadListener {
                    override fun onUnityAdsAdLoaded(pid: String?) {
                        isLoading = false
                        isLoaded = true
                        consecutiveFailures = 0
                        nextRetryAllowedAtMs = 0L
                        Log.d(TAG, "Interstitial preloaded: $pid")
                    }

                    override fun onUnityAdsFailedToLoad(
                        pid: String?,
                        error: UnityAds.UnityAdsLoadError?,
                        message: String?,
                    ) {
                        isLoading = false
                        isLoaded = false
                        val isMissingPlacement = error == UnityAds.UnityAdsLoadError.INVALID_ARGUMENT ||
                            message.orEmpty().contains("Placement not found", ignoreCase = true) ||
                            message.orEmpty().contains("PLACEMENT_NOT_FOUND", ignoreCase = true)
                        VaultAnalytics.logAdEvent("interstitial", "load_failed", placementId, error?.name)
                        if (isMissingPlacement) {
                            placementMissing = true
                            Log.w(TAG, "Interstitial placement '$placementId' not found — check UNITY_INTERSTITIAL_PLACEMENT_ID in Secrets.")
                        } else {
                            consecutiveFailures++
                            val backoffMs = when {
                                consecutiveFailures <= 1 -> 60_000L
                                consecutiveFailures == 2 -> 120_000L
                                else -> 300_000L
                            }
                            nextRetryAllowedAtMs = System.currentTimeMillis() + backoffMs
                            if (error == UnityAds.UnityAdsLoadError.NO_FILL) {
                                Log.d(TAG, "Interstitial no fill for '$placementId'; retrying in ${backoffMs / 1000}s.")
                            } else {
                                Log.w(TAG, "Interstitial load failed ($error): $message")
                            }
                        }
                    }
                },
            )
        }.onFailure {
            isLoading = false
            isLoaded = false
            consecutiveFailures++
            nextRetryAllowedAtMs = System.currentTimeMillis() + 60_000L
            Log.w(TAG, "Interstitial preload exception", it)
        }
    }

    /**
     * Records an article transition and displays a preloaded interstitial only when both
     * the open-count threshold and cooldown window are satisfied. Never blocks navigation.
     */
    fun onArticleOpened(activity: Activity?) {
        if (!UnityAdsConfig.isConfigured) return
        articlesOpenedSinceAd++

        if (!UnityAds.isInitialized || activity == null || activity.isFinishing || isShowing) {
            return
        }

        val now = System.currentTimeMillis()
        val cooldownElapsed = lastShownEpochMs == 0L || (now - lastShownEpochMs) >= cooldownMs
        if (articlesOpenedSinceAd < articlesPerAd || !cooldownElapsed) {
            preload()
            return
        }

        if (!isLoaded) {
            preload()
            return
        }

        val placementId = UnityAdsConfig.interstitialPlacementId
        isLoaded = false
        isShowing = true
        articlesOpenedSinceAd = 0
        lastShownEpochMs = now

        runCatching {
            UnityAds.show(
                activity,
                placementId,
                UnityAdsShowOptions(),
                object : IUnityAdsShowListener {
                    override fun onUnityAdsShowFailure(
                        pid: String?,
                        error: UnityAds.UnityAdsShowError?,
                        message: String?,
                    ) {
                        isShowing = false
                        VaultAnalytics.logAdEvent("interstitial", "show_failed", placementId, error?.name)
                        Log.w(TAG, "Interstitial show failed ($error): $message")
                        preload()
                    }

                    override fun onUnityAdsShowStart(pid: String?) {
                        VaultAnalytics.logAdEvent("interstitial", "show", placementId)
                    }

                    override fun onUnityAdsShowClick(pid: String?) {
                        VaultAnalytics.logAdEvent("interstitial", "click", placementId)
                    }

                    override fun onUnityAdsShowComplete(
                        pid: String?,
                        state: UnityAds.UnityAdsShowCompletionState?,
                    ) {
                        isShowing = false
                        VaultAnalytics.logAdEvent("interstitial", "complete", placementId, state?.name)
                        preload()
                    }
                },
            )
        }.onFailure {
            isShowing = false
            Log.w(TAG, "Interstitial show exception", it)
            preload()
        }
    }

    companion object {
        private const val TAG = "InterstitialAdManager"
        const val DEFAULT_ARTICLES_PER_AD = 3
        const val DEFAULT_COOLDOWN_MS = 120_000L // 2 minutes
    }
}
