package com.qingji.todo.ota

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.qingji.todo.BuildConfig
import com.qingji.todo.R
import com.qingji.todo.data.AppPreferences
import com.qingji.todo.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class OtaReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val sha256: String = "",
    val forceUpdate: Boolean = false,
    val isFromGitHub: Boolean = false
)

sealed interface OtaUiState {
    data object Idle : OtaUiState
    data object Checking : OtaUiState
    data class UpToDate(val currentVersion: String) : OtaUiState
    data class Available(val info: OtaReleaseInfo) : OtaUiState
    data class Downloading(
        val info: OtaReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : OtaUiState
    data class ReadyToInstall(val info: OtaReleaseInfo, val apkFile: File) : OtaUiState
    data class Error(val message: String) : OtaUiState
}

object OtaUpdateManager {

    const val CHANNEL_ID = "qingji_ota_updates"
    const val EXTRA_OPEN_OTA_UPDATE = "extra_open_ota_update"
    private const val OTA_NOTIF_ID = 9050

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "应用新版本 OTA 推送",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "发现轻记待办新版本时推送升级提醒"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * 检查 OTA 升级：兼容自定义 version.json 与 GitHub Releases API 两种格式
     */
    suspend fun checkForUpdate(feedUrl: String): Result<OtaReleaseInfo?> = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeFeedUrl(feedUrl)
        if (cleanUrl.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("请先填写 GitHub Releases 地址（或 version.json 地址）"))
        }

        var conn: HttpURLConnection? = null
        try {
            conn = openWithRedirects(cleanUrl, accept = "application/vnd.github+json, application/json")
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("更新服务器返回 HTTP $code，请确认仓库为公开且已发布 Release"))
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(raw)
            val parsed = parseManifest(json)
                ?: return@withContext Result.failure(IllegalStateException("未在最新 Release 中找到 .apk 安装包，请检查附件上传"))

            val hasUpdate = if (parsed.isFromGitHub) {
                compareSemver(parsed.versionName, BuildConfig.VERSION_NAME) > 0
            } else {
                parsed.versionCode > BuildConfig.VERSION_CODE ||
                    compareSemver(parsed.versionName, BuildConfig.VERSION_NAME) > 0
            }

            if (hasUpdate) Result.success(parsed) else Result.success(null)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 容错支持用户直接粘贴 GitHub 仓库主页（如 https://github.com/user/repo），自动转换为 Releases API 地址
     */
    fun normalizeFeedUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val ghRepoMatch = Regex("^https?://github\\.com/([^/]+)/([^/]+)(?:/releases.*)?$").find(trimmed)
        if (ghRepoMatch != null) {
            val owner = ghRepoMatch.groupValues[1]
            val repo = ghRepoMatch.groupValues[2].removeSuffix(".git")
            return "https://api.github.com/repos/$owner/$repo/releases/latest"
        }
        return trimmed
    }

    private fun parseManifest(json: JSONObject): OtaReleaseInfo? {
        if (json.has("apkUrl")) {
            val apkUrl = json.optString("apkUrl").trim()
            if (apkUrl.isEmpty()) return null
            val versionName = json.optString("versionName", "1.0.0").trim()
            val versionCode = json.optInt("versionCode", parseVersionCodeFromName(versionName))
            val notes = json.optString("releaseNotes", "优化体验并修复已知问题").trim()
            val sha256 = json.optString("sha256", "").trim()
            val force = json.optBoolean("forceUpdate", false)
            return OtaReleaseInfo(
                versionCode = versionCode,
                versionName = versionName,
                releaseNotes = notes,
                apkUrl = apkUrl,
                sha256 = sha256,
                forceUpdate = force,
                isFromGitHub = false
            )
        }

        if (json.has("tag_name") && json.has("assets")) {
            val tag = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            val assets = json.optJSONArray("assets") ?: return null
            var apkUrl = ""
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val url = asset.optString("browser_download_url").trim()
                if (url.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = url
                    break
                }
            }
            if (apkUrl.isEmpty()) return null
            val notes = json.optString("body", "").trim().ifBlank { "发现新版本 v$tag，点击立即下载升级" }
            return OtaReleaseInfo(
                versionCode = parseVersionCodeFromName(tag),
                versionName = tag,
                releaseNotes = notes,
                apkUrl = apkUrl,
                isFromGitHub = true
            )
        }

        return null
    }

    internal fun compareSemver(remote: String, local: String): Int {
        val cleanRemote = remote.substringBefore("-").removePrefix("v").removePrefix("V")
        val cleanLocal = local.substringBefore("-").removePrefix("v").removePrefix("V")
        val rParts = cleanRemote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val lParts = cleanLocal.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val len = maxOf(rParts.size, lParts.size)
        for (i in 0 until len) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    private fun parseVersionCodeFromName(versionName: String): Int {
        val clean = versionName.substringBefore("-").removePrefix("v").removePrefix("V")
        val parts = clean.split(".").mapNotNull { it.filter(Char::isDigit).toIntOrNull() }
        if (parts.isEmpty()) return BuildConfig.VERSION_CODE
        val major = parts.getOrElse(0) { 0 }
        val minor = parts.getOrElse(1) { 0 }
        val patch = parts.getOrElse(2) { 0 }
        return major * 10000 + minor * 100 + patch
    }

    /**
     * 手动跟随多层 301/302/307/308 重定向（适配 GitHub Releases 下载跳转到 objects.githubusercontent.com）
     */
    private fun openWithRedirects(
        startUrl: String,
        accept: String = "*/*",
        maxHops: Int = 6
    ): HttpURLConnection {
        var currentUrl = startUrl
        for (hop in 0 until maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "QingJiTodo/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (next.isNullOrBlank()) return conn
                currentUrl = URL(URL(currentUrl), next).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("重定向次数过多，请检查下载链接")
    }

    suspend fun downloadApk(
        context: Context,
        info: OtaReleaseInfo,
        onProgress: (progress: Float, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val otaDir = File(context.cacheDir, "ota").apply { mkdirs() }
        otaDir.listFiles()?.forEach { it.delete() }
        val targetFile = File(otaDir, "qingji-v${info.versionName}.apk")

        var conn: HttpURLConnection? = null
        try {
            conn = openWithRedirects(info.apkUrl)
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("下载安装包失败（HTTP $code）"))
            }

            val total = conn.contentLengthLong
            val digest = if (info.sha256.isNotBlank()) MessageDigest.getInstance("SHA-256") else null
            var downloaded = 0L

            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var read: Int
                    var lastEmit = 0L
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        digest?.update(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L || (total > 0 && downloaded >= total)) {
                            lastEmit = now
                            val fraction = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            onProgress(fraction, downloaded, total)
                        }
                    }
                    output.flush()
                }
            }

            if (digest != null) {
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(info.sha256, ignoreCase = true)) {
                    targetFile.delete()
                    return@withContext Result.failure(IllegalStateException("安装包 SHA-256 校验未通过，已拦截安装"))
                }
            }

            Result.success(targetFile)
        } catch (e: Exception) {
            targetFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Boolean {
        return try {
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
            true
        } catch (_: Exception) {
            false
        }
    }

    fun pushUpdateNotification(context: Context, info: OtaReleaseInfo, forcePush: Boolean = false) {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        if (!forcePush && AppPreferences.getLastNotifiedOtaVersion(appContext) >= info.versionCode) {
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = PendingIntent.getActivity(
            appContext,
            OTA_NOTIF_ID,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_OTA_UPDATE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_todo)
            .setContentTitle("轻记待办发现新版本 v${info.versionName}")
            .setContentText(info.releaseNotes.lineSequence().firstOrNull().orEmpty().ifBlank { "点击立即下载并升级" })
            .setStyle(NotificationCompat.BigTextStyle().bigText(info.releaseNotes))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(OTA_NOTIF_ID, notification)
            if (!forcePush) {
                AppPreferences.setLastNotifiedOtaVersion(appContext, info.versionCode)
            }
        } catch (_: SecurityException) {
        }
    }
}
