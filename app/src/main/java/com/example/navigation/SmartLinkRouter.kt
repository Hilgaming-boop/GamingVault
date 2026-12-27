package com.example.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.remote.BloggerArticleParser
import java.net.URI

object SmartLinkRouter {

    enum class LinkDestinationType {
        HILGAMING_POST,
        TELEGRAM,
        YOUTUBE,
        EXTERNAL_BROWSER,
        UNSUPPORTED,
    }

    fun classifyUrl(rawUrl: String): LinkDestinationType {
        val safe = BloggerArticleParser.normalizeSafeLinkUrl(rawUrl) ?: return LinkDestinationType.UNSUPPORTED
        if (safe.startsWith("tg://", ignoreCase = true)) return LinkDestinationType.TELEGRAM

        val host = runCatching { URI(safe).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
        return when {
            host == "t.me" || host == "telegram.me" || host.endsWith(".telegram.me") ->
                LinkDestinationType.TELEGRAM
            host == "youtube.com" || host == "m.youtube.com" || host == "youtu.be" || host.endsWith(".youtube.com") ->
                LinkDestinationType.YOUTUBE
            host == "hilgaming.online" || host.endsWith(".hilgaming.online") ->
                LinkDestinationType.HILGAMING_POST
            else -> LinkDestinationType.EXTERNAL_BROWSER
        }
    }

    fun openExternalBrowser(context: Context, rawUrl: String) {
        val safe = BloggerArticleParser.normalizeSafeHttpUrl(rawUrl) ?: return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openTelegram(context: Context, rawUrl: String) {
        val safe = BloggerArticleParser.normalizeSafeLinkUrl(rawUrl) ?: return
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).apply {
                setPackage("org.telegram.messenger")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openExternalBrowser(context, safe)
        } catch (_: Exception) {
            openExternalBrowser(context, safe)
        }
    }

    fun openYouTubeApp(context: Context, videoIdOrUrl: String) {
        val safeUrl = if (videoIdOrUrl.length == 11 && videoIdOrUrl.matches(Regex("^[A-Za-z0-9_-]{11}$"))) {
            "https://www.youtube.com/watch?v=$videoIdOrUrl"
        } else {
            BloggerArticleParser.normalizeSafeHttpUrl(videoIdOrUrl) ?: return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openExternalBrowser(context, safeUrl)
        } catch (_: Exception) {
            openExternalBrowser(context, safeUrl)
        }
    }
}
