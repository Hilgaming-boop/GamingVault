package com.example.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig
import com.example.R
import com.example.data.model.Article
import com.example.data.remote.BloggerArticleParser
import com.example.notifications.NotificationHelper
import java.util.Locale

data class IncomingDeepLink(
    val articleId: String? = null,
    val fallbackUrl: String? = null,
)

object AppLinkHelper {
    const val APP_LINK_SCHEME = "gamingvault"
    const val APP_LINK_CUSTOM_HOST = "article"
    const val APP_LINK_VERIFIED_HOST = "gen-lang-client-0543998933.web.app"
    const val APP_LINK_HTTPS_HOST = "www.hilgaming.online"
    const val APP_LINK_ALT_HOST = "hilgaming.online"
    const val APP_LINK_PATH_PREFIX = "/app/article/"

    const val APP_INSTALL_URL: String = "https://modsfire.com/Vv2ZNI3fLvpwW8J"

    private val SAFE_ARTICLE_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")

    fun isSafeArticleId(id: String?): Boolean =
        !id.isNullOrBlank() && SAFE_ARTICLE_ID_REGEX.matches(id)

    fun buildShareUrl(article: Article): String {
        val safeId = if (isSafeArticleId(article.id)) article.id else article.id.filter {
            it.isLetterOrDigit() || it == '_' || it == '-'
        }.take(128)
        val base = "https://$APP_LINK_VERIFIED_HOST$APP_LINK_PATH_PREFIX${Uri.encode(safeId)}"
        val validSourceUrl = sanitizeHilGamingArticleUrl(article.sourcePath)
        return if (validSourceUrl != null) {
            "$base?url=${Uri.encode(validSourceUrl)}"
        } else {
            base
        }
    }

    fun buildShareMessage(context: Context, article: Article): String {
        val appLink = buildShareUrl(article)
        val openLine = context.getString(R.string.share_open_in_app, appLink)
        val installLine = context.getString(R.string.share_download_first, APP_INSTALL_URL)
        return "${article.title}\n\n$openLine\n\n$installLine"
    }

    fun parseIncomingIntent(intent: Intent?): IncomingDeepLink? {
        if (intent == null) return null

        val extraId = intent.getStringExtra(NotificationHelper.EXTRA_ARTICLE_ID)?.trim()
        if (isSafeArticleId(extraId)) {
            return IncomingDeepLink(articleId = extraId)
        }

        if (intent.action != Intent.ACTION_VIEW) return null
        val uri = intent.data ?: return null
        return parseDeepLinkUri(uri)
    }

    fun parseDeepLinkUri(uri: Uri): IncomingDeepLink? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val safeFallback = sanitizeHilGamingArticleUrl(uri.getQueryParameter("url"))

        return when {
            scheme == APP_LINK_SCHEME && host == APP_LINK_CUSTOM_HOST -> {
                val pathId = uri.pathSegments.firstOrNull()?.trim()
                val queryId = uri.getQueryParameter("id")?.trim()
                val resolvedId = listOfNotNull(pathId, queryId).firstOrNull { isSafeArticleId(it) }
                if (resolvedId == null && safeFallback == null) return null
                IncomingDeepLink(articleId = resolvedId, fallbackUrl = safeFallback)
            }
            scheme == "https" && host == APP_LINK_VERIFIED_HOST -> {
                val path = uri.path.orEmpty()
                if (!path.startsWith(APP_LINK_PATH_PREFIX)) return null
                val candidateId = path.removePrefix(APP_LINK_PATH_PREFIX)
                    .substringBefore('/')
                    .trim()
                val queryId = uri.getQueryParameter("id")?.trim()
                val safeId = listOfNotNull(candidateId, queryId).firstOrNull { isSafeArticleId(it) }
                if (safeId == null && safeFallback == null) return null
                IncomingDeepLink(articleId = safeId, fallbackUrl = safeFallback)
            }
            scheme == "https" && (host == APP_LINK_HTTPS_HOST || host == APP_LINK_ALT_HOST) -> {
                val path = uri.path.orEmpty()
                if (path.startsWith(APP_LINK_PATH_PREFIX)) {
                    val candidateId = path.removePrefix(APP_LINK_PATH_PREFIX)
                        .substringBefore('/')
                        .trim()
                    val safeId = candidateId.takeIf { isSafeArticleId(it) }
                    if (safeId == null && safeFallback == null) return null
                    IncomingDeepLink(articleId = safeId, fallbackUrl = safeFallback)
                } else {
                    val articleUrl = sanitizeHilGamingArticleUrl(uri.toString()) ?: return null
                    IncomingDeepLink(articleId = null, fallbackUrl = articleUrl)
                }
            }
            else -> null
        }
    }

    private fun sanitizeHilGamingArticleUrl(rawUrl: String?): String? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        val normalizedHttps = BloggerArticleParser.normalizeSafeHttpsUrl(trimmed) ?: return null
        val parsed = runCatching { Uri.parse(normalizedHttps) }.getOrNull() ?: return null
        val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
        if (host != APP_LINK_HTTPS_HOST && host != APP_LINK_ALT_HOST) return null
        val path = parsed.path.orEmpty()
        if (path.isBlank() || path == "/" || path.startsWith("/p/", ignoreCase = true)) return null
        if (!path.endsWith(".html", ignoreCase = true)) return null
        return normalizedHttps
    }
}
