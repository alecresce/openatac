package it.atacmerda.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.data.ArrivalStatus
import it.atacmerda.app.data.Geo
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.ArrivalRow
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.FavoriteButton
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.components.SectionLabel
import it.atacmerda.app.ui.components.SoftDivider
import it.atacmerda.app.ui.components.StatusBadge
import it.atacmerda.app.ui.map.MapCamera
import it.atacmerda.app.ui.map.MapRoute
import it.atacmerda.app.ui.map.MapStopPoint
import it.atacmerda.app.ui.map.TransitMap
import it.atacmerda.app.ui.map.TransitMapData
import it.atacmerda.app.ui.theme.Brand
import it.atacmerda.app.ui.theme.Ink

@Composable
fun StopDetailScreen(
    vm: TransitViewModel,
    stopId: String,
    onBack: () -> Unit,
    onLineClick: (String) -> Unit,
) {
    val data by vm.dataState.collectAsStateWithLifecycle()
    val stop = remember(stopId, data.version) { vm.stop(stopId) }
    if (stop == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(title = "Fermata non trovata", body = "Torna indietro e scegli un'altra fermata.", actionLabel = "Indietro", onAction = onBack)
        }
        return
    }
    val now by vm.now.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val arrivals = remember(now, stopId, data.version, data.realtimeActive) { vm.arrivals(stopId, now) }
    val mapData = remember(stopId, data.version) {
        val nearbyStops = vm.network.stops
            .map { it to Geo.distanceMeters(stop.position, it.position) }
            .filter { it.second <= 550.0 }
            .sortedBy { it.second }
            .map { it.first }
        TransitMapData(
            stops = nearbyStops.map { candidate ->
                MapStopPoint(
                    id = candidate.id,
                    position = candidate.position,
                    color = vm.network.linesById[candidate.lineIds.firstOrNull()]?.color ?: 0xFFD9480F,
                    selected = candidate.id == stop.id,
                )
            },
        )
    }
    // Shift the camera slightly south so the selected stop sits in the visible strip above the sheet.
    val camera = remember(stopId) {
        MapCamera(
            center = it.atacmerda.app.data.LatLng(stop.position.lat - 0.0013, stop.position.lon),
            zoom = 16.2,
            paddingTop = 0,
            paddingBottom = 0,
        )
    }
    val lineCodes = stop.lineIds.mapNotNull { vm.network.linesById[it]?.code }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            data = mapData,
            camera = camera,
            cameraKey = "stop-$stopId",
            attributionTopPadding = 92.dp,
            modifier = Modifier.fillMaxSize(),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                }
            }
            Spacer(Modifier.weight(1f))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                FavoriteButton(
                    isFavorite = favorites.isStopFavorite(stop.id),
                    onToggle = { vm.toggleStopFavorite(stop.id) },
                )
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.69f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 12.dp,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp),
            ) {
                item(key = "header") {
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stop.name,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.MyLocation,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Fermata · linee ${lineCodes.joinToString(" · ")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SectionLabel(text = "Prossimi arrivi", modifier = Modifier.weight(1f), trailing = "aggiornamento 1s")
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (arrivals.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            title = "Nessun passaggio",
                            body = "Non ci sono corse in arrivo nei prossimi 60 minuti.",
                        )
                    }
                } else {
                    itemsIndexed(arrivals, key = { _, arrival -> arrival.id }) { index, arrival ->
                        ArrivalRow(
                            arrival = arrival,
                            showLineName = true,
                            onClick = { onLineClick(arrival.lineId) },
                            modifier = Modifier.animateItem(),
                        )
                        if (index < arrivals.lastIndex) {
                            SoftDivider(Modifier.padding(horizontal = 20.dp))
                        }
                    }
                }
                item(key = "legend") {
                    ArrivalLegend(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArrivalLegend(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(
                text = "Come leggere gli arrivi",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            LegendRow(ArrivalLegendStatus.Gps) {
                Text(
                    text = "veicolo localizzato: il passaggio è confermato dalla posizione.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LegendRow(ArrivalLegendStatus.Estimated) {
                Text(
                    text = "ritardo comunicato, ma senza posizione GPS del veicolo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LegendRow(ArrivalLegendStatus.Scheduled) {
                Text(
                    text = "solo orario programmato: nessun dato live disponibile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private enum class ArrivalLegendStatus { Gps, Estimated, Scheduled }

@Composable
private fun LegendRow(kind: ArrivalLegendStatus, text: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val status = when (kind) {
            ArrivalLegendStatus.Gps -> ArrivalStatus.GPS
            ArrivalLegendStatus.Estimated -> ArrivalStatus.ESTIMATED
            ArrivalLegendStatus.Scheduled -> ArrivalStatus.SCHEDULED
        }
        StatusBadge(status, compact = true)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) { text() }
    }
}
