package it.atacmerda.app.data

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import it.atacmerda.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.MessageDigest

sealed interface InstallerState {
    data object Idle : InstallerState
    data class Downloading(val progressPercent: Int? = null) : InstallerState
    data class ReadyToInstall(val filePath: String, val versionName: String) : InstallerState
    data class NeedsPermission(val filePath: String, val versionName: String) : InstallerState
    data class Failed(val message: String) : InstallerState
}

/**
 * Downloads the release APK with Android DownloadManager, verifies that it is a newer build of
 * this same app signed with the same key, and then hands it to the system installer.
 * Debug builds never install anything: they only show a notice (see SettingsScreen).
 */
class ApkDownloadManager(private val context: Context) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<InstallerState>(InstallerState.Idle)
    val state: StateFlow<InstallerState> = _state.asStateFlow()

    private var downloadId: Long = -1L
    private var pendingVersionName: String = ""
    private var receiverRegistered = false

    private val onComplete = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != downloadId) return
            verifyDownload(id)
        }
    }

    fun start(update: UpdateInfo) {
        if (BuildConfig.DEBUG) {
            _state.value = InstallerState.Failed("Le build di debug non installano aggiornamenti: scarica l'APK dalla pagina Releases.")
            return
        }
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val existing = dm.query(DownloadManager.Query().setFilterById(downloadId))
        if (existing != null && existing.moveToFirst()) {
            val status = existing.getInt(existing.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING) {
                _state.value = InstallerState.Downloading(null)
                return
            }
        }
        existing?.close()
        val dest = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "atac-merda-update.apk")
        runCatching {
            if (dest.exists()) dest.delete()
            File(dest.parentFile, dest.name + ".idsig").delete()
            val request = DownloadManager.Request(Uri.parse(update.apkUrl))
                .setTitle("ATAC merda ${update.versionName}")
                .setDescription("Download dell'aggiornamento")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, dest.name)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
            update.apkSize.takeIf { it > 0 }?.let { /* progress is polled via query */ }
            pendingVersionName = update.versionName
            downloadId = dm.enqueue(request)
            if (!receiverRegistered) {
                val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
                if (Build.VERSION.SDK_INT >= 33) {
                    appContext.registerReceiver(onComplete, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appContext.registerReceiver(onComplete, filter)
                }
                receiverRegistered = true
            }
            _state.value = InstallerState.Downloading(null)
        }.onFailure { error ->
            _state.value = InstallerState.Failed("Download non avviato: ${error.message ?: "errore"}")
        }
    }

    /** Polls the DownloadManager to show progress while a download is running. */
    fun refreshProgress() {
        if (_state.value !is InstallerState.Downloading || downloadId < 0) return
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = dm.query(DownloadManager.Query().setFilterById(downloadId)) ?: return
        cursor.use {
            if (!it.moveToFirst()) return
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val bytes = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            when (status) {
                DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING -> {
                    val pct = if (total > 0) ((bytes * 100) / total).toInt().coerceIn(0, 100) else null
                    _state.value = InstallerState.Downloading(pct)
                }
                DownloadManager.STATUS_SUCCESSFUL -> verifyDownload(downloadId)
                DownloadManager.STATUS_FAILED -> {
                    val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    _state.value = InstallerState.Failed("Download non riuscito (codice $reason)")
                }
            }
        }
    }

    private fun verifyDownload(id: Long) {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = dm.query(DownloadManager.Query().setFilterById(id))
        var status = -1
        var localUri: String? = null
        cursor?.use {
            if (it.moveToFirst()) {
                status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                localUri = it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
            }
        }
        if (status != DownloadManager.STATUS_SUCCESSFUL) {
            _state.value = InstallerState.Failed("Download non riuscito")
            return
        }
        val file = File(appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "atac-merda-update.apk")
        if (!file.exists()) {
            _state.value = InstallerState.Failed("File scaricato non trovato")
            return
        }
        val verify = verifyApk(file)
        if (verify != null) {
            _state.value = InstallerState.Failed(verify)
            return
        }
        val version = pendingVersionName.ifBlank { "nuova" }
        _state.value = if (canInstallPackages()) {
            InstallerState.ReadyToInstall(file.absolutePath, version)
        } else {
            InstallerState.NeedsPermission(file.absolutePath, version)
        }
    }

    /** Returns null when the APK is valid, otherwise an error message. */
    private fun verifyApk(file: File): String? {
        val pm = appContext.packageManager
        @Suppress("DEPRECATION")
        val archive = pm.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES,
        ) ?: return "APK non valido o corrotto"
        if (archive.packageName != BuildConfig.APPLICATION_ID) {
            return "L'APK scaricato non corrisponde a questa app"
        }
        val archiveCode = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else @Suppress("DEPRECATION") archive.versionCode.toLong()
        if (archiveCode <= BuildConfig.VERSION_CODE) {
            return "L'APK scaricato non è più recente della versione installata"
        }
        val archiveCerts = signingCertificates(pm, archive)
        val ownCerts = signingCertificates(pm, pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES))
        if (archiveCerts.isEmpty() || ownCerts.isEmpty() || archiveCerts != ownCerts) {
            return "Firma dell'APK non valida: aggiornamento rifiutato"
        }
        return null
    }

    private fun signingCertificates(pm: PackageManager, info: android.content.pm.PackageInfo): Set<String> {
        val result = HashSet<String>()
        if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo ?: return result
            val certs = if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
            certs?.forEach { result.add(sha256(it.toByteArray())) }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.forEach { result.add(sha256(it.toByteArray())) }
        }
        return result
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun canInstallPackages(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    /** Opens the system "install unknown apps" screen for this app, when needed. */
    fun requestInstallPermission() {
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${appContext.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    /** Launches the system installer for the verified APK. */
    fun install() {
        val path = when (val s = _state.value) {
            is InstallerState.ReadyToInstall -> s.filePath
            is InstallerState.NeedsPermission -> {
                if (!canInstallPackages()) {
                    requestInstallPermission()
                    return
                }
                s.filePath
            }
            else -> return
        }
        runCatching {
            val file = File(path)
            val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }.onFailure { error ->
            _state.value = InstallerState.Failed("Impossibile aprire l'installer: ${error.message ?: "errore"}")
        }
    }

    fun reset() {
        _state.value = InstallerState.Idle
    }

    fun release() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(onComplete) }
            receiverRegistered = false
        }
    }
}
