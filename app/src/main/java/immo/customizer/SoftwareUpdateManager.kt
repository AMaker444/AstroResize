package immo.customizer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal data class ReleaseUpdateInfo(
    val tagName: String,
    val title: String,
    val versionLabel: String,
    val publishedDate: String,
    val changelogLines: List<String>,
    val rawNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
    val isNewer: Boolean,
)

internal sealed interface UpdateCheckStatus {
    data object Idle : UpdateCheckStatus
    data object Checking : UpdateCheckStatus
    data class UpToDate(val latest: ReleaseUpdateInfo?) : UpdateCheckStatus
    data class Available(val release: ReleaseUpdateInfo) : UpdateCheckStatus
    data class Error(val message: String) : UpdateCheckStatus
}

internal sealed interface UpdateDownloadStatus {
    data object Idle : UpdateDownloadStatus
    data class Downloading(val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : UpdateDownloadStatus
    data class Ready(val apkFile: File, val tagName: String) : UpdateDownloadStatus
    data class Failed(val message: String) : UpdateDownloadStatus
}

internal data class SoftwareUpdateState(
    val checkStatus: UpdateCheckStatus = UpdateCheckStatus.Idle,
    val downloadStatus: UpdateDownloadStatus = UpdateDownloadStatus.Idle,
    val dismissedHomeTag: String? = null,
    val lastCheckedMs: Long = 0L,
) {
    val availableUpdate: ReleaseUpdateInfo?
        get() = (checkStatus as? UpdateCheckStatus.Available)?.release

    val showHomeBanner: Boolean
        get() {
            val rel = availableUpdate ?: return false
            return dismissedHomeTag != rel.tagName
        }
}

internal object SoftwareUpdateManager {
    private const val REPO = "AMaker444/AstroResize"
    private const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val API_LIST = "https://api.github.com/repos/$REPO/releases?per_page=8"
    const val RELEASES_WEB_URL = "https://github.com/$REPO/releases"
    private const val PREFS_NAME = "astroresize_ui_prefs"
    private const val KEY_DISMISSED_TAG = "dismissed_update_tag"
    private const val AUTO_CHECK_COOLDOWN_MS = 15L * 60L * 1000L

    private val _state = MutableStateFlow(SoftwareUpdateState())
    val state: StateFlow<SoftwareUpdateState> = _state.asStateFlow()

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadDismissedTag(context: Context) {
        val tag = prefs(context).getString(KEY_DISMISSED_TAG, null)
        if (_state.value.dismissedHomeTag != tag) {
            _state.value = _state.value.copy(dismissedHomeTag = tag)
        }
    }

    fun dismissHomeBanner(context: Context, tagName: String) {
        prefs(context).edit().putString(KEY_DISMISSED_TAG, tagName).apply()
        _state.value = _state.value.copy(dismissedHomeTag = tagName)
    }

    suspend fun checkSilentlyIfNeeded(context: Context, installedVersion: String) {
        loadDismissedTag(context)
        val cur = _state.value
        val now = System.currentTimeMillis()
        if (cur.checkStatus is UpdateCheckStatus.Checking) return
        if (cur.lastCheckedMs > 0L && now - cur.lastCheckedMs < AUTO_CHECK_COOLDOWN_MS) return
        checkForUpdates(context, installedVersion, silent = true)
    }

    suspend fun checkForUpdates(
        context: Context,
        installedVersion: String,
        silent: Boolean = false,
    ) {
        loadDismissedTag(context)
        if (!silent) {
            _state.value = _state.value.copy(checkStatus = UpdateCheckStatus.Checking)
        }
        val result = withContext(Dispatchers.IO) {
            runCatching { fetchLatestRelease(installedVersion) }
        }
        val now = System.currentTimeMillis()
        result.fold(
            onSuccess = { release ->
                val nextStatus = when {
                    release == null -> UpdateCheckStatus.UpToDate(null)
                    release.isNewer -> UpdateCheckStatus.Available(release)
                    else -> UpdateCheckStatus.UpToDate(release)
                }
                var dlStatus = _state.value.downloadStatus
                if (release != null && release.isNewer) {
                    val cachedApk = cachedApkFile(context, release.tagName)
                    if (cachedApk.isFile && cachedApk.length() > 100_000L
                        && (release.apkSizeBytes <= 0L || cachedApk.length() == release.apkSizeBytes)
                    ) {
                        dlStatus = UpdateDownloadStatus.Ready(cachedApk, release.tagName)
                    }
                }
                _state.value = _state.value.copy(
                    checkStatus = nextStatus,
                    downloadStatus = dlStatus,
                    lastCheckedMs = now,
                )
            },
            onFailure = { err ->
                if (!silent) {
                    _state.value = _state.value.copy(
                        checkStatus = UpdateCheckStatus.Error(err.message ?: "Network error"),
                    )
                }
            },
        )
    }

    suspend fun downloadUpdate(context: Context, release: ReleaseUpdateInfo): File? {
        val url = release.apkDownloadUrl ?: return null
        if (_state.value.downloadStatus is UpdateDownloadStatus.Downloading) return null

        val targetFile = cachedApkFile(context, release.tagName)
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        _state.value = _state.value.copy(
            downloadStatus = UpdateDownloadStatus.Downloading(0f, 0L, release.apkSizeBytes),
        )

        val result = withContext(Dispatchers.IO) {
            runCatching {
                targetFile.parentFile?.mkdirs()
                targetFile.parentFile?.listFiles()?.forEach { old ->
                    if (old.name != targetFile.name && old.name != tempFile.name) old.delete()
                }
                val conn = openBinaryDownloadConnection(url)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("HTTP $code")
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
                    var downloaded = 0L
                    var lastReportMs = 0L
                    conn.inputStream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastReportMs >= 90L || (total > 0L && downloaded >= total)) {
                                    lastReportMs = now
                                    val prog = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                    _state.value = _state.value.copy(
                                        downloadStatus = UpdateDownloadStatus.Downloading(prog, downloaded, total),
                                    )
                                }
                            }
                        }
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!tempFile.renameTo(targetFile)) {
                        tempFile.copyTo(targetFile, overwrite = true)
                        tempFile.delete()
                    }
                    targetFile
                } finally {
                    conn.disconnect()
                }
            }
        }

        return result.fold(
            onSuccess = { file ->
                _state.value = _state.value.copy(
                    downloadStatus = UpdateDownloadStatus.Ready(file, release.tagName),
                )
                file
            },
            onFailure = { err ->
                tempFile.delete()
                _state.value = _state.value.copy(
                    downloadStatus = UpdateDownloadStatus.Failed(err.message ?: "Download failed"),
                )
                null
            },
        )
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        if (!apkFile.isFile) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            return runCatching {
                val settingsIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(settingsIntent)
                false
            }.getOrDefault(false)
        }
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.bugreport", apkFile)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun cachedApkFile(context: Context, tagName: String): File {
        val safeTag = tagName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(File(context.cacheDir, "updates"), "AstroResize-$safeTag.apk")
    }

    private fun openConnection(urlStr: String): HttpURLConnection {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 12_000
        conn.readTimeout = 20_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "AstroResize-Updater")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        return conn
    }

    private fun openBinaryDownloadConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 8) {
            val conn = URL(currentUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 35_000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "AstroResize-Updater")
            conn.setRequestProperty("Accept", "*/*")
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_TEMP
                || code == HttpURLConnection.HTTP_MOVED_PERM
                || code == HttpURLConnection.HTTP_SEE_OTHER
                || code == 307 || code == 308
            ) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Empty redirect")
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
            } else {
                return conn
            }
        }
        error("Too many redirects")
    }

    private fun fetchLatestRelease(installedVersion: String): ReleaseUpdateInfo? {
        val obj = fetchNewestReleaseWithApk() ?: fetchJsonObjectOrNull(API_LATEST) ?: fetchFirstNonDraftFromList() ?: return null
        val tag = obj.optString("tag_name").trim().ifEmpty { return null }
        val title = obj.optString("name").trim().ifEmpty { tag }
        val rawBody = obj.optString("body").trim()
        val publishedRaw = obj.optString("published_at").trim()
        val publishedDate = if (publishedRaw.length >= 10) publishedRaw.substring(0, 10) else ""
        val htmlUrl = obj.optString("html_url").trim().ifEmpty { RELEASES_WEB_URL }

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val dl = asset.optString("browser_download_url")
                    if (dl.isNotBlank()) {
                        if (apkUrl == null || !name.contains("debug", ignoreCase = true)) {
                            apkUrl = dl
                            apkName = name
                            apkSize = asset.optLong("size", 0L)
                            if (!name.contains("debug", ignoreCase = true)) break
                        }
                    }
                }
            }
        }

        val versionLabel = extractDisplayVersion(tag, title)
        val newer = isRemoteNewer(installedVersion, tag, title)
        val lines = parseChangelogBullets(rawBody)

        return ReleaseUpdateInfo(
            tagName = tag,
            title = title,
            versionLabel = versionLabel,
            publishedDate = publishedDate,
            changelogLines = lines,
            rawNotes = rawBody,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkName = apkName,
            apkSizeBytes = apkSize,
            isNewer = newer,
        )
    }

    private fun fetchJsonObjectOrNull(url: String): JSONObject? {
        val conn = openConnection(url)
        return try {
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().readText()
                JSONObject(body).takeIf { !it.optBoolean("draft", false) }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchNewestReleaseWithApk(): JSONObject? {
        val conn = openConnection(API_LIST)
        return try {
            if (conn.responseCode !in 200..299) return null
            val arr = JSONArray(conn.inputStream.bufferedReader().readText())
            var best: JSONObject? = null
            var bestTag = ""
            var bestTitle = ""
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optBoolean("draft", false)) continue
                val tag = item.optString("tag_name").trim()
                val title = item.optString("name").trim()
                if (best == null || isRemoteNewer(bestTag.ifEmpty { bestTitle }, tag, title)) {
                    best = item
                    bestTag = tag
                    bestTitle = title
                }
            }
            best
        } catch (_: Throwable) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchFirstNonDraftFromList(): JSONObject? {
        val conn = openConnection(API_LIST)
        return try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode}")
            val arr = JSONArray(conn.inputStream.bufferedReader().readText())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (!item.optBoolean("draft", false)) return item
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun extractDisplayVersion(tag: String, title: String): String {
        val vMatch = Regex("(?i)\\bv(\\d+(?:\\.\\d+)*)").find("$tag $title")
        if (vMatch != null) return "v${vMatch.groupValues[1]}"
        return if (tag.startsWith("v", ignoreCase = true)) tag else "v$tag"
    }

    private fun extractAstroMajorVersion(versionStr: String): List<Int> {
        val tagged = Regex("(?i)(?:^|[-_\\s])v(\\d+(?:\\.\\d+)*)").find(versionStr)?.groupValues?.get(1)
        val raw = tagged ?: Regex("(\\d+(?:\\.\\d+)*)").find(versionStr)?.groupValues?.get(1) ?: return emptyList()
        return raw.split(".").mapNotNull { it.toIntOrNull() }
    }

    internal fun isRemoteNewer(installed: String, remoteTag: String, remoteTitle: String): Boolean {
        val localNums = extractAstroMajorVersion(installed)
        val remoteNums = extractAstroMajorVersion(remoteTag).ifEmpty { extractAstroMajorVersion(remoteTitle) }
        if (localNums.isEmpty() || remoteNums.isEmpty()) {
            return remoteTag.isNotBlank() && !installed.contains(remoteTag, ignoreCase = true)
        }
        val maxLen = maxOf(localNums.size, remoteNums.size)
        for (i in 0 until maxLen) {
            val l = localNums.getOrElse(i) { 0 }
            val r = remoteNums.getOrElse(i) { 0 }
            if (r != l) return r > l
        }
        return false
    }

    private fun parseChangelogBullets(markdown: String): List<String> {
        if (markdown.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        markdown.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("<!--") || trimmed.startsWith("```")) return@forEach
            val cleaned = trimmed
                .removePrefix("- ")
                .removePrefix("* ")
                .removePrefix("• ")
                .replace(Regex("^#+\\s*"), "")
                .replace("**", "")
                .replace("`", "")
                .trim()
            if (cleaned.length >= 4 && !cleaned.startsWith("AstroResize ", ignoreCase = true)) {
                out.add(cleaned)
            }
        }
        return out.take(18)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
