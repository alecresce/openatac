package it.atacmerda.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.StopOnLine
import it.atacmerda.app.data.TransitLine
import it.atacmerda.app.data.VehicleOnMap
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.FavoriteButton
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.map.MapCamera
import it.atacmerda.app.ui.map.MapRoute
import it.atacmerda.app.ui.map.MapStopPoint
import it.atacmerda.app.ui.map.MapVehiclePoint
import it.atacmerda.app.ui.map.TransitMap
import it.atacmerda.app.ui.map.TransitMapData
import it.atacmerda.app.ui.theme.GpsGreen
import it.atacmerda.app.ui.theme.Ink

@Composable
fun LineDetailScreen(
    vm: TransitViewModel,
    lineId: String,
    onBack: () -> Unit,
    onStopClick: (String) -> Unit,
) {
    val data by vm.dataState.collectAsStateWithLifecycle()
    val line = remember(lineId, data.version) { vm.line(lineId) }
    if (line == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(title = "Linea non trovata", body = "Torna indietro e scegli un'altra linea.", actionLabel = "Indietro", onAction = onBack)
        }
        return
    }

    var directionIndex by rememberSaveable(lineId) { mutableIntStateOf(0) }
    var selectedVehicleId by rememberSaveable(lineId, directionIndex) { mutableStateOf<String?>(null) }
    val now by vm.now.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val safeDirectionIndex = directionIndex.coerceIn(0, line.directions.lastIndex)
    val direction = line.directions[safeDirectionIndex]
    val vehicles = remember(now, lineId, safeDirectionIndex, data.version, data.realtimeActive) { vm.vehicles(lineId, safeDirectionIndex, now) }
    val selectedVehicle = vehicles.firstOrNull { it.id == selectedVehicleId }

    val mapData = remember(lineId, safeDirectionIndex, vehicles, selectedVehicleId) {
        TransitMapData(
            routes = listOf(MapRoute(id = "${line.id}-route", points = direction.shape, color = line.color)),
            stops = direction.stops.map { stop ->
                MapStopPoint(id = stop.stopId, position = stop.position, color = line.color, selected = false)
            },
            vehicles = vehicles.map { vehicle ->
                MapVehiclePoint(
                    id = vehicle.id,
                    position = vehicle.position,
                    color = line.color,
                    labelColor = line.onColor,
                    code = line.code,
                    selected = vehicle.id == selectedVehicleId,
                )
            },
        )
    }
    val density = LocalDensity.current
    val camera = remember(lineId, safeDirectionIndex, density) {
        MapCamera(
            bounds = direction.shape,
            paddingTop = with(density) { 104.dp.roundToPx() },
            paddingBottom = with(density) { 360.dp.roundToPx() },
        )
    }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            data = mapData,
            camera = camera,
            cameraKey = "line-${line.id}-$safeDirectionIndex",
            attributionTopPadding = 96.dp,
            onVehicleClick = { vehicleId -> selectedVehicleId = if (selectedVehicleId == vehicleId) null else vehicleId },
            modifier = Modifier.fillMaxSize(),
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to MaterialTheme.colorScheme.surface,
                        0.7f to MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        1.0f to MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                    ),
                )
                .statusBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                    }
                }
                Spacer(Modifier.width(12.dp))
                LineBadge(code = line.code, color = line.color, onColor = line.onColor, height = 38.dp, fontSize = 18)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = line.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${line.mode.label} · ${direction.stops.size} fermate",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                    FavoriteButton(
                        isFavorite = favorites.isLineFavorite(line.id),
                        onToggle = { vm.toggleLineFavorite(line.id) },
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.48f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 14.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.height(10.dp))
                DirectionSwitcher(
                    line = line,
                    selectedIndex = safeDirectionIndex,
                    onSelect = {
                        directionIndex = it
                        selectedVehicleId = null
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(GpsGreen),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (vehicles.isEmpty()) "Nessun veicolo tracciato ora" else "${vehicles.size} ${if (vehicles.size == 1) "veicolo tracciato" else "veicoli tracciati"} · ${if (data.source.isReal) "GPS live" else "GPS simulato"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "tocca un veicolo",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                AnimatedVisibility(
                    visible = selectedVehicle != null,
                    enter = expandVertically(motionTween(220)) + fadeIn(motionTween(220)),
                    exit = shrinkVertically(motionTween(180)) + fadeOut(motionTween(120)),
                ) {
                    selectedVehicle?.let { vehicle ->
                        SelectedVehicleCard(
                            line = line,
                            vehicle = vehicle,
                            onClose = { selectedVehicleId = null },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
                ) {
                    itemsIndexed(direction.stops, key = { _, stop -> stop.stopId }) { index, stop ->
                        StopTimelineRow(
                            stop = stop,
                            isFirst = index == 0,
                            isLast = index == direction.stops.lastIndex,
                            lineColor = line.color,
                            onClick = { onStopClick(stop.stopId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectionSwitcher(
    line: TransitLine,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        line.directions.forEachIndexed { index, direction ->
            val selected = index == selectedIndex
            val container by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                animationSpec = motionTween(200),
                label = "direction-bg",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = motionTween(200),
                label = "direction-fg",
            )
            Surface(
                onClick = { if (!selected) onSelect(index) },
                shape = RoundedCornerShape(14.dp),
                color = container,
                shadowElevation = if (selected) 2.dp else 0.dp,
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "DIREZIONE ${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = direction.headsign,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectedVehicleCard(
    line: TransitLine,
    vehicle: VehicleOnMap,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LineBadge(code = line.code, color = line.color, onColor = line.onColor, height = 34.dp, fontSize = 16)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Veicolo · ${if (vehicle.etaNextStopSeconds <= 25) "in arrivo" else "tra ${Formatters.formatDuration(vehicle.etaNextStopSeconds)}"} a ${vehicle.nextStopName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Direzione ${vehicle.headsign} · ${Formatters.formatDelay(vehicle.delaySeconds)} · ${(vehicle.progress * 100).toInt()}% percorso",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Chiudi dettagli veicolo", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun StopTimelineRow(
    stop: StopOnLine,
    isFirst: Boolean,
    isLast: Boolean,
    lineColor: Long,
    onClick: () -> Unit,
) {
    val terminal = isFirst || isLast
    val timelineColor = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(
            modifier = Modifier
                .width(26.dp)
                .height(54.dp),
        ) {
            val x = size.width / 2f
            val top = if (isFirst) size.height / 2f else 0f
            val bottom = if (isLast) size.height / 2f else size.height
            drawLine(
                color = timelineColor,
                start = Offset(x, top),
                end = Offset(x, bottom),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(color = Color(lineColor), radius = if (terminal) 6.5.dp.toPx() else 5.dp.toPx(), center = Offset(x, size.height / 2f))
            if (!terminal) {
                drawCircle(color = Color.White, radius = 2.dp.toPx(), center = Offset(x, size.height / 2f))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stop.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (terminal) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (terminal) {
                Text(
                    text = if (isFirst) "Capolinea · partenza" else "Capolinea · arrivo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Apri fermata ${stop.name}",
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(22.dp),
        )
    }
}
