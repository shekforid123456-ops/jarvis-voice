package com.example.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val TAG = "AppUpdateChecker"
private const val CI_TIMESTAMP_BUFFER_MS = 180_000L // 3-minute safety buffer over local APK install time

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val notes: String,
    val fileSizeMb: String?,
    val sourceLabel: String,
    val publishedAtMs: Long = 0L
) {
    val uniqueDismissKey: String
        get() = "$versionCode:$versionName:$publishedAtMs"
}

enum class UpdateEndpointKind {
    GITHUB_RELEASES_ARRAY,
    GITHUB_SINGLE_RELEASE,
    CUSTOM_JSON,
    INVALID
}

data class NormalizedUpdateEndpoint(
    val fetchUrl: String,
    val kind: UpdateEndpointKind,
    val sourceLabel: String,
    val githubOwnerRepo: String? = null
)

sealed class AppUpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : AppUpdateCheckResult()
    data class UpToDate(val currentVersionLabel: String) : AppUpdateCheckResult()
    data class Error(val messageBn: String, val messageEn: String) : AppUpdateCheckResult()
}

object AppUpdateChecker {

    fun getInstalledVersionCode(): Int = BuildConfig.VERSION_CODE

    fun getInstalledVersionName(): String = BuildConfig.VERSION_NAME

    fun getInstalledLastUpdateTimeMs(context: Context): Long {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            pkgInfo.lastUpdateTime
        }.getOrDefault(0L)
    }

    fun normalizeUpdateEndpoint(rawInput: String): NormalizedUpdateEndpoint {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return NormalizedUpdateEndpoint("", UpdateEndpointKind.INVALID, "")
        }

        // Support shorthand "owner/repo"
        val ownerRepoOnly = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$").matchEntire(trimmed)
        if (ownerRepoOnly != null) {
            val owner = ownerRepoOnly.groupValues[1]
            val repo = ownerRepoOnly.groupValues[2].removeSuffix(".git")
            return NormalizedUpdateEndpoint(
                fetchUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=6",
                kind = UpdateEndpointKind.GITHUB_RELEASES_ARRAY,
                sourceLabel = "GitHub ($owner/$repo)",
                githubOwnerRepo = "$owner/$repo"
            )
        }

        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }

        // Direct JSON manifest URL (raw.githubusercontent.com, Firebase Hosting, etc.)
        if (withScheme.contains(".json", ignoreCase = true)) {
            val label = runCatching { URL(withScheme).host ?: "Update Server" }.getOrDefault("Update Server")
            return NormalizedUpdateEndpoint(
                fetchUrl = withScheme,
                kind = UpdateEndpointKind.CUSTOM_JSON,
                sourceLabel = label
            )
        }

        // GitHub API URL already provided
        if (withScheme.startsWith("https://api.github.com/repos/", ignoreCase = true)) {
            val isArray = !withScheme.contains("/releases/latest", true) &&
                !withScheme.contains("/releases/tags/", true)
            val apiMatch = Regex("^https://api\\.github\\.com/repos/([^/]+/[^/]+)/.*$", RegexOption.IGNORE_CASE)
                .matchEntire(withScheme)
            return NormalizedUpdateEndpoint(
                fetchUrl = withScheme,
                kind = if (isArray) UpdateEndpointKind.GITHUB_RELEASES_ARRAY else UpdateEndpointKind.GITHUB_SINGLE_RELEASE,
                sourceLabel = "GitHub Releases",
                githubOwnerRepo = apiMatch?.groupValues?.getOrNull(1)
            )
        }

        // Standard GitHub web URL: https://github.com/owner/repo[/releases...]
        val githubMatch = Regex(
            "^https?://(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:/.*)?$",
            RegexOption.IGNORE_CASE
        ).matchEntire(withScheme)
        if (githubMatch != null) {
            val owner = githubMatch.groupValues[1]
            val repo = githubMatch.groupValues[2].removeSuffix(".git")
            return NormalizedUpdateEndpoint(
                fetchUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=6",
                kind = UpdateEndpointKind.GITHUB_RELEASES_ARRAY,
                sourceLabel = "GitHub ($owner/$repo)",
                githubOwnerRepo = "$owner/$repo"
            )
        }

        // Generic HTTPS JSON endpoint
        val hostLabel = runCatching { URL(withScheme).host }.getOrNull()
        if (hostLabel.isNullOrBlank()) {
            return NormalizedUpdateEndpoint("", UpdateEndpointKind.INVALID, "")
        }
        return NormalizedUpdateEndpoint(
            fetchUrl = withScheme,
            kind = UpdateEndpointKind.CUSTOM_JSON,
            sourceLabel = hostLabel
        )
    }

    suspend fun checkForUpdate(
        rawEndpointUrl: String,
        installedVersionCode: Int = getInstalledVersionCode(),
        installedVersionName: String = getInstalledVersionName(),
        installedTimestampMs: Long
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val endpoint = normalizeUpdateEndpoint(rawEndpointUrl)
        if (endpoint.kind == UpdateEndpointKind.INVALID || endpoint.fetchUrl.isBlank()) {
            return@withContext AppUpdateCheckResult.Error(
                messageBn = "আপডেট লিংকটি সঠিক নয়। আপনার GitHub রেপো লিংক অথবা update.json URL দিন।",
                messageEn = "Invalid update URL. Please enter a GitHub repository or update.json URL."
            )
        }

        val bodyResult = runCatching { fetchUrlText(endpoint.fetchUrl) }
        val responseBody = bodyResult.getOrNull()
        if (responseBody.isNullOrBlank()) {
            val ownerRepo = endpoint.githubOwnerRepo
            if (!ownerRepo.isNullOrBlank()) {
                val webFallback = runCatching {
                    checkGithubWebReleaseFallback(
                        ownerRepo = ownerRepo,
                        installedVersionCode = installedVersionCode,
                        installedVersionName = installedVersionName,
                        installedTimestampMs = installedTimestampMs,
                        sourceLabel = endpoint.sourceLabel
                    )
                }.getOrNull()
                if (webFallback != null) {
                    return@withContext webFallback
                }
            }
            val err = bodyResult.exceptionOrNull()
            Log.w(TAG, "Update check request failed: ${err?.message}")
            return@withContext AppUpdateCheckResult.Error(
                messageBn = "আপডেট সার্ভারের সাথে সংযোগ করা যায়নি। ইন্টারনেট ও লিংক ঠিক আছে কিনা দেখুন।",
                messageEn = "Could not reach the update source. Please check internet connection and URL."
            )
        }

        val parsed: AppUpdateInfo? = runCatching {
            when (endpoint.kind) {
                UpdateEndpointKind.GITHUB_RELEASES_ARRAY -> parseGithubReleasesJson(
                    jsonArrayText = responseBody,
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    installedTimestampMs = installedTimestampMs,
                    sourceLabel = endpoint.sourceLabel
                )
                UpdateEndpointKind.GITHUB_SINGLE_RELEASE -> parseGithubSingleRelease(
                    releaseJson = JSONObject(responseBody),
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    installedTimestampMs = installedTimestampMs,
                    sourceLabel = endpoint.sourceLabel
                )
                UpdateEndpointKind.CUSTOM_JSON -> parseCustomUpdateJson(
                    jsonText = responseBody,
                    installedVersionCode = installedVersionCode,
                    installedVersionName = installedVersionName,
                    installedTimestampMs = installedTimestampMs,
                    sourceLabel = endpoint.sourceLabel
                )
                UpdateEndpointKind.INVALID -> null
            }
        }.onFailure { e ->
            Log.w(TAG, "Failed parsing update response", e)
        }.getOrNull()

        if (parsed != null) {
            AppUpdateCheckResult.UpdateAvailable(parsed)
        } else {
            AppUpdateCheckResult.UpToDate("v$installedVersionName ($installedVersionCode)")
        }
    }

    private fun checkGithubWebReleaseFallback(
        ownerRepo: String,
        installedVersionCode: Int,
        installedVersionName: String,
        installedTimestampMs: Long,
        sourceLabel: String
    ): AppUpdateCheckResult? {
        val tagUrl = "https://github.com/$ownerRepo/releases/tag/latest-apk"
        val assetsUrl = "https://github.com/$ownerRepo/releases/expanded_assets/latest-apk"
        val tagHtml = runCatching { fetchUrlText(tagUrl, acceptHeader = "text/html") }.getOrNull().orEmpty()
        val assetsHtml = runCatching { fetchUrlText(assetsUrl, acceptHeader = "text/html") }.getOrNull().orEmpty()
        if (tagHtml.isBlank() && assetsHtml.isBlank()) return null

        val combined = "$tagHtml\n$assetsHtml"
        val apkHrefMatch = Regex("""href="(/$ownerRepo/releases/download/[^"]+\.apk)"""", RegexOption.IGNORE_CASE)
            .find(combined)
        val downloadUrl = apkHrefMatch?.groupValues?.getOrNull(1)?.let { "https://github.com$it" }
            ?: "https://github.com/$ownerRepo/releases/download/latest-apk/app-debug.apk"

        val remoteCode = extractVersionCodeFromText(combined)
        val remoteVersionName = extractVersionNameFromText(combined)
        val datetimeMatch = Regex("""datetime="([^"]+)"""").find(combined)
        val remoteUpdatedMs = datetimeMatch?.groupValues?.getOrNull(1)?.let { parseIso8601UtcMillis(it) } ?: 0L

        val isNewerByCode = remoteCode > installedVersionCode
        val isNewerBySemver = remoteVersionName.isNotBlank() &&
            compareVersionNames(remoteVersionName, installedVersionName) > 0
        val isNewerByTimestamp = installedTimestampMs > 0L &&
            remoteUpdatedMs > (installedTimestampMs + CI_TIMESTAMP_BUFFER_MS)

        if (!isNewerByCode && !isNewerBySemver && !isNewerByTimestamp) {
            return AppUpdateCheckResult.UpToDate("v$installedVersionName ($installedVersionCode)")
        }

        val displayVersion = remoteVersionName.ifBlank {
            if (remoteCode > 0) "v$remoteCode" else "Latest Release"
        }
        return AppUpdateCheckResult.UpdateAvailable(
            AppUpdateInfo(
                versionCode = maxOf(remoteCode, installedVersionCode),
                versionName = displayVersion,
                downloadUrl = downloadUrl,
                releasePageUrl = tagUrl,
                notes = "",
                fileSizeMb = null,
                sourceLabel = sourceLabel,
                publishedAtMs = remoteUpdatedMs
            )
        )
    }

    private fun fetchUrlText(
        urlStr: String,
        acceptHeader: String = "application/vnd.github+json, application/json"
    ): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_500
            readTimeout = 8_500
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "JarvisVoice-Android/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept", acceptHeader)
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${text.take(180)}")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    fun parseGithubReleasesJson(
        jsonArrayText: String,
        installedVersionCode: Int,
        installedVersionName: String,
        installedTimestampMs: Long,
        sourceLabel: String = "GitHub Releases"
    ): AppUpdateInfo? {
        val trimmed = jsonArrayText.trim()
        if (trimmed.startsWith("{")) {
            return parseGithubSingleRelease(
                releaseJson = JSONObject(trimmed),
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                installedTimestampMs = installedTimestampMs,
                sourceLabel = sourceLabel
            )
        }
        val array = JSONArray(trimmed)
        val candidates = mutableListOf<JSONObject>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (!obj.optBoolean("draft", false)) {
                candidates.add(obj)
            }
        }
        if (candidates.isEmpty()) return null

        // Prefer releases that include a downloadable .apk asset
        val ordered = candidates.sortedByDescending { obj ->
            val assets = obj.optJSONArray("assets")
            var hasApk = false
            if (assets != null) {
                for (j in 0 until assets.length()) {
                    val assetName = assets.optJSONObject(j)?.optString("name").orEmpty()
                    if (assetName.endsWith(".apk", ignoreCase = true)) {
                        hasApk = true
                        break
                    }
                }
            }
            if (hasApk) 1 else 0
        }

        for (release in ordered) {
            val update = parseGithubSingleRelease(
                releaseJson = release,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                installedTimestampMs = installedTimestampMs,
                sourceLabel = sourceLabel
            )
            if (update != null) return update
        }
        return null
    }

    private fun parseGithubSingleRelease(
        releaseJson: JSONObject,
        installedVersionCode: Int,
        installedVersionName: String,
        installedTimestampMs: Long,
        sourceLabel: String
    ): AppUpdateInfo? {
        val tagName = releaseJson.optString("tag_name", "").trim()
        val releaseName = releaseJson.optString("name", "").trim()
        val htmlUrl = releaseJson.optString("html_url", "").trim()
        val notes = releaseJson.optString("body", "").trim()
        val publishedAtIso = releaseJson.optString("published_at", "").trim()

        var apkUrl = ""
        var assetUpdatedIso = ""
        var assetSizeBytes = 0L

        val assets = releaseJson.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val dl = asset.optString("browser_download_url", "").trim()
                if (dl.isNotBlank() && name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = dl
                    assetUpdatedIso = asset.optString("updated_at", "").trim()
                    assetSizeBytes = asset.optLong("size", 0L)
                    break
                }
            }
        }

        val finalDownloadUrl = apkUrl.ifBlank { htmlUrl }
        if (finalDownloadUrl.isBlank()) return null

        val remoteUpdatedMs = maxOf(
            parseIso8601UtcMillis(assetUpdatedIso),
            parseIso8601UtcMillis(publishedAtIso)
        )

        val combinedMetaText = "$tagName\n$releaseName\n$notes"
        val extractedVersionCode = extractVersionCodeFromText(combinedMetaText)
        val extractedVersionName = extractVersionNameFromText(combinedMetaText)
        val cleanTagVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val hasNumericTag = cleanTagVersion.any { it.isDigit() }
        val candidateSemver = when {
            extractedVersionName.isNotBlank() -> extractedVersionName
            hasNumericTag -> cleanTagVersion
            else -> ""
        }
        val displayVersion = when {
            extractedVersionName.isNotBlank() -> "v$extractedVersionName"
            hasNumericTag -> tagName
            remoteUpdatedMs > 0L -> {
                val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                "New Build (${fmt.format(Date(remoteUpdatedMs))})"
            }
            releaseName.isNotBlank() -> releaseName
            else -> "Latest Release"
        }

        val isNewerByCode = extractedVersionCode > installedVersionCode
        val isNewerBySemver = candidateSemver.isNotBlank() &&
            compareVersionNames(candidateSemver, installedVersionName) > 0
        val isNewerByTimestamp = installedTimestampMs > 0L &&
            remoteUpdatedMs > (installedTimestampMs + CI_TIMESTAMP_BUFFER_MS)

        if (!isNewerByCode && !isNewerBySemver && !isNewerByTimestamp) {
            return null
        }

        val sizeLabel = if (assetSizeBytes > 0L) {
            val mb = assetSizeBytes.toDouble() / (1024.0 * 1024.0)
            String.format(Locale.US, "%.1f MB", mb)
        } else null

        return AppUpdateInfo(
            versionCode = maxOf(extractedVersionCode, installedVersionCode),
            versionName = displayVersion,
            downloadUrl = finalDownloadUrl,
            releasePageUrl = htmlUrl.ifBlank { finalDownloadUrl },
            notes = notes,
            fileSizeMb = sizeLabel,
            sourceLabel = sourceLabel,
            publishedAtMs = remoteUpdatedMs
        )
    }

    fun parseCustomUpdateJson(
        jsonText: String,
        installedVersionCode: Int,
        installedVersionName: String,
        installedTimestampMs: Long,
        sourceLabel: String = "Update Server"
    ): AppUpdateInfo? {
        val trimmed = jsonText.trim()
        if (trimmed.startsWith("[")) {
            return parseGithubReleasesJson(
                jsonArrayText = trimmed,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                installedTimestampMs = installedTimestampMs,
                sourceLabel = sourceLabel
            )
        }
        val obj = JSONObject(trimmed)
        if (obj.has("assets") && obj.has("tag_name")) {
            return parseGithubSingleRelease(
                releaseJson = obj,
                installedVersionCode = installedVersionCode,
                installedVersionName = installedVersionName,
                installedTimestampMs = installedTimestampMs,
                sourceLabel = sourceLabel
            )
        }

        val remoteCode = listOf("versionCode", "latestVersionCode", "version_code", "buildNumber")
            .firstNotNullOfOrNull { key ->
                obj.opt(key)?.toString()?.trim()?.toIntOrNull()
            } ?: 0

        val remoteVersionName = listOf("versionName", "latestVersion", "version", "tag_name")
            .firstNotNullOfOrNull { key ->
                obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
            }.orEmpty()

        val downloadUrl = listOf("downloadUrl", "download_url", "apkUrl", "apk_url", "url", "link")
            .firstNotNullOfOrNull { key ->
                obj.optString(key, "").trim().takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            }.orEmpty()

        if (downloadUrl.isBlank()) return null

        val releasePageUrl = listOf("releasePageUrl", "pageUrl", "html_url")
            .firstNotNullOfOrNull { key ->
                obj.optString(key, "").trim().takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
            } ?: downloadUrl

        val notes = listOf("notes", "releaseNotes", "release_notes", "changelog", "message", "body")
            .firstNotNullOfOrNull { key ->
                obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
            }.orEmpty()

        val updatedIso = listOf("updatedAt", "updated_at", "publishedAt", "published_at")
            .firstNotNullOfOrNull { key ->
                obj.optString(key, "").trim().takeIf { it.isNotEmpty() }
            }.orEmpty()
        val remoteUpdatedMs = parseIso8601UtcMillis(updatedIso)

        val isNewerByCode = remoteCode > installedVersionCode
        val isNewerBySemver = remoteVersionName.isNotBlank() &&
            compareVersionNames(remoteVersionName, installedVersionName) > 0
        val isNewerByTimestamp = installedTimestampMs > 0L &&
            remoteUpdatedMs > (installedTimestampMs + CI_TIMESTAMP_BUFFER_MS)

        if (!isNewerByCode && !isNewerBySemver && !isNewerByTimestamp) {
            return null
        }

        val sizeLabel = obj.optString("size", "").trim().takeIf { it.isNotEmpty() }
        val displayVersion = remoteVersionName.ifBlank {
            if (remoteCode > 0) "v$remoteCode" else "New Update"
        }

        return AppUpdateInfo(
            versionCode = maxOf(remoteCode, installedVersionCode),
            versionName = displayVersion,
            downloadUrl = downloadUrl,
            releasePageUrl = releasePageUrl,
            notes = notes,
            fileSizeMb = sizeLabel,
            sourceLabel = sourceLabel,
            publishedAtMs = remoteUpdatedMs
        )
    }

    fun compareVersionNames(remote: String, local: String): Int {
        fun parts(v: String): List<Int> {
            return v.removePrefix("v").removePrefix("V")
                .split(Regex("[^0-9]+"))
                .filter { it.isNotEmpty() }
                .mapNotNull { it.toIntOrNull() }
        }
        val r = parts(remote)
        val l = parts(local)
        if (r.isEmpty() || l.isEmpty()) return 0
        val len = maxOf(r.size, l.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        return 0
    }

    fun parseIso8601UtcMillis(iso: String): Long {
        val clean = iso.trim()
        if (clean.isEmpty()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(clean)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    private fun extractVersionCodeFromText(text: String): Int {
        Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            m.groupValues[1].toIntOrNull()?.let { return it }
        }
        Regex("""^\s*v?(\d+)\s*$""", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            m.groupValues[1].toIntOrNull()?.let { return it }
        }
        return 0
    }

    private fun extractVersionNameFromText(text: String): String {
        Regex("""versionName\s*[:=]\s*v?([0-9]+(?:\.[0-9]+)+)""", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            return m.groupValues[1]
        }
        Regex("""Jarvis Voice v([0-9]+(?:\.[0-9]+)+)""", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            return m.groupValues[1]
        }
        return ""
    }
}
