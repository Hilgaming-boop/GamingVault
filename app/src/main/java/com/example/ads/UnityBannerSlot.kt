package com.example.ads

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.analytics.VaultAnalytics
import com.example.data.model.ArticleBlock
import com.unity3d.services.banners.BannerErrorCode
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

private const val TAG = "UnityBannerSlot"
private const val BANNER_WIDTH_DP = 320
private const val BANNER_HEIGHT_DP = 50

private object BannerSlotGuard {
    @Volatile
    var missingPlacementId: String? = null

    @Volatile
    private var consecutiveNoFill: Int = 0

    @Volatile
    private var nextAllowedLoadMs: Long = 0L

    fun isBackedOff(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < nextAllowedLoadMs

    fun recordLoaded() {
        consecutiveNoFill = 0
        nextAllowedLoadMs = 0L
    }

    fun recordNoFill(nowMs: Long = System.currentTimeMillis()): Long {
        consecutiveNoFill++
        val backoffMs = when {
            consecutiveNoFill <= 1 -> 60_000L
            consecutiveNoFill == 2 -> 120_000L
            else -> 300_000L
        }
        nextAllowedLoadMs = nowMs + backoffMs
        return backoffMs
    }
}

/**
 * Computes up to 3 evenly spaced block indices after which inline banners should render.
 * Avoids short articles, consecutive banners, and download buttons to prevent accidental taps.
 */
fun computeArticleBannerIndices(blocks: List<ArticleBlock>): Set<Int> {
    val count = blocks.size
    val targets = when {
        count < 4 -> return emptySet()
        count < 8 -> listOf((count * 0.50f).toInt())
        count < 12 -> listOf((count * 0.33f).toInt(), (count * 0.67f).toInt())
        else -> listOf(
            (count * 0.25f).toInt(),
            (count * 0.55f).toInt(),
            (count * 0.85f).toInt(),
        )
    }

    val maxSafeIndex = count - 2 // Never attach right after the final block
    val selected = LinkedHashSet<Int>()
    for (raw in targets) {
        val clamped = raw.coerceIn(1, maxSafeIndex)
        val candidate = findSafeBannerIndex(blocks, clamped, maxSafeIndex, selected)
        if (candidate != null) {
            selected.add(candidate)
        }
    }
    return selected
}

private fun findSafeBannerIndex(
    blocks: List<ArticleBlock>,
    preferred: Int,
    maxSafeIndex: Int,
    existing: Set<Int>,
): Int? {
    val offsets = listOf(0, -1, 1, -2, 2)
    for (offset in offsets) {
        val idx = preferred + offset
        if (idx < 1 || idx > maxSafeIndex) continue
        if (existing.any { kotlin.math.abs(it - idx) < 2 }) continue
        val currentIsDownload = blocks[idx] is ArticleBlock.DownloadButton
        val nextIsDownload = idx + 1 < blocks.size && blocks[idx + 1] is ArticleBlock.DownloadButton
        if (currentIsDownload || nextIsDownload) continue
        return idx
    }
    return null
}

/**
 * Renders an inline Unity Ads 320×50 banner slot that occupies zero space until both
 * Unity Ads is configured/initialized and the banner reports `onBannerLoaded`.
 */
@Composable
fun UnityBannerSlot(
    slotKey: String,
    modifier: Modifier = Modifier,
) {
    if (!UnityAdsConfig.isConfigured) return

    val placementId = UnityAdsConfig.bannerPlacementId
    if (BannerSlotGuard.missingPlacementId == placementId) return
    if (BannerSlotGuard.isBackedOff()) return

    val sdkInitialized by UnityAdsConfig.isInitialized.collectAsStateWithLifecycle()
    if (!sdkInitialized) return

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() } ?: return

    var isLoaded by remember(slotKey) { mutableStateOf(false) }
    var hasFailed by remember(slotKey) { mutableStateOf(false) }

    val bannerView = remember(activity, slotKey, placementId) {
        runCatching {
            BannerView(
                activity,
                placementId,
                UnityBannerSize(BANNER_WIDTH_DP, BANNER_HEIGHT_DP),
            ).apply {
                listener = object : BannerView.IListener {
                    override fun onBannerLoaded(bannerAdView: BannerView?) {
                        BannerSlotGuard.recordLoaded()
                        isLoaded = true
                        hasFailed = false
                    }

                    override fun onBannerShown(bannerAdView: BannerView?) {
                        VaultAnalytics.logAdEvent("banner", "impression", placementId, slotKey)
                    }

                    override fun onBannerClick(bannerAdView: BannerView?) {
                        VaultAnalytics.logAdEvent("banner", "click", placementId, slotKey)
                    }

                    override fun onBannerFailedToLoad(
                        bannerAdView: BannerView?,
                        errorInfo: BannerErrorInfo?,
                    ) {
                        isLoaded = false
                        hasFailed = true
                        val msg = errorInfo?.errorMessage.orEmpty()
                        val code = errorInfo?.errorCode
                        VaultAnalytics.logAdEvent("banner", "load_failed", placementId, code?.name)
                        val isMissingPlacement =
                            msg.contains("Placement not found", ignoreCase = true) ||
                                msg.contains("PLACEMENT_NOT_FOUND", ignoreCase = true)
                        val isNoFill =
                            code == BannerErrorCode.NO_FILL ||
                                msg.contains("NO_FILL", ignoreCase = true) ||
                                msg.contains("No ad fill", ignoreCase = true)
                        when {
                            isMissingPlacement -> {
                                BannerSlotGuard.missingPlacementId = placementId
                                Log.w(TAG, "Banner placement '$placementId' not found — check UNITY_BANNER_PLACEMENT_ID in Secrets.")
                            }
                            isNoFill -> {
                                val backoffMs = BannerSlotGuard.recordNoFill()
                                Log.d(TAG, "Banner [$slotKey] no fill for '$placementId'; pausing retries for ${backoffMs / 1000}s.")
                            }
                            else -> {
                                Log.w(TAG, "Banner [$slotKey] failed: $msg")
                            }
                        }
                    }

                    override fun onBannerLeftApplication(bannerAdView: BannerView?) = Unit
                }
            }
        }.onFailure {
            hasFailed = true
            Log.w(TAG, "Banner [$slotKey] init exception", it)
        }.getOrNull()
    } ?: return

    DisposableEffect(bannerView) {
        if (!BannerSlotGuard.isBackedOff()) {
            runCatching { bannerView.load() }
                .onFailure {
                    hasFailed = true
                    Log.w(TAG, "Banner [$slotKey] load exception", it)
                }
        } else {
            hasFailed = true
        }
        onDispose {
            runCatching { bannerView.destroy() }
        }
    }

    if (hasFailed) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("unity_banner_$slotKey"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = if (isLoaded) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            modifier = if (isLoaded) {
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            } else {
                Modifier.height(0.dp).alpha(0f)
            },
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = if (isLoaded) Modifier.padding(horizontal = 10.dp, vertical = 8.dp) else Modifier,
            ) {
                AnimatedVisibility(
                    visible = isLoaded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Text(
                        text = stringResource(R.string.ad_label),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 0.6.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
                AndroidView(
                    factory = { bannerView },
                    modifier = Modifier
                        .width(BANNER_WIDTH_DP.dp)
                        .height(if (isLoaded) BANNER_HEIGHT_DP.dp else 0.dp),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
