package com.orca.music.core.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.gson.Gson
import kotlinx.coroutines.ensureActive
import com.orca.music.R
import com.orca.music.core.utils.OrcaLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ChangelogItem(
    val title: String,
    val description: String? = null
)

internal fun Gson.parseUpdateInfo(json: String): UpdateInfo {
    // Gson may bypass Kotlin constructor defaults for missing or null JSON fields.
    val info = requireNotNull(fromJson(json, UpdateInfo::class.java))
    require(info.versionCode > 0 && !info.versionName.isNullOrBlank() && !info.downloadUrl.isNullOrBlank())
    return info.copy(
        releaseNotes = info.releaseNotes.orEmpty(),
        changelog = info.changelog?.filterNotNull()?.filter { !it.title.isNullOrBlank() }
    )
}

data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val releaseNotes: String? = "",
    val downloadUrl: String,
    val sha256: String? = null,
    val bannerUrl: String? = null,
    val size: String? = null,
    val releaseDate: String? = null,
    val changelog: List<ChangelogItem>? = null,
    val additionalNotes: String? = null
)

private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")

private fun cleanReleaseMarkdownLine(raw: String): String {
    return raw
        .trimStart('#', '>', '-', '*', '•', ' ')
        .let { MARKDOWN_LINK_REGEX.replace(it, "$1") }
        .replace("**", "")
        .replace("__", "")
        .replace("`", "")
        .trim()
}

fun parseReleaseNotesToChangelog(notes: String?): List<ChangelogItem> {
    if (notes.isNullOrBlank()) return emptyList()
    val lines = notes.lines()
        .map { it.trim() }
        .filter { line ->
            line.isNotEmpty() &&
                !line.all { ch -> ch == '-' || ch == '*' || ch == '_' } &&
                !line.startsWith("SHA256SUMS", ignoreCase = true)
        }
    val items = mutableListOf<ChangelogItem>()

    var currentTitle: String? = null
    val currentDesc = StringBuilder()

    fun flush() {
        if (currentTitle != null) {
            items.add(ChangelogItem(currentTitle!!, currentDesc.toString().trim().ifEmpty { null }))
            currentDesc.clear()
            currentTitle = null
        }
    }

    for (line in lines) {
        if (line.startsWith("#")) {
            flush()
            val cleaned = cleanReleaseMarkdownLine(line)
            if (cleaned.isNotEmpty()) {
                currentTitle = cleaned
            }
        } else {
            val isBullet = line.startsWith("•") || line.startsWith("-") || line.startsWith("* ")
            val cleaned = cleanReleaseMarkdownLine(line)
            if (cleaned.isEmpty()) continue
            val colonIdx = cleaned.indexOf(": ")
            if (colonIdx > 0 && colonIdx < 48 && (isBullet || currentTitle == null)) {
                flush()
                val titlePart = cleaned.substring(0, colonIdx).trim()
                val descPart = cleaned.substring(colonIdx + 2).trim()
                items.add(ChangelogItem(titlePart, descPart.ifEmpty { null }))
            } else if (isBullet) {
                flush()
                currentTitle = cleaned
            } else if (currentTitle != null) {
                if (currentDesc.isNotEmpty()) currentDesc.append(" ")
                currentDesc.append(cleaned)
            } else {
                items.add(ChangelogItem(cleaned, null))
            }
        }
    }
    flush()
    return items
}

sealed class UpdateState {
    object Idle : UpdateState()
    data class UpdateAvailable(val info: UpdateInfo) : UpdateState()
    data class Downloading(val progress: Float) : UpdateState() // 0.0 to 1.0
    data class Downloaded(val info: UpdateInfo, val file: File) : UpdateState()
    data class Error(val message: String) : UpdateState()
}

sealed class CheckResult {
    object UpToDate : CheckResult()
    data class UpdateFound(val info: UpdateInfo) : CheckResult()
    data class Error(val message: String) : CheckResult()
}

@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    val bannerManager: UpdateBannerManager
) {
    companion object {
        private const val PREFS_NAME = "orca_updater_prefs"
        private const val KEY_CACHED_UPDATE_INFO = "cached_update_info_json"
        private const val KEY_DOWNLOADED_APK_VERSION_CODE = "downloaded_apk_version_code"
        private const val KEY_DOWNLOADED_APK_VERSION_NAME = "downloaded_apk_version_name"
        private const val KEY_DOWNLOADED_APK_SHA256 = "downloaded_apk_sha256"
        private const val KEY_AUTO_CHECK_ENABLED = "auto_check_updates_enabled"
        private const val KEY_LAST_AUTO_CHECK_MS = "last_auto_check_ms"
        private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
        private const val GITHUB_LATEST_RELEASE_API = "https://api.github.com/repos/hexcrest/ORCA-Music/releases/latest"

        fun compareSemVer(remoteVersion: String, currentVersion: String): Int {
            fun parts(v: String): List<Int> =
                v.trim().removePrefix("v").removePrefix("V")
                    .substringBefore('-')
                    .substringBefore('+')
                    .split('.')
                    .map { it.toIntOrNull() ?: 0 }
            val a = parts(remoteVersion)
            val b = parts(currentVersion)
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val av = a.getOrElse(i) { 0 }
                val bv = b.getOrElse(i) { 0 }
                if (av != bv) return av.compareTo(bv)
            }
            return 0
        }
    }

    private val gson = Gson()
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    @Volatile
    private var hostActivityRef: java.lang.ref.WeakReference<android.app.Activity>? = null
    @Volatile
    private var pendingInstallAfterPermission: Boolean = false

    fun attachHostActivity(activity: android.app.Activity) {
        hostActivityRef = java.lang.ref.WeakReference(activity)
        if (pendingInstallAfterPermission) {
            pendingInstallAfterPermission = false
            val ready = _updateState.value as? UpdateState.Downloaded ?: return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
                installApk(ready.file)
            }
        }
    }

    fun detachHostActivity(activity: android.app.Activity) {
        if (hostActivityRef?.get() === activity) {
            hostActivityRef = null
        }
    }

    private val _autoCheckEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true))
    val autoCheckEnabledFlow: StateFlow<Boolean> = _autoCheckEnabled.asStateFlow()

    var autoCheckEnabled: Boolean
        get() = _autoCheckEnabled.value
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CHECK_ENABLED, value).apply()
            _autoCheckEnabled.value = value
        }

    private val _startupPopupDismissed = MutableStateFlow(false)
    val startupPopupDismissedFlow: StateFlow<Boolean> = _startupPopupDismissed.asStateFlow()

    fun dismissStartupPopup() {
        _startupPopupDismissed.value = true
    }

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _latestInfo = MutableStateFlow<UpdateInfo?>(null)
    val latestInfo: StateFlow<UpdateInfo?> = _latestInfo.asStateFlow()

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    fun getDownloadedApkFile(): File {
        // Internal storage: other apps must not be able to swap the APK after it is verified.
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(updatesDir, "update.apk")
    }

    fun isDownloadedApkReady(targetVersionCode: Int, expectedSha: String? = null): Boolean {
        val apkFile = getDownloadedApkFile()
        if (!apkFile.exists() || apkFile.length() <= 0) return false
        val recordedCode = prefs.getInt(KEY_DOWNLOADED_APK_VERSION_CODE, -1)
        if (recordedCode != targetVersionCode) return false
        val requiredSha = UpdateVerification.normalizeSha256(expectedSha) ?: return false
        val actualSha = sha256OfFile(apkFile) ?: return false
        if (actualSha != requiredSha) {
            apkFile.delete()
            return false
        }
        return true
    }

    fun cleanupInstalledApk(currentVersionCode: Int) {
        try {
            // Older versions staged the APK in external cache.
            context.externalCacheDir?.let { File(it, "update.apk").delete() }
            val apkFile = getDownloadedApkFile()
            val downloadedCode = prefs.getInt(KEY_DOWNLOADED_APK_VERSION_CODE, -1)
            val downloadedName = prefs.getString(KEY_DOWNLOADED_APK_VERSION_NAME, null)
            val cachedName = runCatching {
                prefs.getString(KEY_CACHED_UPDATE_INFO, null)?.takeIf { it.isNotBlank() }?.let {
                    gson.parseUpdateInfo(it).versionName
                }
            }.getOrNull()
            val currentName = com.orca.music.BuildConfig.VERSION_NAME

            var alreadyInstalled = downloadedCode != -1 && currentVersionCode >= downloadedCode
            if (!alreadyInstalled && !downloadedName.isNullOrBlank()) {
                alreadyInstalled = compareSemVer(downloadedName, currentName) <= 0
            }
            if (!alreadyInstalled && !cachedName.isNullOrBlank() && downloadedCode != -1) {
                alreadyInstalled = compareSemVer(cachedName, currentName) <= 0
            }
            if (!alreadyInstalled && apkFile.exists() && apkFile.length() > 0) {
                @Suppress("DEPRECATION")
                val archive = runCatching {
                    context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
                }.getOrNull()
                if (archive != null) {
                    val archiveCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(archive)
                    val archiveName = archive.versionName
                    alreadyInstalled = archiveCode <= currentVersionCode.toLong() ||
                        (!archiveName.isNullOrBlank() && compareSemVer(archiveName, currentName) <= 0)
                }
            }

            if (alreadyInstalled) {
                if (apkFile.exists()) {
                    apkFile.delete()
                    OrcaLog.d("UpdateManager", "Cleaned up downloaded update.apk for installed version $currentVersionCode ($currentName)")
                }
                prefs.edit()
                    .remove(KEY_DOWNLOADED_APK_VERSION_CODE)
                    .remove(KEY_DOWNLOADED_APK_VERSION_NAME)
                    .remove(KEY_DOWNLOADED_APK_SHA256)
                    .apply()
            }
        } catch (e: Exception) {
            OrcaLog.w("UpdateManager", "Failed to clean up installed APK: ${e.message}")
        }
    }

    init {
        cleanupInstalledApk(com.orca.music.BuildConfig.VERSION_CODE)
        try {
            val cachedJson = prefs.getString(KEY_CACHED_UPDATE_INFO, null)
            if (!cachedJson.isNullOrBlank()) {
                val parsed = gson.parseUpdateInfo(cachedJson)
                _latestInfo.value = parsed
                val apkFile = getDownloadedApkFile()
                if (compareSemVer(parsed.versionName, com.orca.music.BuildConfig.VERSION_NAME) > 0 &&
                    isDownloadedApkReady(parsed.versionCode, parsed.sha256)
                ) {
                    _updateState.value = UpdateState.Downloaded(parsed, apkFile)
                } else {
                    _updateState.value = UpdateState.Idle
                }
            }
        } catch (_: Exception) {}
    }

    fun resetState() {
        _updateState.value = UpdateState.Idle
    }

    suspend fun checkForUpdates(
        currentVersionCode: Int,
        postNotificationOnFound: Boolean = true,
        forceCheck: Boolean = !postNotificationOnFound,
    ): CheckResult = withContext(Dispatchers.IO) {
        cleanupInstalledApk(currentVersionCode)

        if (!forceCheck) {
            if (!autoCheckEnabled) {
                return@withContext CheckResult.UpToDate
            }
            val now = System.currentTimeMillis()
            val last = prefs.getLong(KEY_LAST_AUTO_CHECK_MS, 0L)
            if (last > 0L && now - last < AUTO_CHECK_INTERVAL_MS) {
                return@withContext CheckResult.UpToDate
            }
        }

        _isChecking.value = true
        try {
            bannerManager.syncBanner()

            val request = Request.Builder()
                .url("$GITHUB_LATEST_RELEASE_API?_t=${System.currentTimeMillis()}")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "ORCA-Music/${com.orca.music.BuildConfig.VERSION_NAME}")
                .cacheControl(okhttp3.CacheControl.Builder().noCache().noStore().build())
                .build()

            val (isSuccess, statusCode, body) = okHttpClient.newCall(request).execute().use { response ->
                Triple(response.isSuccessful, response.code, response.body?.string())
            }

            prefs.edit().putLong(KEY_LAST_AUTO_CHECK_MS, System.currentTimeMillis()).apply()

            if (!isSuccess || body.isNullOrBlank()) {
                _isChecking.value = false
                if (statusCode == 404) {
                    return@withContext CheckResult.UpToDate
                }
                return@withContext CheckResult.Error("Unable to reach GitHub Releases ($statusCode)")
            }

            val updateInfo = parseGitHubReleaseToUpdateInfo(body, currentVersionCode)
                ?: run {
                    _isChecking.value = false
                    return@withContext CheckResult.UpToDate
                }

            _latestInfo.value = updateInfo
            runCatching {
                prefs.edit().putString(KEY_CACHED_UPDATE_INFO, gson.toJson(updateInfo)).apply()
            }

            val currentVersionName = com.orca.music.BuildConfig.VERSION_NAME
            val isNewer = compareSemVer(updateInfo.versionName, currentVersionName) > 0

            if (isNewer) {
                _startupPopupDismissed.value = false
                val apkFile = getDownloadedApkFile()
                if (isDownloadedApkReady(updateInfo.versionCode, updateInfo.sha256)) {
                    _updateState.value = UpdateState.Downloaded(updateInfo, apkFile)
                } else {
                    _updateState.value = UpdateState.UpdateAvailable(updateInfo)
                }
                if (postNotificationOnFound) {
                    showUpdateNotification(updateInfo)
                }
                _isChecking.value = false
                return@withContext CheckResult.UpdateFound(updateInfo)
            } else {
                cleanupInstalledApk(currentVersionCode)
                _updateState.value = UpdateState.Idle
                _isChecking.value = false
                return@withContext CheckResult.UpToDate
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            OrcaLog.w("UpdateManager", "Update check failed: ${OrcaLog.describe(e)}")
            _isChecking.value = false
            return@withContext CheckResult.Error(e.message ?: "Network error")
        }
    }

    private fun parseGitHubReleaseToUpdateInfo(releaseJson: String, currentVersionCode: Int): UpdateInfo? {
        val root = org.json.JSONObject(releaseJson)
        val rawTag = root.optString("tag_name", "").trim()
        if (rawTag.isBlank()) return null
        val versionName = rawTag.removePrefix("v").removePrefix("V").trim()
        val bodyText = root.optString("body", "").trim()
        val publishedAt = root.optString("published_at", "").take(10)

        val assets = root.optJSONArray("assets") ?: org.json.JSONArray()
        var arm64Url: String? = null
        var arm64Name: String? = null
        var arm64Size = 0L
        var universalUrl: String? = null
        var universalName: String? = null
        var universalSize = 0L
        var fallbackApkUrl: String? = null
        var fallbackApkName: String? = null
        var fallbackApkSize = 0L
        var shaSumsUrl: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")
            val sizeBytes = asset.optLong("size", 0L)
            if (name.isBlank() || url.isBlank()) continue
            when {
                name.equals("SHA256SUMS.txt", ignoreCase = true) -> shaSumsUrl = url
                name.endsWith(".apk", ignoreCase = true) -> {
                    when {
                        name.contains("arm64-v8a", ignoreCase = true) -> {
                            arm64Url = url
                            arm64Name = name
                            arm64Size = sizeBytes
                        }
                        name.contains("universal", ignoreCase = true) -> {
                            universalUrl = url
                            universalName = name
                            universalSize = sizeBytes
                        }
                        fallbackApkUrl == null -> {
                            fallbackApkUrl = url
                            fallbackApkName = name
                            fallbackApkSize = sizeBytes
                        }
                    }
                }
            }
        }

        val prefersArm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", ignoreCase = true) }
        val chosenUrl: String
        val chosenName: String
        val chosenSize: Long
        if (prefersArm64) {
            when {
                arm64Url != null && arm64Name != null -> { chosenUrl = arm64Url; chosenName = arm64Name; chosenSize = arm64Size }
                universalUrl != null && universalName != null -> { chosenUrl = universalUrl; chosenName = universalName; chosenSize = universalSize }
                fallbackApkUrl != null && fallbackApkName != null -> { chosenUrl = fallbackApkUrl; chosenName = fallbackApkName; chosenSize = fallbackApkSize }
                else -> return null
            }
        } else {
            when {
                universalUrl != null && universalName != null -> { chosenUrl = universalUrl; chosenName = universalName; chosenSize = universalSize }
                fallbackApkUrl != null && fallbackApkName != null -> { chosenUrl = fallbackApkUrl; chosenName = fallbackApkName; chosenSize = fallbackApkSize }
                arm64Url != null && arm64Name != null -> { chosenUrl = arm64Url; chosenName = arm64Name; chosenSize = arm64Size }
                else -> return null
            }
        }

        val formattedSize = if (chosenSize > 0L) {
            java.util.Locale.ENGLISH.let { "%.1f MB".format(it, chosenSize / (1024.0 * 1024.0)) }
        } else null
        val expectedSha = shaSumsUrl?.let { fetchExpectedSha256(it, chosenName) }
        val normalizedObj = org.json.JSONObject()
            .put("versionCode", computeMonotonicVersionCode(versionName, currentVersionCode))
            .put("versionName", versionName)
            .put("downloadUrl", chosenUrl)
            .put("sha256", expectedSha ?: "")
            .put("releaseNotes", bodyText)
            .put("releaseDate", publishedAt)
        if (formattedSize != null) {
            normalizedObj.put("size", formattedSize)
        }
        return gson.parseUpdateInfo(normalizedObj.toString())
    }

    private fun computeMonotonicVersionCode(versionName: String, currentVersionCode: Int): Int {
        val parts = versionName.substringBefore('-').substringBefore('+').split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
        val encoded = major * 10_000 + minor * 100 + patch
        return maxOf(encoded, currentVersionCode + if (compareSemVer(versionName, com.orca.music.BuildConfig.VERSION_NAME) > 0) 1 else 0)
    }

    private fun fetchExpectedSha256(shaSumsUrl: String, apkFilename: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(shaSumsUrl)
                .header("User-Agent", "ORCA-Music/${com.orca.music.BuildConfig.VERSION_NAME}")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val content = resp.body?.string().orEmpty()
                for (line in content.lineSequence()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val tokens = trimmed.split(Regex("\\s+"), limit = 2)
                    if (tokens.size == 2) {
                        val hash = tokens[0]
                        val file = tokens[1].removePrefix("*").substringAfterLast('/')
                        if (file.equals(apkFilename, ignoreCase = true)) {
                            return@use UpdateVerification.normalizeSha256(hash)
                        }
                    }
                }
                null
            }
        }.getOrNull()
    }

    suspend fun downloadAndInstallUpdate(updateInfo: UpdateInfo) {
        withContext(Dispatchers.IO) {
            try {
                if (!UpdateVerification.isTrustedDownloadUrl(updateInfo.downloadUrl)) {
                    _updateState.value = UpdateState.Error("Update is not from the official release page")
                    return@withContext
                }
                val expectedSha = UpdateVerification.normalizeSha256(updateInfo.sha256)
                if (expectedSha == null) {
                    _updateState.value = UpdateState.Error("Update is missing a valid checksum")
                    return@withContext
                }
                _updateState.value = UpdateState.Downloading(0f)

                val request = Request.Builder().url(updateInfo.downloadUrl).build()
                val apkFile = getDownloadedApkFile()
                val stage = File.createTempFile("orca-update-", ".apk", apkFile.parentFile)
                try {
                    val call = okHttpClient.newCall(request)
                    // The catalog deadline is too short for an APK on slower mobile connections.
                    call.timeout().timeout(10, java.util.concurrent.TimeUnit.MINUTES)
                    call.execute().use { response ->
                        val body = response.body
                        if (response.code != 200 || body == null) {
                            _updateState.value = UpdateState.Error("Failed to start download")
                            return@withContext
                        }
                        val expectedLength = body.contentLength()
                        var copied = 0L
                        var lastPercent = -1
                        FileOutputStream(stage).use { output ->
                            val input = body.byteStream()
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                copied += count
                                if (expectedLength > 0) {
                                    val percent = (100L * copied / expectedLength).toInt()
                                    if (percent != lastPercent) {
                                        _updateState.value = UpdateState.Downloading(percent / 100f)
                                        lastPercent = percent
                                    }
                                }
                            }
                        }
                        check(copied > 0L && (expectedLength < 0L || copied == expectedLength))
                    }
                    if (sha256OfFile(stage) != expectedSha) {
                        _updateState.value = UpdateState.Error("Update file failed integrity verification")
                        return@withContext
                    }
                    // GET_SIGNATURES is used for both packages because GET_SIGNING_CERTIFICATES needs API 28
                    // and is unreliable for archives there. Android's installer still makes the final check.
                    @Suppress("DEPRECATION", "PackageManagerGetSignatures")
                    val archive = context.packageManager.getPackageArchiveInfo(
                        stage.absolutePath,
                        PackageManager.GET_SIGNATURES
                    )
                    check(archive != null && archive.packageName == context.packageName &&
                        androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(archive) >= com.orca.music.BuildConfig.VERSION_CODE.toLong())
                    @Suppress("DEPRECATION", "PackageManagerGetSignatures")
                    val installed = context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.GET_SIGNATURES
                    )
                    if (!UpdateVerification.signersMatch(signerDigests(installed), signerDigests(archive))) {
                        _updateState.value = UpdateState.Error("Update signature does not match the installed app")
                        return@withContext
                    }
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (apkFile.exists()) apkFile.delete()
                    check(stage.renameTo(apkFile))
                } finally {
                    stage.delete()
                }

                // Persist downloaded APK version and SHA for cross-navigation and cross-session persistence
                prefs.edit()
                    .putInt(KEY_DOWNLOADED_APK_VERSION_CODE, updateInfo.versionCode)
                    .putString(KEY_DOWNLOADED_APK_VERSION_NAME, updateInfo.versionName)
                    .putString(KEY_DOWNLOADED_APK_SHA256, expectedSha)
                    .apply()

                _updateState.value = UpdateState.Downloaded(updateInfo, apkFile)
                withContext(Dispatchers.Main) {
                    installApk(apkFile)
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                OrcaLog.w("UpdateManager", "Download failed: ${OrcaLog.describe(e)}")
                _updateState.value = UpdateState.Error("Download failed")
            }
        }
    }

    fun installDownloadedApk() {
        val ready = _updateState.value as? UpdateState.Downloaded ?: return
        installApk(ready.file)
    }

    private fun signerDigests(info: android.content.pm.PackageInfo): Set<String> {
        @Suppress("DEPRECATION")
        val signatures = info.signatures ?: return emptySet()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        return signatures.mapNotNull { signature ->
            signature?.let { digest.digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }
        }.toSet()
    }

    private fun sha256OfFile(file: File): String? {
        return try {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            OrcaLog.w("UpdateManager", "Checksum computation failed: ${OrcaLog.describe(e)}")
            null
        }
    }

    fun installApk(apkFile: File) {
        try {
            if (!apkFile.exists() || apkFile.length() <= 0) {
                OrcaLog.w("UpdateManager", "Cannot install: APK file does not exist or is empty")
                return
            }

            val launchContext = hostActivityRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: context
            val isActivityContext = launchContext is android.app.Activity

            // Android 8.0+ (API 26+) unknown sources install permission check
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                pendingInstallAfterPermission = true
                val manageIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    if (!isActivityContext) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                try {
                    launchContext.startActivity(manageIntent)
                } catch (e: Exception) {
                    try {
                        launchContext.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                            if (!isActivityContext) flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        })
                    } catch (_: Exception) {}
                }
                return
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                flags = if (isActivityContext) {
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                } else {
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
            }
            launchContext.startActivity(intent)
        } catch (e: Exception) {
            OrcaLog.w("UpdateManager", "Installer launch failed: ${OrcaLog.describe(e)}")
            _updateState.value = UpdateState.Error("Installer launch failed: ${e.message}")
        }
    }

    private fun showUpdateNotification(updateInfo: UpdateInfo) {
        val channelId = "ORCA_UPDATES"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "App Updates",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when a new ORCA release is available"
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.createNotificationChannel(channel)
        }

        val intent = Intent(context, com.orca.music.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("open_update", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            2001,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val bodyText = "ORCA V${updateInfo.versionName} is ready to install. Tap to update."
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Update Available")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(updateInfo.releaseNotes.orEmpty().ifBlank { bodyText }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val canPostNotification = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (canPostNotification) {
            try {
                NotificationManagerCompat.from(context).notify(2001, builder.build())
            } catch (e: Exception) {
                OrcaLog.w("UpdateManager", "Notification failed: ${OrcaLog.describe(e)}")
            }
        }
    }
}
