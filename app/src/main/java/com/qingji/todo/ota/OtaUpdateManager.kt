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

    private val jsDelivrMirrors = listOf(
        "cdn.jsdelivr.net",
        "fastly.jsdelivr.net",
        "testingcf.jsdelivr.net"
    )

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
     * 检查 OTA 升级（极速优先 + 多源容灾）：
     * 1. 优先直连 GitHub Pages（零延迟、免阻塞等待 data.jsdelivr.com，约 1 秒返回结果）；
     * 2. 仅当 GitHub Pages 不可达时，再按需触发 jsDelivr 实时标签 API 与多 CDN 镜像择优。
     */
    suspend fun checkForUpdate(feedUrl: String): Result<OtaReleaseInfo?> = withContext(Dispatchers.IO) {
        val ownerRepo = extractGithubOwnerRepo(feedUrl)
        val pagesUrl = ownerRepo?.let { (owner, repo) ->
            "https://$owner.github.io/$repo/version.json?t=${System.currentTimeMillis()}"
        }

        // 先尝试极速权威源 GitHub Pages，成功则直接秒返，不浪费时间查备用节点
        if (pagesUrl != null) {
            var pagesConn: HttpURLConnection? = null
            try {
                pagesConn = openWithRedirects(pagesUrl, accept = "application/json", connectTimeoutMs = 5_000)
                if (pagesConn.responseCode in 200..299) {
                    val raw = pagesConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        .trimStart('\uFEFF')
                        .trim()
                    val parsed = parseManifest(JSONObject(raw))
                    if (parsed != null) {
                        val isNewer = parsed.versionCode > BuildConfig.VERSION_CODE ||
                            compareSemver(parsed.versionName, BuildConfig.VERSION_NAME) > 0
                        return@withContext Result.success(if (isNewer) parsed else null)
                    }
                }
            } catch (_: Exception) {
                // 静默回退到下方 jsDelivr / GitHub 多节点容灾
            } finally {
                pagesConn?.disconnect()
            }
        }

        val dynamicUrls = resolveRealtimeTagFeedUrls(feedUrl)
        val candidates = (dynamicUrls + buildCandidateFeedUrls(feedUrl))
            .filterNot { it == pagesUrl }
            .distinct()
        if (candidates.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("请先填写 OTA 更新源地址"))
        }

        var lastError: Exception? = null
        var anySucceeded = false
        var bestUpdate: OtaReleaseInfo? = null

        for (candidate in candidates) {
            var conn: HttpURLConnection? = null
            try {
                conn = openWithRedirects(candidate, accept = "application/vnd.github+json, application/json", connectTimeoutMs = 6_000)
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = IllegalStateException("节点返回 HTTP $code")
                    continue
                }
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    .trimStart('\uFEFF')
                    .trim()
                val json = JSONObject(raw)
                val parsed = parseManifest(json)
                if (parsed == null) {
                    lastError = IllegalStateException("更新清单缺少安装包地址")
                    continue
                }
                anySucceeded = true

                val isNewerThanLocal = if (parsed.isFromGitHub) {
                    compareSemver(parsed.versionName, BuildConfig.VERSION_NAME) > 0
                } else {
                    parsed.versionCode > BuildConfig.VERSION_CODE ||
                        compareSemver(parsed.versionName, BuildConfig.VERSION_NAME) > 0
                }

                if (isNewerThanLocal) {
                    val prev = bestUpdate
                    if (prev == null ||
                        parsed.versionCode > prev.versionCode ||
                        compareSemver(parsed.versionName, prev.versionName) > 0
                    ) {
                        bestUpdate = parsed
                    }
                    // 来自零缓存 GitHub Pages 或不可变标签的新版可直接返回，秒速弹窗
                    if (candidate.contains(".github.io/", ignoreCase = true) ||
                        candidate.contains("@ota-v", ignoreCase = true)
                    ) {
                        return@withContext Result.success(bestUpdate)
                    }
                } else if (candidate.contains(".github.io/", ignoreCase = true)) {
                    // GitHub Pages 是实时权威源，若它已确认已是最新版，直接结束无需再等慢节点
                    return@withContext Result.success(null)
                }
            } catch (e: Exception) {
                lastError = e
            } finally {
                conn?.disconnect()
            }
        }

        if (bestUpdate != null) {
            Result.success(bestUpdate)
        } else if (anySucceeded) {
            Result.success(null)
        } else {
            Result.failure(lastError ?: IllegalStateException("无法连接更新服务器，请检查网络连接"))
        }
    }

    internal fun extractGithubOwnerRepo(raw: String): Pair<String, String>? {
        val trimmed = raw.trim().trimEnd('/')
        val pages = Regex("^https?://([^./]+)\\.github\\.io/([^/?#]+)(?:/.*)?$").find(trimmed)
        if (pages != null) {
            return pages.groupValues[1] to pages.groupValues[2]
        }
        val jsdGh = Regex("^https?://[^/]*jsdelivr\\.net/gh/([^/]+)/([^/@]+)(?:@[^/]*)?/.*$").find(trimmed)
        if (jsdGh != null) {
            return jsdGh.groupValues[1] to jsdGh.groupValues[2]
        }
        val ghRepo = Regex("^https?://github\\.com/([^/]+)/([^/]+)(?:/.*)?$").find(trimmed)
        if (ghRepo != null) {
            return ghRepo.groupValues[1] to ghRepo.groupValues[2].removeSuffix(".git")
        }
        return null
    }

    internal fun pickLatestOtaTag(versions: List<String>): String? {
        return versions
            .filter { it.startsWith("ota-v", ignoreCase = true) }
            .maxWithOrNull { a, b ->
                compareSemver(a.removePrefix("ota-"), b.removePrefix("ota-"))
            }
    }

    private fun resolveRealtimeTagFeedUrls(feedUrl: String): List<String> {
        val (owner, repo) = extractGithubOwnerRepo(feedUrl) ?: return emptyList()
        var conn: HttpURLConnection? = null
        return try {
            val apiUrl = "https://data.jsdelivr.com/v1/package/gh/$owner/$repo"
            conn = openWithRedirects(apiUrl, accept = "application/json", connectTimeoutMs = 6_000)
            if (conn.responseCode !in 200..299) return emptyList()
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                .trimStart('\uFEFF')
                .trim()
            val json = JSONObject(raw)
            val versionsArr = json.optJSONArray("versions") ?: return emptyList()
            val versions = buildList {
                for (i in 0 until versionsArr.length()) {
                    val v = versionsArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
            val latestTag = pickLatestOtaTag(versions) ?: return emptyList()
            jsDelivrMirrors.map { host ->
                "https://$host/gh/$owner/$repo@$latestTag/version.json"
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildCandidateFeedUrls(raw: String): List<String> {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return emptyList()

        // 1. 如果是 GitHub 仓库地址（https://github.com/owner/repo...），优先走国内可直连的 jsDelivr CDN，最后回退 GitHub API
        val ghRepoMatch = Regex("^https?://github\\.com/([^/]+)/([^/]+)(?:/.*)?$").find(trimmed)
        if (ghRepoMatch != null) {
            val owner = ghRepoMatch.groupValues[1]
            val repo = ghRepoMatch.groupValues[2].removeSuffix(".git")
            return buildList {
                jsDelivrMirrors.forEach { host ->
                    add("https://$host/gh/$owner/$repo@ota/version.json")
                }
                add("https://api.github.com/repos/$owner/$repo/releases/latest")
            }
        }

        // 2. 如果是 jsDelivr 链接，自动扩展为全部 3 个 CDN 容灾节点
        val jsdMatch = Regex("^https?://[^/]*jsdelivr\\.net(/.*)$").find(trimmed)
        if (jsdMatch != null) {
            val path = jsdMatch.groupValues[1]
            return buildList {
                add(trimmed)
                jsDelivrMirrors.forEach { host ->
                    val mirrorUrl = "https://$host$path"
                    if (mirrorUrl !in this) add(mirrorUrl)
                }
            }
        }

        return listOf(trimmed)
    }

    private fun buildCandidateDownloadUrls(apkUrl: String): List<String> {
        val trimmed = apkUrl.trim()
        // 1. 如果是 GitHub Pages 直链（实测 ~1MB/s，比 jsDelivr 快 10 倍），优先直下，同时自动挂载 jsDelivr 容灾镜像
        val pagesMatch = Regex("^https?://([^./]+)\\.github\\.io/([^/]+)/([^/?#]+\\.apk)(?:\\?.*)?$").find(trimmed)
        if (pagesMatch != null) {
            val owner = pagesMatch.groupValues[1]
            val repo = pagesMatch.groupValues[2]
            val fileName = pagesMatch.groupValues[3]
            val verTag = Regex("-v([0-9]+\\.[0-9]+\\.[0-9]+)\\.apk$").find(fileName)?.groupValues?.get(1)
            return buildList {
                add(trimmed)
                if (verTag != null) {
                    add("https://testingcf.jsdelivr.net/gh/$owner/$repo@ota-v$verTag/$fileName")
                    add("https://cdn.jsdelivr.net/gh/$owner/$repo@ota-v$verTag/$fileName")
                }
            }
        }
        // 2. 如果是 jsDelivr 链接，优先提升到 GitHub Pages 10 倍速源，再回退 jsDelivr 节点
        val jsdMatch = Regex("^https?://[^/]*jsdelivr\\.net(/gh/([^/]+)/([^/@]+)(?:@[^/]*)?/([^/?#]+\\.apk))$").find(trimmed)
        if (jsdMatch != null) {
            val path = jsdMatch.groupValues[1]
            val owner = jsdMatch.groupValues[2]
            val repo = jsdMatch.groupValues[3]
            val fileName = jsdMatch.groupValues[4]
            return buildList {
                add("https://$owner.github.io/$repo/$fileName")
                add("https://testingcf.jsdelivr.net$path")
                add(trimmed)
                jsDelivrMirrors.forEach { host ->
                    val mirrorUrl = "https://$host$path"
                    if (mirrorUrl !in this) add(mirrorUrl)
                }
            }
        }
        return listOf(trimmed)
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

    private fun openWithRedirects(
        startUrl: String,
        accept: String = "*/*",
        connectTimeoutMs: Int = 12_000,
        maxHops: Int = 6
    ): HttpURLConnection {
        var currentUrl = startUrl
        for (hop in 0 until maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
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

        val downloadCandidates = buildCandidateDownloadUrls(info.apkUrl)
        var lastError: Exception? = null

        for (candidateUrl in downloadCandidates) {
            var conn: HttpURLConnection? = null
            try {
                conn = openWithRedirects(candidateUrl, connectTimeoutMs = 10_000)
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = IllegalStateException("下载安装包失败（HTTP $code）")
                    continue
                }

                val total = conn.contentLengthLong
                val digest = if (info.sha256.isNotBlank()) MessageDigest.getInstance("SHA-256") else null
                var downloaded = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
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

                return@withContext Result.success(targetFile)
            } catch (e: Exception) {
                targetFile.delete()
                lastError = e
            } finally {
                conn?.disconnect()
            }
        }

        Result.failure(lastError ?: IllegalStateException("所有加速节点均下载失败，请稍后重试"))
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
