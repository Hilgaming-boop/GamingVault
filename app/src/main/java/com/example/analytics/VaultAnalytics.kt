package com.example.analytics

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Lightweight, fault-tolerant wrapper around Google Analytics for Firebase (GA4).
 * Uses standard GA4 events (`share`, `select_content`, `ad_impression`) alongside
 * compact custom events (`article_open`, `bookmark_updated`, `ad_event`).
 */
object VaultAnalytics {
    private const val TAG = "VaultAnalytics"
    private const val MAX_PARAM_LEN = 100

    @Volatile
    private var analytics: FirebaseAnalytics? = null

    fun init(context: Context) {
        if (analytics != null) return
        runCatching {
            analytics = FirebaseAnalytics.getInstance(context.applicationContext)
            Log.d(TAG, "Firebase Analytics initialized")
        }.onFailure {
            Log.w(TAG, "Firebase Analytics unavailable", it)
        }
    }

    fun logArticleOpened(
        articleId: String,
        source: String,
        label: String? = null,
    ) {
        val instance = analytics ?: return
        runCatching {
            val openBundle = Bundle().apply {
                putString("article_id", articleId.take(MAX_PARAM_LEN))
                putString("source", source.take(MAX_PARAM_LEN))
                if (!label.isNullOrBlank()) {
                    putString("label", label.take(MAX_PARAM_LEN))
                }
            }
            instance.logEvent("article_open", openBundle)

            val selectBundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.CONTENT_TYPE, "article")
                putString(FirebaseAnalytics.Param.ITEM_ID, articleId.take(MAX_PARAM_LEN))
            }
            instance.logEvent(FirebaseAnalytics.Event.SELECT_CONTENT, selectBundle)
        }
    }

    fun logArticleShared(
        articleId: String,
        title: String,
    ) {
        val instance = analytics ?: return
        runCatching {
            val bundle = Bundle().apply {
                putString(FirebaseAnalytics.Param.CONTENT_TYPE, "article")
                putString(FirebaseAnalytics.Param.ITEM_ID, articleId.take(MAX_PARAM_LEN))
                putString("item_title", title.take(MAX_PARAM_LEN))
                putString(FirebaseAnalytics.Param.METHOD, "android_share_sheet")
            }
            instance.logEvent(FirebaseAnalytics.Event.SHARE, bundle)
        }
    }

    fun logBookmarkChanged(
        articleId: String,
        bookmarked: Boolean,
        label: String? = null,
    ) {
        val instance = analytics ?: return
        runCatching {
            val bundle = Bundle().apply {
                putString("article_id", articleId.take(MAX_PARAM_LEN))
                putString("action", if (bookmarked) "add" else "remove")
                if (!label.isNullOrBlank()) {
                    putString("label", label.take(MAX_PARAM_LEN))
                }
            }
            instance.logEvent("bookmark_updated", bundle)
        }
    }

    /**
     * Logs Unity Ads lifecycle events across rewarded, interstitial, and banner formats.
     *
     * @param format one of `"rewarded"`, `"interstitial"`, or `"banner"`.
     * @param action e.g. `"show"`, `"impression"`, `"click"`, `"complete"`, `"load_failed"`, `"show_failed"`.
     */
    fun logAdEvent(
        format: String,
        action: String,
        placementId: String,
        detail: String? = null,
    ) {
        val instance = analytics ?: return
        runCatching {
            val bundle = Bundle().apply {
                putString("ad_format", format.take(MAX_PARAM_LEN))
                putString("ad_action", action.take(MAX_PARAM_LEN))
                putString("placement_id", placementId.take(MAX_PARAM_LEN))
                if (!detail.isNullOrBlank()) {
                    putString("detail", detail.take(MAX_PARAM_LEN))
                }
            }
            instance.logEvent("ad_event", bundle)

            if (action == "impression" || action == "show") {
                val impressionBundle = Bundle().apply {
                    putString(FirebaseAnalytics.Param.AD_PLATFORM, "unity_ads")
                    putString(FirebaseAnalytics.Param.AD_SOURCE, "unity")
                    putString(FirebaseAnalytics.Param.AD_FORMAT, format.take(MAX_PARAM_LEN))
                    putString(FirebaseAnalytics.Param.AD_UNIT_NAME, placementId.take(MAX_PARAM_LEN))
                }
                instance.logEvent(FirebaseAnalytics.Event.AD_IMPRESSION, impressionBundle)
            }
        }
    }

    fun logAppUpdateEvent(
        eventName: String,
        targetVersionCode: Int,
        detail: String? = null,
    ) {
        val instance = analytics ?: return
        runCatching {
            val bundle = Bundle().apply {
                putInt("target_version_code", targetVersionCode)
                if (!detail.isNullOrBlank()) {
                    putString("detail", detail.take(MAX_PARAM_LEN))
                }
            }
            instance.logEvent(eventName.take(40), bundle)
        }
    }
}
