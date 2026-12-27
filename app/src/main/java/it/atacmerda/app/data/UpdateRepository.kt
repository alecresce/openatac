package it.atacmerda.app.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import it.atacmerda.app.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val tagName: String,
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    val releaseUrl: String,
    val notes: String,
    val publishedAt: String,
) {
    fun toJson(): String = JSONObject()
        .put("tagName", tagName)
        .put("versionName", versionName)
        .put("versionCode", versionCode)
        .put("apkUrl", apkUrl)
        .put("apkName", apkName)
        .put("apkSize", apkSize)
        .put("releaseUrl", releaseUrl)
        .put("notes", notes)
        .put("publishedAt", publishedAt)
        .toString()

    companion object {
        fun fromJson(raw: String): UpdateInfo? = runCatching {
            val o = JSONObject(raw)
            UpdateInfo(
                tagName = o.optString("tagName"),
                versionName = o.optString("versionName"),
                versionCode = o.optInt("versionCode"),
                apkUrl = o.optString("apkUrl"),
                apkName = o.optString("apkName"),
                apkSize = o.optLong("apkSize"),
                releaseUrl = o.optString("releaseUrl"),
                notes = o.optString("notes"),
                publishedAt = o.optString("publishedAt"),
            )
        }.getOrNull()
    }
}

data class UpdateCheckResult(
    val outcome: String,
    val update: UpdateInfo? = null,
)

object VersionCompare {
    /** Extracts numeric components from tags/version names such as "v1.4.0" or "release-1.4". */
    fun parseNumeric(value: String): List<Int> =
        Regex("\\d+").findAll(value).map { it.value.toIntOrNull() ?: 0 }.toList()

    fun isNewer(candidate: String, installed: String): Boolean {
        val a = parseNumeric(candidate)
        val b = parseNumeric(installed)
        if (a.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Honours an optional "versionCode=12" line in the release notes/tag. */
    fun parseVersionCode(tag: String, notes: String): Int? {
        Regex("versionCode\\s*[=:]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(notes)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        Regex("#(\\d+)$").find(tag)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return null
    }
}

/** Minimal GitHub Releases API client (public endpoint, unauthenticated). */
class GitHubReleaseClient(
    private val owner: String = BuildConfig.GITHUB_OWNER,
    private val repo: String = BuildConfig.GITHUB_REPO,
    private val apiBase: String = "https://api.github.com",
) {
    val isConfigured: Boolean
        get() = owner.isNotBlank() && repo.isNotBlank() &&
            owner != "tuo-utente" && !owner.contains("tuo-utente") && !repo.contains("tuo-utente")

    fun fetchLatest(installedVersion: String = BuildConfig.VERSION_NAME): Result<UpdateInfo?> = runCatching {
        if (!isConfigured) error("Repository GitHub non configurato")
        val url = "$apiBase/repos/$owner/$repo/releases/latest"
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "ATAC-merda/${BuildConfig.VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code == 404) error("Nessuna release pubblicata")
            if (code !in 200..299) error("GitHub ha risposto HTTP $code")
            val body = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toString("UTF-8")
            }
            parseRelease(JSONObject(body), installedVersion)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun parseRelease(release: JSONObject, installedVersion: String): UpdateInfo? {
            if (release.optBoolean("draft", false) || release.optBoolean("prerelease", false)) return null
            val tag = release.optString("tag_name").ifBlank { return null }
            val notes = release.optString("body", "")
            val assets = release.optJSONArray("assets")
            var apkUrl: String? = null
            var apkName = ""
            var apkSize = 0L
            if (assets != null) {
                val candidates = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
                    .filter { name ->
                        val n = name.optString("name").lowercase()
                        !n.contains("unsigned") && !n.contains("debug")
                    }
                val best = candidates.firstOrNull { it.optString("name").contains("release", ignoreCase = true) } ?: candidates.firstOrNull()
                if (best != null) {
                    apkUrl = best.optString("browser_download_url").takeIf { it.isNotBlank() }
                    apkName = best.optString("name")
                    apkSize = best.optLong("size", 0L)
                }
            }
            if (apkUrl == null || !VersionCompare.isNewer(tag, installedVersion)) return null
            val versionName = tag.removePrefix("v").removePrefix("V")
            return UpdateInfo(
                tagName = tag,
                versionName = versionName,
                versionCode = VersionCompare.parseVersionCode(tag, notes) ?: BuildConfig.VERSION_CODE,
                apkUrl = apkUrl,
                apkName = apkName,
                apkSize = apkSize,
                releaseUrl = release.optString("html_url", ""),
                notes = notes.take(1500),
                publishedAt = release.optString("published_at", ""),
            )
        }
    }
}

class UpdateChecker(
    private val context: Context,
    private val settingsRepository: SettingsRepository = SettingsRepository(context),
    private val client: GitHubReleaseClient = GitHubReleaseClient(),
) {
    suspend fun check(): UpdateCheckResult {
        val now = System.currentTimeMillis()
        val result = client.fetchLatest()
        return result.fold(
            onSuccess = { info ->
                if (info != null) {
                    settingsRepository.recordUpdateCheck(now, "Nuova versione disponibile: ${info.versionName}", info)
                    UpdateNotification.showIfNeeded(context, settingsRepository, info)
                    UpdateCheckResult("Nuova versione disponibile: ${info.versionName}", info)
                } else {
                    settingsRepository.recordUpdateCheck(now, "Sei all'ultima versione", null)
                    UpdateCheckResult("Sei all'ultima versione", null)
                }
            },
            onFailure = { error ->
                val message = "Controllo non riuscito: ${error.message ?: "errore di rete"}"
                settingsRepository.recordUpdateCheck(now, message, null)
                UpdateCheckResult(message, null)
            },
        )
    }
}

class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val settings = SettingsRepository(applicationContext)
        val force = inputData.getBoolean("force", false)
        val current = settings.settings.first()
        if (!force && (!current.autoUpdateCheck || !UpdateScheduler.isDue(current.lastUpdateCheckMs))) {
            return Result.success()
        }
        val checker = UpdateChecker(applicationContext, settings)
        checker.check()
        return Result.success()
    }
}

object UpdateScheduler {
    private const val PERIODIC_WORK = "atac-update-check-periodic"
    private const val ONE_TIME_WORK = "atac-update-check-now"
    private const val WEEK_MS = 7L * 24 * 60 * 60 * 1000

    fun syncPeriodic(context: Context, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(PERIODIC_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(7, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** On app start: runs a check only if at least 7 days have passed since the last one. */
    fun maybeCheckOnStartup(context: Context) {
        val settings = SettingsRepository(context)
        val workManager = WorkManager.getInstance(context)
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniqueWork(ONE_TIME_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
            .setInputData(androidx.work.Data.Builder().putBoolean("force", true).build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONE_TIME_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun isDue(lastCheckMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        lastCheckMs <= 0L || nowMs - lastCheckMs >= WEEK_MS

    /** True when the GitHub repo placeholder has been replaced with real values. */
    fun isRepoConfigured(): Boolean = GitHubReleaseClient().isConfigured
}
