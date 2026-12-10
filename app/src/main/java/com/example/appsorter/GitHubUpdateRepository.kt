package com.example.appsorter

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class LauncherUpdate(
    val versionName: String,
    val downloadUrl: String
)

data class UpdateCheckResult(
    val update: LauncherUpdate?,
    val latestVersion: String?
)

class GitHubUpdateRepository(private val context: Context) {
    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECTION_TIMEOUT_MS
            readTimeout = CONNECTION_TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Aero-Launcher-2")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }

        try {
            when (val responseCode = connection.responseCode) {
                HttpURLConnection.HTTP_NOT_FOUND -> return@withContext UpdateCheckResult(null, null)
                HttpURLConnection.HTTP_OK -> Unit
                else -> throw IOException("GitHub returned HTTP $responseCode")
            }

            val release = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                JSONObject(it.readText())
            }
            val versionName = release.getString("tag_name").removePrefix("v")
            val installedVersion = context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
                .orEmpty()
            if (!isNewerVersion(versionName, installedVersion)) {
                return@withContext UpdateCheckResult(null, versionName)
            }

            val assets = release.getJSONArray("assets")
            val apkAsset = (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name") == APK_ASSET_NAME }
                ?: throw IOException("Latest release does not contain $APK_ASSET_NAME")
            val downloadUrl = apkAsset.getString("browser_download_url")
            val parsedUrl = URL(downloadUrl)
            if (parsedUrl.protocol != "https" || parsedUrl.host != "github.com") {
                throw IOException("Release APK URL is not a trusted GitHub HTTPS URL")
            }

            UpdateCheckResult(LauncherUpdate(versionName, downloadUrl), versionName)
        } catch (error: JSONException) {
            throw IOException("GitHub returned invalid release data", error)
        } finally {
            connection.disconnect()
        }
    }

    suspend fun downloadUpdate(update: LauncherUpdate): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create update download directory")
        }
        val temporaryFile = File(directory, "$APK_ASSET_NAME.download")
        val apkFile = File(directory, APK_ASSET_NAME)
        val connection = (URL(update.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECTION_TIMEOUT_MS
            readTimeout = DOWNLOAD_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Aero-Launcher-2")
        }

        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("APK download failed with HTTP ${connection.responseCode}")
            }
            if (connection.contentLengthLong > MAX_APK_SIZE_BYTES) {
                throw IOException("Update APK exceeds the download size limit")
            }

            var totalBytes = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temporaryFile).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalBytes += read
                        if (totalBytes > MAX_APK_SIZE_BYTES) {
                            throw IOException("Update APK exceeds the download size limit")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }

            if (totalBytes < 2 || !isZipFile(temporaryFile)) {
                throw IOException("Downloaded update is not a valid APK file")
            }
            validatePackageAndVersion(temporaryFile)
            if (apkFile.exists() && !apkFile.delete()) {
                throw IOException("Could not replace the previous update download")
            }
            if (!temporaryFile.renameTo(apkFile)) {
                throw IOException("Could not save the downloaded update")
            }
            apkFile
        } finally {
            temporaryFile.delete()
            connection.disconnect()
        }
    }

    private fun validatePackageAndVersion(apkFile: File) {
        val packageManager = context.packageManager
        val archiveInfo = packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
            ?: throw IOException("Downloaded file is not a readable Android package")
        if (archiveInfo.packageName != context.packageName) {
            throw IOException("Downloaded APK is for a different app")
        }

        val installedInfo = packageManager.getPackageInfo(context.packageName, 0)
        if (PackageInfoCompat.getLongVersionCode(archiveInfo) <=
            PackageInfoCompat.getLongVersionCode(installedInfo)
        ) {
            throw IOException("Downloaded APK is not newer than the installed app")
        }
    }

    private fun isZipFile(file: File): Boolean =
        file.inputStream().use { input -> input.read() == 'P'.code && input.read() == 'K'.code }

    private fun isNewerVersion(latest: String, installed: String): Boolean {
        val latestParts = latest.substringBefore('-').split('.').mapNotNull(String::toIntOrNull)
        val installedParts = installed.substringBefore('-').split('.').mapNotNull(String::toIntOrNull)
        if (latestParts.isEmpty() || installedParts.isEmpty()) return false

        for (index in 0 until maxOf(latestParts.size, installedParts.size)) {
            val latestPart = latestParts.getOrElse(index) { 0 }
            val installedPart = installedParts.getOrElse(index) { 0 }
            if (latestPart != installedPart) return latestPart > installedPart
        }
        return false
    }

    private companion object {
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/Shahudhaan124/Aero-Launcher-2/releases/latest"
        const val APK_ASSET_NAME = "app-release.apk"
        const val CONNECTION_TIMEOUT_MS = 15_000
        const val DOWNLOAD_TIMEOUT_MS = 120_000
        const val MAX_APK_SIZE_BYTES = 200L * 1024L * 1024L
    }
}
