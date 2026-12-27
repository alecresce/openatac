package it.atacmerda.app.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Arrival
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.SavedRoute
import it.atacmerda.app.data.TransitLine
import it.atacmerda.app.data.TransitStop
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.AnimatedEta
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.FavoriteButton
import it.atacmerda.app.ui.components.InfoButton
import it.atacmerda.app.ui.components.InfoDialog
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.components.SectionLabel
import it.atacmerda.app.ui.components.SoftDivider
import it.atacmerda.app.ui.components.StatusBadge

@Composable
fun SavedScreen(
    vm: TransitViewModel,
    onStopClick: (String) -> Unit,
    onLineClick: (String) -> Unit,
    onRouteClick: (SavedRoute) -> Unit,
    onSearch: () -> Unit,
) {
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    var showInfo by rememberSaveable { mutableStateOf(false) }
    val savedRoutes by vm.savedRoutes.collectAsStateWithLifecycle()

    val favoriteStops = remember(favorites.stopIds, data.version) { favorites.stopIds.mapNotNull { vm.stop(it) }.sortedBy { it.name } }
    val favoriteLines = remember(favorites.lineIds, data.version) {
        favorites.lineIds.mapNotNull { vm.line(it) }.sortedWith(compareBy<TransitLine> { it.mode.ordinal }.thenBy { it.code })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Salvati",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                    )
                    Spacer(Modifier.width(8.dp))
                }
            }
            InfoButton { showInfo = true }
        }

        if (favoriteStops.isEmpty() && favoriteLines.isEmpty() && savedRoutes.isEmpty()) {
            EmptyState(
                title = "Ancora niente in bacheca",
                body = "Apri una fermata o una linea e tocca la stella, oppure salva un percorso dal pianificatore: lo ritrovi qui.",
                actionLabel = "Cerca fermate e linee",
                onAction = onSearch,
                modifier = Modifier.padding(top = 36.dp),
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "Dati GTFS aperti di Roma Mobilità · App non ufficiale",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 16.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (savedRoutes.isNotEmpty()) {
                    item(key = "routes-header") {
                        SectionLabel(
                            text = "Percorsi salvati",
                            trailing = "${savedRoutes.size}",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                    items(savedRoutes, key = { "route-${it.id}" }) { route ->
                        SavedRouteCard(
                            route = route,
                            onClick = { onRouteClick(route) },
                            onRemove = { vm.removeSavedRoute(route.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                if (favoriteStops.isNotEmpty()) {
                    item(key = "stops-header") {
                        SectionLabel(
                            text = "Fermate preferite",
                            trailing = "${favoriteStops.size}",
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = if (savedRoutes.isNotEmpty()) 12.dp else 4.dp),
                        )
                    }
                    items(favoriteStops, key = { "stop-${it.id}" }) { stop ->
                        val arrivals = remember(now, stop.id, data.version, data.realtimeActive) { vm.arrivals(stop.id, now).take(2) }
                        SavedStopCard(
                            stop = stop,
                            arrivals = arrivals,
                            network = vm.network,
                            onClick = { onStopClick(stop.id) },
                            onRemove = { vm.toggleStopFavorite(stop.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                if (favoriteLines.isNotEmpty()) {
                    item(key = "lines-header") {
                        SectionLabel(
                            text = "Linee preferite",
                            trailing = "${favoriteLines.size}",
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(favoriteLines, key = { "line-${it.id}" }) { line ->
                        val vehicles = remember(now, line.id, data.version, data.realtimeActive) { vm.engine.activeVehicleCount(line.id, now) }
                        SavedLineCard(
                            line = line,
                            vehicles = vehicles,
                            onClick = { onLineClick(line.id) },
                            onRemove = { vm.toggleLineFavorite(line.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                item(key = "saved-footer") {
                    Text(
                        text = "Dati GTFS aperti di Roma Mobilità · App non ufficiale",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
        }
    }

    if (showInfo) InfoDialog(onDismiss = { showInfo = false })
}

@Composable
private fun SavedStopCard(
    stop: TransitStop,
    arrivals: List<Arrival>,
    network: it.atacmerda.app.data.TransitNetwork,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lineBadges = remember(stop.id, network) {
        stop.lineIds.mapNotNull { lineId ->
            network.linesById[lineId]?.let { Triple(it.code, it.color, it.onColor) }
        }
    }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stop.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        lineBadges.take(5).forEach { (code, color, onColor) ->
                            LineBadge(code = code, color = color, onColor = onColor, height = 22.dp, fontSize = 11)
                        }
                    }
                }
                FavoriteButton(isFavorite = true, onToggle = onRemove, modifier = Modifier.padding(end = 2.dp))
            }
            Spacer(Modifier.height(6.dp))
            SoftDivider(Modifier.padding(end = 12.dp))
            Spacer(Modifier.height(8.dp))
            if (arrivals.isEmpty()) {
                Text(
                    text = "Nessun passaggio nei prossimi 60 minuti",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            } else {
                Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    arrivals.forEach { SavedArrivalPreview(it) }
                }
            }
        }
    }
}

@Composable
private fun SavedArrivalPreview(arrival: Arrival) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        LineBadge(code = arrival.lineCode, color = arrival.lineColor, height = 23.dp, fontSize = 11)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Dir. ${arrival.headsign}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        StatusBadge(status = arrival.status, compact = true)
        Spacer(Modifier.width(8.dp))
        AnimatedEta(
            etaSeconds = arrival.etaSeconds,
            compact = true,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.widthIn(min = 42.dp),
        )
    }
}

@Composable
private fun SavedLineCard(
    line: TransitLine,
    vehicles: Int,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LineBadge(code = line.code, color = line.color, onColor = line.onColor, height = 40.dp, fontSize = 17)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = line.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = line.headsignSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = if (vehicles == 0) "Nessun veicolo tracciato" else "$vehicles ${if (vehicles == 1) "veicolo tracciato" else "veicoli tracciati"} ora",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (vehicles > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                )
            }
            FavoriteButton(isFavorite = true, onToggle = onRemove)
        }
    }
}


@Composable
private fun SavedRouteCard(
    route: SavedRoute,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${route.origin.name} → ${route.destination.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (route.lines.isEmpty()) {
                        Icon(
                            Icons.Rounded.DirectionsWalk,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "A piedi",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        route.lines.take(5).forEach { line ->
                            LineBadge(code = line.code, color = line.color, height = 23.dp, fontSize = 11)
                        }
                    }
                    if (route.walkMeters > 0) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "${Formatters.formatDistance(route.walkMeters)} a piedi",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Close, contentDescription = "Rimuovi percorso salvato", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
