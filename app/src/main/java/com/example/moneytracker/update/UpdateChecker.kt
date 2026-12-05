// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.moneytracker.BuildConfig

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.zip.ZipFile

data class UpdateInfo(
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val publishedAt: String
)

object UpdateChecker {
    private const val REPO = "gret521x-coder/MoneyTracker"
    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/$REPO/releases/latest"

    suspend fun checkForUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MoneyTracker-Android")
            connectTimeout = 15_000
            readTimeout = 15_000
        }

        try {
            if (connection.responseCode !in 200..299) return@withContext null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().removePrefix("v")
            if (tag.isBlank() || !isNewer(tag, BuildConfig.VERSION_NAME)) return@withContext null

            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
            if (apkUrl.isNullOrBlank()) return@withContext null

            UpdateInfo(
                versionName = tag,
                apkUrl = apkUrl,
                releaseNotes = json.optString("body").trim(),
                publishedAt = json.optString("published_at").trim()
            )
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    /** APK cache path for a version, shared by download + reuse checks. */
    fun apkFileFor(context: Context, versionName: String): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "MoneyTracker-$versionName.apk")
    }

    /** True only for a complete, installable APK (zip opens + manifest present). */
    fun isValidApk(file: File): Boolean {
        if (!file.exists() || file.length() < 1_000_000L) return false
        return runCatching {
            ZipFile(file).use { zip ->
                zip.getEntry("AndroidManifest.xml") != null
            }
        }.getOrDefault(false)
    }

    /** Returns the already-downloaded APK for this version, if it is valid. */
    fun cachedApk(context: Context, versionName: String): File? {
        val file = apkFileFor(context, versionName)
        if (!isValidApk(file)) {
            // Purge stale partials (timed-out / killed mid-download) so they
            // can never reach the installer — or block the Retry button.
            if (file.exists()) runCatching { file.delete() }
            runCatching { File(file.parent, file.name + ".part").delete() }
            return null
        }
        return file
    }

    private const val PREFS = "silent_update"

    /** True once the installer was auto-opened for this version. */
    fun wasInstallPrompted(context: Context, versionName: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("install_prompted_$versionName", false)

    fun markInstallPrompted(context: Context, versionName: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("install_prompted_$versionName", true)
            .apply()
    }

    suspend fun downloadApk(
        context: Context,
        update: UpdateInfo,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val file = apkFileFor(context, update.versionName)
        val tmp = File(file.parent, file.name + ".part")
        runCatching { tmp.delete() }
        val connection = (URL(update.apkUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MoneyTracker-Android")
            connectTimeout = 30_000
            readTimeout = 60_000
        }

        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Download failed: HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            try {
                connection.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            } catch (e: SocketTimeoutException) {
                throw IllegalStateException("Download timed out — tap Retry on better Wi-Fi.")
            }
            onProgress(1f)
            // Never present a partial file: size check + real-APK check first.
            val expected = connection.contentLengthLong
            if (expected > 0 && tmp.length() != expected) {
                throw IllegalStateException("Download incomplete — tap Retry.")
            }
            if (!isValidApk(tmp)) {
                throw IllegalStateException("Downloaded file is corrupt — tap Retry.")
            }
            runCatching { file.delete() }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                runCatching { tmp.delete() }
            }
            file
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            throw e
        } finally {
            connection.disconnect()
        }
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private fun isNewer(remote: String, current: String): Boolean {
        val remoteParts = remote.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val currentParts = current.split('.', '-', '_').mapNotNull { it.toIntOrNull() }
        val size = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until size) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }
}
