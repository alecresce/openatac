package it.atacmerda.app.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.BuildConfig
import it.atacmerda.app.data.InstallerState
import it.atacmerda.app.data.ThemeMode
import it.atacmerda.app.data.UpdateInfo
import it.atacmerda.app.data.UpdateScheduler
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.DemoChip
import it.atacmerda.app.ui.components.SectionLabel
import it.atacmerda.app.ui.components.SoftDivider
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    vm: TransitViewModel,
    onBack: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    val checking by vm.checkingUpdate.collectAsStateWithLifecycle()
    val installer by vm.installerState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = hasNotificationPermission(context)
                vm.refreshDownloadProgress()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // While the DownloadManager is downloading, poll its progress twice per second.
    LaunchedEffect(installer is InstallerState.Downloading) {
        while (installer is InstallerState.Downloading) {
            delay(500L)
            vm.refreshDownloadProgress()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                }
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Impostazioni",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(Modifier.width(8.dp))
                    DemoChip()
                }
            }
        }

        // ---------------------------------------------------------------- Stile
        item(key = "style") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "Stile", modifier = Modifier.padding(horizontal = 4.dp))
                SettingsCard {
                    Text(
                        text = "Tema dell'app",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Sistema segue l'impostazione di Android. La scelta si applica anche alla mappa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- Dati
        item(key = "data") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "Dati di trasporto", modifier = Modifier.padding(horizontal = 4.dp))
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Dati reali (GTFS)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Linee, fermate e orari dal feed aperto di Roma Mobilità; arrivi e veicoli in tempo reale GTFS-RT elaborati sul telefono.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(checked = settings.useRealData, onCheckedChange = vm::setUseRealData)
                    }
                    if (!settings.useRealData) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Modalità demo attiva: rete e orari simulati in locale, nessuna connessione dati richiesta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftDivider()
                    Spacer(Modifier.height(12.dp))
                    DataStatusBlock(vm = vm)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { vm.refreshDataNow() },
                            enabled = !data.refreshing && !data.loading && settings.useRealData,
                        ) {
                            if (data.refreshing) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (data.refreshing) "Aggiornamento…" else "Aggiorna dati")
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- Aggiornamenti
        item(key = "updates") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "Aggiornamenti", modifier = Modifier.padding(horizontal = 4.dp))
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Versione installata", style = MaterialTheme.typography.titleMedium)
                            Text(
                                buildString {
                                    append(BuildConfig.VERSION_NAME)
                                    append(" (")
                                    append(BuildConfig.VERSION_CODE)
                                    append(")")
                                    if (BuildConfig.DEBUG) append(" · build di debug")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Controllo automatico", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Una volta a settimana in background e all'avvio se sono passati almeno 7 giorni.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = settings.autoUpdateCheck,
                            onCheckedChange = { vm.setAutoUpdateCheck(it) },
                        )
                    }
                    if (Build.VERSION.SDK_INT >= 33 && !notificationsGranted) {
                        TextButton(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                            Text("Attiva notifiche per gli aggiornamenti (facoltativo)")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { vm.checkForUpdatesNow() }, enabled = !checking) {
                            if (checking) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(if (checking) "Controllo…" else "Controlla ora")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    InfoLine("Ultimo controllo", if (settings.lastUpdateCheckMs > 0L) formatDateTime(settings.lastUpdateCheckMs) else "Mai")
                    if (settings.lastUpdateResult.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        InfoLine("Esito", settings.lastUpdateResult)
                    }
                    if (!UpdateScheduler.isRepoConfigured()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Repository GitHub non configurato: imposta atacmerda.github.owner e atacmerda.github.repo in gradle.properties per attivare gli aggiornamenti.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                    val update = settings.availableUpdate
                    if (update != null) {
                        Spacer(Modifier.height(12.dp))
                        SoftDivider()
                        Spacer(Modifier.height(12.dp))
                        AvailableUpdateBlock(
                            update = update,
                            installer = installer,
                            onDownload = { vm.downloadUpdate() },
                            onInstall = { vm.installUpdate() },
                        )
                    }
                    if (UpdateScheduler.isRepoConfigured()) {
                        Spacer(Modifier.height(4.dp))
                        val releaseUrl = "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"
                        TextButton(onClick = { openUrl(context, releaseUrl) }) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Apri le release su GitHub")
                        }
                    }
                }
            }
        }

        // ---------------------------------------------------------------- Informazioni
        item(key = "about") {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "Informazioni", modifier = Modifier.padding(horizontal = 4.dp))
                SettingsCard {
                    Text(
                        text = "ATAC merda è un'app non ufficiale, senza alcun legame con ATAC o Roma Servizi per la Mobilità. I dati provengono dai feed aperti GTFS e GTFS-RT pubblicati da Roma Mobilità (romamobilita.it/open-data) e sono elaborati direttamente sul dispositivo. Il feed real-time copre solo le flotte ATAC e Roma TPL e può essere temporaneamente non disponibile: in tal caso vedi gli orari programmati.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Mappe: © OpenStreetMap contributors · tile vettoriali OpenFreeMap. Codice sorgente sotto licenza GNU GPL v3.0.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DataStatusBlock(vm: TransitViewModel) {
    val data by vm.dataState.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (data.loading) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Caricamento rete GTFS…", style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }
        val info = data.info
        if (data.source.isReal && info != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Rete reale attiva", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
            }
            InfoLine("Snapshot", "${formatDateTime(info.generatedAtMs)} · ${info.origin}")
            if (info.validUntil != null) {
                InfoLine("Validità orari", "fino al ${formatDateOnly(info.validUntil)}")
            }
            InfoLine(
                "Tempo reale",
                if (data.realtimeActive) "attivo · aggiornato ogni 30 s in primo piano" else "non disponibile · uso gli orari programmati",
            )
            InfoLine("Linee / fermate", "${data.source.network.lines.size} / ${data.source.network.stops.size}")
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Modalità demo", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
            }
            Text(
                "Rete, orari e veicoli simulati in locale.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val message = data.message
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AvailableUpdateBlock(
    update: UpdateInfo,
    installer: InstallerState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Versione ${update.versionName} disponibile", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
    if (update.notes.isNotBlank()) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = update.notes.trim(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Spacer(Modifier.height(10.dp))
    if (BuildConfig.DEBUG) {
        Text(
            text = "Stai usando una build di debug: il download e l'installazione automatica sono disattivati. Scarica l'APK dalla pagina Releases.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
        )
        if (update.releaseUrl.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { openUrl(context, update.releaseUrl) }) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apri la pagina Releases")
            }
        }
        return
    }
    when (installer) {
        is InstallerState.Idle -> {
            Button(onClick = onDownload) { Text(if (update.apkSize > 0) "Scarica APK (${formatSize(update.apkSize)})" else "Scarica APK") }
        }
        is InstallerState.Downloading -> {
            val pct = installer.progressPercent
            if (pct != null) {
                LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (pct != null) "Download in corso… $pct%" else "Download in corso…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        is InstallerState.ReadyToInstall -> {
            Text("APK verificato: firma e versione corrispondono.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.height(6.dp))
            Button(onClick = onInstall) { Text("Installa aggiornamento") }
        }
        is InstallerState.NeedsPermission -> {
            Text(
                "Per installare l'APK devi consentire a ATAC merda di installare app sconosciute.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(6.dp))
            Button(onClick = onInstall) { Text("Consenti installazione") }
        }
        is InstallerState.Failed -> {
            Text(installer.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(6.dp))
            Button(onClick = onDownload) { Text("Riprova download") }
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(112.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun formatDateTime(ms: Long): String {
    if (ms <= 0L) return "Mai"
    return SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(ms))
}

private fun formatDateOnly(yyyymmdd: String?): String {
    if (yyyymmdd.isNullOrBlank() || yyyymmdd.length != 8) return yyyymmdd.orEmpty()
    return "${yyyymmdd.substring(6, 8)}/${yyyymmdd.substring(4, 6)}/${yyyymmdd.substring(0, 4)}"
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.ITALY, "%.1f MB", mb)
}
