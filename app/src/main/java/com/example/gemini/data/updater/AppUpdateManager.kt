package com.example.gemini.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.gemini.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private const val TAG = "AppUpdateManager"
private const val DEFAULT_VERSION_URL = "https://raw.githubusercontent.com/Davinci198/antigem-0/master/version.json"
private const val UPDATE_PREFS = "app_update_prefs"
private const val KEY_BETA_UPDATES_ON_AT = "beta_updates_on_at"

/**
 * The update channel (Settings > About > Updates), persisted in SharedPreferences.
 *
 * Beta is stored as the version code it was turned on at, so it lasts only until the next stable
 * release is installed: that release has a different code and the switch reads as off. A beta build
 * ([BuildConfig.IS_BETA], set by build.gradle.kts from the newer "beta" block of version.json) always
 * has it on and cannot turn it off.
 */
object BetaUpdates {
    fun isEnabled(context: Context): Boolean =
        BuildConfig.IS_BETA || prefs(context).getInt(KEY_BETA_UPDATES_ON_AT, -1) == BuildConfig.VERSION_CODE

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().apply {
            if (enabled) putInt(KEY_BETA_UPDATES_ON_AT, BuildConfig.VERSION_CODE) else remove(KEY_BETA_UPDATES_ON_AT)
        }.apply()
    }

    /** A beta APK stays on the beta channel; only a stable install can switch back. */
    fun isLocked(): Boolean = BuildConfig.IS_BETA

    private fun prefs(context: Context) = context.getSharedPreferences(UPDATE_PREFS, Context.MODE_PRIVATE)
}

private data class RemoteRelease(val code: Int, val name: String, val changelog: List<String>)

private fun changelogOf(json: JSONObject): List<String> = when (val raw = json.opt("changelog")) {
    is org.json.JSONArray -> (0 until raw.length()).map { raw.optString(it) }
    is String -> listOf(raw)
    else -> listOf("General improvements and bug fixes.")
}

/**
 * The release this install follows. Without the beta channel it is the top level only, so a stable
 * install never sees a beta. With it, the "beta" block wins when its version_code is higher: each
 * next beta, and once a stable release passes it, the stable one (which turns the channel off).
 */
private fun releaseFor(context: Context, json: JSONObject): RemoteRelease {
    val stable = RemoteRelease(
        code = json.optInt("version_code", 0),
        name = json.optString("version_name", "1.0.0"),
        changelog = changelogOf(json)
    )
    if (!BetaUpdates.isEnabled(context)) return stable
    val beta = json.optJSONObject("beta") ?: return stable
    val betaCode = beta.optInt("version_code", 0)
    val betaName = beta.optString("version_name", "")
    val betaNameOk = Regex("""\d+\.\d+\.\d+-beta\.[1-9]\d*""").matches(betaName)
    return if (betaCode > stable.code && betaNameOk) {
        RemoteRelease(betaCode, betaName, changelogOf(beta))
    } else {
        stable
    }
}

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val currentVersionCode: Int,
    val currentVersionName: String,
    val packageName: String,
    val downloadUrl: String,
    val changelog: List<String>,
    val isCritical: Boolean = false
)

sealed class DownloadState {
    object Idle : DownloadState()
    data class Downloading(val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : DownloadState()
    data class Completed(val file: File) : DownloadState()
    data class Error(val message: String) : DownloadState()
}

class AppUpdateManager(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()


    /**
     * Checks if a new version is available by fetching centralized version.json from GitHub.
     */
    suspend fun checkForUpdates(
        versionJsonUrl: String = DEFAULT_VERSION_URL,
        forceCheck: Boolean = false
    ): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(versionJsonUrl)
                .header("User-Agent", "antiGem-Updater/${BuildConfig.VERSION_NAME}")
                .header("Cache-Control", "no-cache")
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                val errorMsg = when (response.code) {
                    404 -> "version.json not found on GitHub repository (HTTP 404). Please ensure version.json is pushed to the repository."
                    403 -> "GitHub rate limit exceeded or access forbidden (HTTP 403)."
                    else -> "Failed to fetch version info: HTTP ${response.code} (${response.message})"
                }
                return@withContext Result.failure(Exception(errorMsg))
            }

            val rawJson = response.body?.string() ?: return@withContext Result.failure(Exception("Empty version response from server"))

            val json = JSONObject(rawJson)
            val release = releaseFor(context, json)
            val remoteVersionCode = release.code
            val remoteVersionName = release.name
            val minSupportedCode = json.optInt("min_supported_version_code", 0)
            val changelog = release.changelog
            val isCritical = json.optBoolean("is_critical", false) || (BuildConfig.VERSION_CODE < minSupportedCode)

            // Auto-generate package-specific download URL based on remote version name and flavor
            val currentPkg = context.packageName
            val isSharedUser = try {
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                !pkgInfo.sharedUserId.isNullOrEmpty()
            } catch (_: Exception) {
                BuildConfig.IS_SHARED_USER_ID
            }

            val flavorType = when {
                currentPkg == "com.termux" && isSharedUser -> "termux-shared"
                currentPkg == "com.termux" -> "termux"
                else -> "standard"
            }
            val downloadUrl = "https://github.com/Davinci198/antigem-0/releases/download/v$remoteVersionName/antiGem-$flavorType-v$remoteVersionName-release.apk"

            // Compare against the version this build was compiled from, not the installability floor:
            // a branch APK takes the release's code so it can be installed over it, and comparing the
            // two would tell that build it is already current while its code is older.
            if (remoteVersionCode > BuildConfig.SOURCE_VERSION_CODE && downloadUrl.isNotBlank()) {
                // Verify that the APK asset is actually published and downloadable on GitHub
                val probeRequest = Request.Builder()
                    .url(downloadUrl)
                    .head()
                    .header("User-Agent", "antiGem-Updater/${BuildConfig.VERSION_NAME}")
                    .build()

                val isAvailable = try {
                    httpClient.newCall(probeRequest).execute().use { probeResponse ->
                        probeResponse.isSuccessful || probeResponse.isRedirect
                    }
                } catch (_: Exception) {
                    false
                }

                if (!isAvailable) {
                    // Release is not yet fully published or APK is still building on CI
                    return@withContext Result.success(null)
                }

                Result.success(
                    AppUpdateInfo(
                        versionCode = remoteVersionCode,
                        versionName = remoteVersionName,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME,
                        packageName = currentPkg,
                        downloadUrl = downloadUrl,
                        changelog = changelog,
                        isCritical = isCritical
                    )
                )
            } else {
                Result.success(null)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to check for updates: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Downloads the APK file to cache directory with live progress updates.
     */
    suspend fun downloadApk(
        downloadUrl: String,
        onProgress: (Float, Long, Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "antiGem-Updater/${BuildConfig.VERSION_NAME}")
                .build()

            val response = httpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("Download failed: HTTP ${response.code}"))
            }

            val body = response.body ?: return@withContext Result.failure(Exception("Empty download body"))
            val totalBytes = body.contentLength()

            val targetDir = context.externalCacheDir ?: context.cacheDir
            val targetFile = File(targetDir, "antiGem_update_${System.currentTimeMillis()}.apk")

            body.byteStream().use { input ->
                targetFile.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var bytesRead: Int
                    var downloadedBytes = 0L

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val progress = if (totalBytes > 0) {
                            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        withContext(Dispatchers.Main) {
                            onProgress(progress, downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            Result.success(targetFile)
        } catch (e: Exception) {
            Log.e(TAG, "Download APK error: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Launches the system Package Installer using FileProvider.
     */
    fun installApk(apkFile: File): Boolean {
        return try {
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            // Android 8.0+ Unknown sources permission check
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val manageIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(manageIntent)
                    return false
                }
            }

            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch package installer: ${e.message}", e)
            false
        }
    }
}
