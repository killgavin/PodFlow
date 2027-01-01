package com.podflow.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.podflow.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** A newer Release found on GitHub, ready to download. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
)

/**
 * Minimal self-update for personal sideloading: ask GitHub for the latest
 * Release of this repo, compare its tag (v1.0.<versionCode>) with the running
 * build, download the APK into private storage and hand it to the system
 * installer. No account or token is needed because the repo is public.
 */
class UpdateManager(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Returns the newer release, or null when already up to date. Throws on failure. */
    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/killgavin/PodFlow/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) {
                throw IllegalStateException("GitHub 上還沒有任何 Release")
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("GitHub 回應錯誤（HTTP ${response.code}）")
            }
            val body = response.body?.string()
                ?: throw IllegalStateException("GitHub 回應是空的")
            val json = JSONObject(body)
            val tag = json.optString("tag_name")
            val remoteCode = tag.substringAfterLast('.').toIntOrNull()
                ?: throw IllegalStateException("無法辨識最新版本標籤：$tag")
            if (remoteCode <= BuildConfig.VERSION_CODE) return@withContext null

            val assets = json.optJSONArray("assets")
                ?: throw IllegalStateException("最新 Release 沒有附檔案")
            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
            if (apkUrl.isNullOrBlank()) {
                throw IllegalStateException("最新 Release 沒有 APK 檔案")
            }
            UpdateInfo(
                versionName = tag.removePrefix("v"),
                versionCode = remoteCode,
                apkUrl = apkUrl,
            )
        }
    }

    /** Downloads the APK into app-private storage and returns the file. Throws on failure. */
    suspend fun downloadApk(info: UpdateInfo): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val target = File(dir, "PodFlow-${info.versionName}.apk")
        val request = Request.Builder().url(info.apkUrl).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("下載失敗（HTTP ${response.code}）")
            }
            val body = response.body ?: throw IllegalStateException("下載內容是空的")
            target.outputStream().use { out -> body.byteStream().copyTo(out) }
        }
        if (target.length() == 0L) throw IllegalStateException("下載的檔案是空的")
        target
    }

    /** True when Android will let this app hand an APK to the system installer. */
    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens the system installer for a downloaded APK. */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apk,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Opens the system settings page where installing from this app is allowed. */
    fun installPermissionSettingsIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
