package it.atacmerda.app.data

import android.content.Context
import it.atacmerda.app.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

data class SnapshotInfo(
    val md5: String = "",
    val generatedAtMs: Long = 0L,
    val validFrom: String? = null,
    val validUntil: String? = null,
    val origin: String = "",
)

data class LoadedNetwork(
    val network: RealNetwork,
    val info: SnapshotInfo,
)

/**
 * Loads the compact GTFS snapshot: bundled baseline asset, local cache updated from GitHub Pages.
 * The snapshot is validated (gzip + JSON + md5) before replacing the cached copy.
 */
class SnapshotRepository(private val context: Context) {
    private val cacheFile = File(context.filesDir, "gtfs_snapshot.json.gz")
    private val baseUrl: String = BuildConfig.DATA_BASE_URL.trimEnd('/')

    val remoteConfigured: Boolean
        get() = BuildConfig.GITHUB_OWNER.isNotBlank() &&
            BuildConfig.GITHUB_OWNER != "tuo-utente" &&
            !baseUrl.contains("tuo-utente")

    /** Loads the best available local snapshot (cache first, then bundled asset). */
    fun loadLocal(): LoadedNetwork {
        if (cacheFile.exists()) {
            runCatching { return readGzip(cacheFile, "cache locale") }
        }
        // Note: Android's resource packager automatically gunzips ".gz" assets, so the bundled
        // snapshot is stored (and read) as plain JSON under the name gtfs_snapshot.json.
        return readAsset("gtfs_snapshot.json", "dati inclusi nell'app")
    }

    /**
     * Checks the remote metadata and, when the md5 differs, downloads and validates a new
     * snapshot. Returns the new network or null when already up to date / unavailable.
     */
    fun refreshFromRemote(currentMd5: String?): LoadedNetwork? {
        if (!remoteConfigured) return null
        val meta = httpGet("$baseUrl/gtfs_snapshot.meta.json") ?: return null
        val remoteMd5 = runCatching { JSONObject(String(meta, Charsets.UTF_8)).optString("md5") }.getOrNull().orEmpty()
        if (remoteMd5.isBlank() || remoteMd5 == currentMd5) return null
        val gz = httpGet("$baseUrl/gtfs_snapshot.json.gz") ?: return null
        val loaded = runCatching { parseGzipBytes(gz, "GitHub Pages") }.getOrNull() ?: return null
        if (remoteMd5.isNotBlank() && loaded.info.md5.isNotBlank() && loaded.info.md5 != remoteMd5) return null
        val tmp = File(context.filesDir, "gtfs_snapshot.json.gz.tmp")
        runCatching {
            tmp.writeBytes(gz)
            if (cacheFile.exists()) cacheFile.delete()
            if (!tmp.renameTo(cacheFile)) {
                cacheFile.writeBytes(gz)
                tmp.delete()
            }
        }
        return readGzip(cacheFile, "GitHub Pages")
    }

    private fun readGzip(file: File, origin: String): LoadedNetwork {
        val bytes = file.inputStream().use { input ->
            val out = ByteArrayOutputStream()
            input.copyTo(out)
            out.toByteArray()
        }
        return parseGzipBytes(bytes, origin)
    }

    private fun readAsset(name: String, origin: String): LoadedNetwork {
        val bytes = context.assets.open(name).use { input ->
            val out = ByteArrayOutputStream()
            input.copyTo(out)
            out.toByteArray()
        }
        return parseRawBytes(bytes, origin)
    }

    private fun parseGzipBytes(gz: ByteArray, origin: String): LoadedNetwork =
        parseRawBytes(GZIPInputStream(gz.inputStream()).use { it.readBytes() }, origin)

    private fun parseRawBytes(raw: ByteArray, origin: String): LoadedNetwork {
        val text = String(raw, Charsets.UTF_8)
        val network = RealNetwork.parse(text)
        val md5 = MessageDigest.getInstance("MD5").digest(raw).joinToString("") { "%02x".format(it) }
        return LoadedNetwork(
            network = network,
            info = SnapshotInfo(
                md5 = md5,
                generatedAtMs = network.generatedAtMs,
                validFrom = network.validFrom,
                validUntil = network.validUntil,
                origin = origin,
            ),
        )
    }

    private fun httpGet(url: String): ByteArray? = runCatching {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "ATAC-merda/${BuildConfig.VERSION_NAME} (snapshot client)")
            instanceFollowRedirects = true
        }
        try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
