package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.navigation.AppLinkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val apkUrl: String,
    val fallbackUrl: String,
    val sha256: String?,
    val releaseNotes: List<String>,
) {
    val browserFallbackUrl: String
        get() = fallbackUrl.ifBlank { apkUrl }.ifBlank { AppLinkHelper.APP_INSTALL_URL }
}

sealed interface UpdateCheckResult {
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

sealed interface ApkDownloadResult {
    data class Ready(val apkFile: File) : ApkDownloadResult
    data class FallbackToBrowser(val reason: String) : ApkDownloadResult
    data class Failed(val message: String) : ApkDownloadResult
}

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class Available(val info: AppUpdateInfo) : AppUpdateUiState
    data class Downloading(
        val info: AppUpdateInfo,
        val progress: Float?,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateUiState
    data class NeedsPermission(
        val info: AppUpdateInfo,
        val apkFile: File,
    ) : AppUpdateUiState
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkFile: File,
    ) : AppUpdateUiState
    data class FallbackBrowser(
        val info: AppUpdateInfo,
        val reason: String,
    ) : AppUpdateUiState
    data class Error(
        val info: AppUpdateInfo,
        val message: String,
    ) : AppUpdateUiState
}

/**
 * Checks Firebase Hosting `/version.json` for newer GamingVault APKs, downloads direct
 * HTTPS `.apk` binaries into private cache with optional SHA-256 verification, and launches
 * the native Android package installer via FileProvider. Falls back gracefully to the browser
 * when the configured URL is an HTML download page (such as ModsFire).
 */
class AppUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val updatesDir: File
        get() = File(appContext.cacheDir, "updates").apply { mkdirs() }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun cleanupOldApks() {
        runCatching {
            updatesDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(UPDATE_MANIFEST_URL)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext UpdateCheckResult.Failed("HTTP ${response.code}")
                }
                val rawBody = response.body?.string().orEmpty()
                if (rawBody.isBlank()) {
                    return@withContext UpdateCheckResult.Failed("Empty version manifest")
                }
                val info = parseManifest(rawBody)
                    ?: return@withContext UpdateCheckResult.Failed("Invalid version manifest")

                if (info.latestVersionCode > BuildConfig.VERSION_CODE) {
                    UpdateCheckResult.Available(info)
                } else {
                    UpdateCheckResult.UpToDate
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Update check failed: ${e.message}")
            UpdateCheckResult.Failed(e.message ?: "Network error")
        }
    }

    suspend fun downloadApk(
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        val targetUrl = info.apkUrl.trim()
        if (!isSafeHttpsUrl(targetUrl)) {
            return@withContext ApkDownloadResult.FallbackToBrowser("Non-HTTPS download link")
        }
        if (isKnownHtmlHost(targetUrl)) {
            return@withContext ApkDownloadResult.FallbackToBrowser("Hosted on web download page")
        }

        cleanupOldApks()
        val partFile = File(updatesDir, "gamingvault-${info.latestVersionCode}.apk.part")
        val finalFile = File(updatesDir, "gamingvault-${info.latestVersionCode}.apk")

        try {
            val request = Request.Builder()
                .url(targetUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext ApkDownloadResult.FallbackToBrowser("Server returned HTTP ${response.code}")
                }
                val body = response.body
                    ?: return@withContext ApkDownloadResult.Failed("Empty download response")

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html") ||
                    contentType.contains("application/xhtml") ||
                    contentType.contains("text/plain")
                ) {
                    return@withContext ApkDownloadResult.FallbackToBrowser("Link returned a web page")
                }

                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var headerChecked = false
                var lastEmitMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break

                            if (!headerChecked) {
                                if (read < 4 ||
                                    buffer[0] != 0x50.toByte() ||
                                    buffer[1] != 0x4B.toByte() ||
                                    buffer[2] != 0x03.toByte() ||
                                    buffer[3] != 0x04.toByte()
                                ) {
                                    partFile.delete()
                                    return@withContext ApkDownloadResult.FallbackToBrowser("Link is not a direct APK file")
                                }
                                headerChecked = true
                            }

                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L || (totalBytes > 0 && downloaded >= totalBytes)) {
                                lastEmitMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (!headerChecked || downloaded <= 0L) {
                    partFile.delete()
                    return@withContext ApkDownloadResult.Failed("Downloaded file is empty")
                }

                val expectedSha = info.sha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                if (expectedSha != null) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != expectedSha) {
                        partFile.delete()
                        return@withContext ApkDownloadResult.Failed("Checksum verification failed")
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(downloaded, if (totalBytes > 0) totalBytes else downloaded)
                ApkDownloadResult.Ready(finalFile)
            }
        } catch (e: CancellationException) {
            partFile.delete()
            finalFile.delete()
            throw e
        } catch (e: Exception) {
            partFile.delete()
            finalFile.delete()
            Log.w(TAG, "APK download failed: ${e.message}")
            ApkDownloadResult.Failed(e.message ?: "Download failed")
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()

    fun createUnknownSourcesSettingsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        )

    fun launchInstaller(apkFile: File): Boolean {
        if (!apkFile.exists()) return false
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.onFailure {
            Log.w(TAG, "Could not launch APK installer", it)
        }.getOrDefault(false)
    }

    private fun parseManifest(rawJson: String): AppUpdateInfo? = runCatching {
        val obj = JSONObject(rawJson)
        val versionCode = obj.optInt("latestVersionCode", 0)
        val versionName = obj.optString("latestVersionName").trim()
        if (versionCode <= 0 || versionName.isEmpty()) return@runCatching null

        val rawApkUrl = obj.optString("apkUrl").trim()
        val rawFallbackUrl = obj.optString("fallbackUrl").trim()
        val safeApkUrl = rawApkUrl.takeIf { isSafeHttpsUrl(it) }.orEmpty()
        val safeFallbackUrl = rawFallbackUrl.takeIf { isSafeHttpsUrl(it) }
            ?: safeApkUrl.ifBlank { AppLinkHelper.APP_INSTALL_URL }

        val sha = obj.optString("sha256").trim()
            .takeIf { it.matches(Regex("^[a-fA-F0-9]{64}$")) }

        val notes = buildList {
            val arr = obj.optJSONArray("releaseNotes")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val line = arr.optString(i).trim()
                    if (line.isNotEmpty()) add(line)
                }
            }
        }

        AppUpdateInfo(
            latestVersionCode = versionCode,
            latestVersionName = versionName,
            apkUrl = safeApkUrl,
            fallbackUrl = safeFallbackUrl,
            sha256 = sha,
            releaseNotes = notes,
        )
    }.getOrNull()

    private fun isSafeHttpsUrl(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }

    private fun isKnownHtmlHost(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        val path = runCatching { Uri.parse(url).path.orEmpty().lowercase() }.getOrDefault("")
        // ModsFire and MediaFire landing pages serve HTML wrappers rather than direct APK bytes.
        val isLandingPageHost = host.contains("modsfire.com") || host.contains("mediafire.com")
        return isLandingPageHost && !path.endsWith(".apk")
    }

    companion object {
        private const val TAG = "AppUpdateManager"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        const val UPDATE_MANIFEST_URL = "https://gen-lang-client-0543998933.web.app/version.json"
        const val CHECK_INTERVAL_MS = 12 * 60 * 60_000L
    }
}
