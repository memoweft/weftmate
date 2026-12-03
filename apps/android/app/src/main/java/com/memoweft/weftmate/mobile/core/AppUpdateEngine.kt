package com.memoweft.weftmate.mobile.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppUpdateManifest(
    val channel: String,
    val versionCode: Int,
    val versionName: String,
    val buildId: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val notes: String,
    val publishedAt: String,
)

internal fun parseAppUpdateManifest(rawJson: String): AppUpdateManifest? {
    val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
    val apkUrl = obj.optString("apkUrl").trim()
    val versionCode = obj.optInt("versionCode", 0)
    val versionName = obj.optString("versionName").trim()
    if (apkUrl.isEmpty() || versionCode <= 0 || versionName.isEmpty()) return null
    return AppUpdateManifest(
        channel = obj.optString("channel", "preview").trim().ifEmpty { "preview" },
        versionCode = versionCode,
        versionName = versionName,
        buildId = obj.optString("buildId", "").trim(),
        apkUrl = apkUrl,
        sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
        sha256 = obj.optString("sha256", "").trim().lowercase(),
        notes = obj.optString("notes", "").trim(),
        publishedAt = obj.optString("publishedAt", "").trim(),
    )
}

internal fun isRemoteUpdateNewer(
    currentVersionCode: Int,
    currentBuildId: String,
    remote: AppUpdateManifest,
): Boolean {
    if (remote.versionCode > currentVersionCode) return true
    if (remote.versionCode == currentVersionCode &&
        remote.buildId.isNotBlank() &&
        currentBuildId.isNotBlank() &&
        remote.buildId != currentBuildId
    ) {
        return true
    }
    return false
}

class AppUpdateEngine(
    private val context: Context,
) {
    private val updateDir: File
        get() = File(context.cacheDir, "updates")

    suspend fun fetchLatestManifest(feedUrl: String): AppUpdateManifest? = withContext(Dispatchers.IO) {
        val cleanUrl = feedUrl.trim()
        if (cleanUrl.isEmpty()) return@withContext null
        val sep = if (cleanUrl.contains("?")) "&" else "?"
        val bustUrl = "${cleanUrl}${sep}t=${System.currentTimeMillis()}"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(bustUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "WeftMate-Android-Updater")
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseAppUpdateManifest(body)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadUpdateApk(
        manifest: AppUpdateManifest,
        isCancelled: () -> Boolean,
        onProgress: (Float, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        updateDir.mkdirs()
        // Remove stale cached APKs from previous versions
        updateDir.listFiles()?.forEach { old ->
            if (!old.name.contains("-${manifest.versionCode}-${manifest.buildId.ifBlank { "x" }}")) {
                old.delete()
            }
        }
        val safeBuild = manifest.buildId.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "latest" }
        val targetFile = File(updateDir, "weftmate-update-${manifest.versionCode}-$safeBuild.apk")
        val partFile = File(updateDir, "${targetFile.name}.part")

        // Reuse already downloaded & checksum-verified file
        if (targetFile.isFile && targetFile.length() > 1_000_000L && verifySha256(targetFile, manifest.sha256)) {
            onProgress(1f, "安装包已就绪")
            return@withContext targetFile
        }

        partFile.delete()
        var conn: HttpURLConnection? = null
        try {
            var currentUrl = manifest.apkUrl
            var redirects = 0
            while (true) {
                if (isCancelled()) throw IllegalStateException("已取消下载")
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "WeftMate-Android-Updater")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw IllegalStateException("下载跳转无效（HTTP $code）")
                    c.disconnect()
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    if (redirects > 6) throw IllegalStateException("下载跳转次数过多")
                    continue
                }
                if (code !in 200..299) {
                    c.disconnect()
                    throw IllegalStateException("下载失败（HTTP $code）")
                }
                conn = c
                break
            }

            val totalBytes = conn!!.contentLengthLong.takeIf { it > 0L } ?: manifest.sizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastUiUpdate = 0L
            val buf = ByteArray(64 * 1024)

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        if (isCancelled()) {
                            throw IllegalStateException("已取消下载")
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (now - lastUiUpdate >= 120L) {
                            lastUiUpdate = now
                            val frac = if (totalBytes > 0L) (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f) else 0f
                            val dlMb = String.format("%.1f", downloaded / (1024.0 * 1024.0))
                            val label = if (totalBytes > 0L) {
                                val totMb = String.format("%.1f", totalBytes / (1024.0 * 1024.0))
                                "正在高速下载更新… $dlMb / $totMb MB (${(frac * 100).toInt()}%)"
                            } else {
                                "正在高速下载更新… $dlMb MB"
                            }
                            onProgress(frac, label)
                        }
                    }
                    output.flush()
                }
            }

            if (isCancelled()) throw IllegalStateException("已取消下载")
            onProgress(0.99f, "正在校验安装包完整性…")
            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            if (manifest.sha256.isNotBlank() && !actualSha.equals(manifest.sha256, ignoreCase = true)) {
                partFile.delete()
                throw IllegalStateException("安装包校验不匹配，请重试下载")
            }

            targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            onProgress(1f, "下载完成，准备安装")
            targetFile
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            conn?.disconnect()
        }
    }

    fun launchApkInstaller(apkFile: File): Boolean {
        if (!apkFile.isFile) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return false
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.native-files",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
        return true
    }

    private fun verifySha256(file: File, expectedSha256: String): Boolean {
        if (expectedSha256.isBlank()) return true
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(64 * 1024)
            file.inputStream().use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            actual.equals(expectedSha256, ignoreCase = true)
        }.getOrDefault(false)
    }
}
