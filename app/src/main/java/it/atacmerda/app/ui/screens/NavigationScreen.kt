package it.atacmerda.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.Journey
import it.atacmerda.app.data.JourneyLeg
import it.atacmerda.app.data.LatLng
import it.atacmerda.app.data.LegType
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.DemoChip
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.map.MapCamera
import it.atacmerda.app.ui.map.MapPin
import it.atacmerda.app.ui.map.MapRoute
import it.atacmerda.app.ui.map.MapStopPoint
import it.atacmerda.app.ui.map.MapVehiclePoint
import it.atacmerda.app.ui.map.TransitMap
import it.atacmerda.app.ui.map.TransitMapData

private const val WALK_ROUTE_COLOR = 0xFF7A7F87
private const val ORIGIN_PIN_COLOR = 0xFFD9480F
private const val DESTINATION_PIN_COLOR = 0xFF1D4ED8

@Composable
fun NavigationScreen(
    vm: TransitViewModel,
    onExit: () -> Unit,
) {
    val state by vm.planner.collectAsStateWithLifecycle()
    val journey = state.activeJourney
    DisposableEffect(Unit) {
        onDispose { vm.endNavigation() }
    }
    if (journey == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                title = "Nessuna navigazione attiva",
                body = "Apri il pianificatore, scegli un percorso e tocca “Avvia navigazione”.",
                actionLabel = "Torna indietro",
                onAction = onExit,
            )
        }
        return
    }

    val now by vm.now.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    val stepIndex = state.navigationStepIndex.coerceIn(0, journey.legs.lastIndex)
    val currentLeg = journey.legs[stepIndex]
    val nextLeg = journey.legs.getOrNull(stepIndex + 1)

    val walkEndpoints = remember(journey.id) { walkEndpoints(journey) }
    val mapData = remember(journey.id, stepIndex, now, data.version, data.realtimeActive) {
        val walkRoutes = journey.legs.mapIndexedNotNull { index, leg ->
            if (leg.type != LegType.WALK) return@mapIndexedNotNull null
            val (from, to) = walkEndpoints[index] ?: return@mapIndexedNotNull null
            MapRoute("walk-$index", smoothWalk(from, to), WALK_ROUTE_COLOR, showArrows = false)
        }
        val transitRoutes = journey.legs.mapIndexedNotNull { index, leg ->
            if (leg.type != LegType.TRANSIT) return@mapIndexedNotNull null
            MapRoute("ride-$index", leg.stops.map { it.position }, leg.lineColor ?: 0xFFD9480F)
        }
        val currentStops = if (currentLeg.type == LegType.TRANSIT) {
            currentLeg.stops.mapIndexed { index, stop ->
                MapStopPoint(
                    id = stop.stopId,
                    position = stop.position,
                    color = currentLeg.lineColor ?: 0xFFD9480F,
                    selected = index == 0 || index == currentLeg.stops.lastIndex,
                )
            }
        } else emptyList()
        val currentVehicles = if (currentLeg.type == LegType.TRANSIT && currentLeg.lineId != null) {
            val line = vm.line(currentLeg.lineId)
            val dirIndex = line?.directions?.indexOfFirst { it.headsign == currentLeg.headsign } ?: -1
            if (line != null && dirIndex >= 0) {
                vm.engine.vehiclesForLine(line.id, dirIndex, now).map { vehicle ->
                    MapVehiclePoint(
                        id = vehicle.id,
                        position = vehicle.position,
                        color = line.color,
                        labelColor = line.onColor,
                        code = line.code,
                    )
                }
            } else emptyList()
        } else emptyList()

        TransitMapData(
            routes = walkRoutes + transitRoutes,
            stops = currentStops,
            vehicles = currentVehicles,
            pins = listOf(
                MapPin("origin", journey.origin.position, ORIGIN_PIN_COLOR, "A"),
                MapPin("destination", journey.destination.position, DESTINATION_PIN_COLOR, "B"),
            ),
        )
    }
    val allPoints = remember(journey.id) {
        buildList {
            add(journey.origin.position)
            add(journey.destination.position)
            journey.legs.forEach { leg -> leg.stops.forEach { add(it.position) } }
        }
    }
    val density = LocalDensity.current
    val camera = remember(journey.id, density) {
        MapCamera(
            bounds = allPoints,
            paddingTop = with(density) { 108.dp.roundToPx() },
            paddingBottom = with(density) { 350.dp.roundToPx() },
        )
    }

    Box(Modifier.fillMaxSize()) {
        TransitMap(
            data = mapData,
            camera = camera,
            cameraKey = "nav-${journey.id}",
            attributionTopPadding = 100.dp,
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
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                    IconButton(onClick = onExit) {
                        Icon(Icons.Rounded.Close, contentDescription = "Esci dalla navigazione")
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Navigazione",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Black,
                        )
                        Spacer(Modifier.width(8.dp))
                        DemoChip()
                    }
                    Text(
                        text = "${journey.origin.name} → ${journey.destination.name}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = "${stepIndex + 1}/${journey.legs.size}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.45f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 16.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                Spacer(Modifier.height(14.dp))
                val progress by animateFloatAsState(
                    targetValue = (stepIndex + 1f) / journey.legs.size,
                    animationSpec = motionTween(320),
                    label = "nav-progress",
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    drawStopIndicator = {},
                )
                Spacer(Modifier.height(12.dp))
                AnimatedContent(
                    targetState = stepIndex,
                    transitionSpec = {
                        (slideInHorizontally(motionTween(260)) { it / 3 } + fadeIn(motionTween(220))) togetherWith
                            (slideOutHorizontally(motionTween(200)) { -it / 3 } + fadeOut(motionTween(160)))
                    },
                    label = "nav-step",
                ) { animatedIndex ->
                    val leg = journey.legs[animatedIndex.coerceIn(0, journey.legs.lastIndex)]
                    StepContent(leg = leg)
                }
                Spacer(Modifier.weight(1f))
                if (nextLeg != null) {
                    NextLegPreview(leg = nextLeg, modifier = Modifier.padding(bottom = 12.dp))
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Ultimo passo: sei quasi a ${journey.destination.name}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (stepIndex > 0) {
                        OutlinedButton(
                            onClick = { vm.previousNavigationStep() },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.height(54.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Indietro")
                        }
                    }
                    Button(
                        onClick = {
                            if (stepIndex >= journey.legs.lastIndex) onExit() else vm.nextNavigationStep()
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp),
                    ) {
                        Text(if (stepIndex >= journey.legs.lastIndex) "Sono arrivato" else "Prossimo passo")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun StepContent(leg: JourneyLeg) {
    Column {
        Text(
            text = if (leg.type == LegType.TRANSIT) "SALI A BORDO" else "PROSEGUI A PIEDI",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(6.dp))
        when (leg.type) {
            LegType.TRANSIT -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineBadge(code = leg.lineCode ?: "", color = leg.lineColor ?: 0xFFD9480F, height = 46.dp, fontSize = 20)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Prendi ${leg.lineName}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Direzione ${leg.headsign}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                JourneyStopPair(
                    fromLabel = "Sali a ${leg.fromName}",
                    fromTime = Formatters.formatClock(leg.departMs),
                    toLabel = "Scendi a ${leg.toName}",
                    toTime = Formatters.formatClock(leg.arriveMs),
                    stops = (leg.stops.size - 1).coerceAtLeast(0),
                )
            }
            LegType.WALK -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.DirectionsWalk, contentDescription = null, modifier = Modifier.size(24.dp))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (leg.walkMeters < 80) "Attraversa e prosegui" else "Cammina a piedi",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            text = "${Formatters.formatDistance(leg.walkMeters)} · ${Formatters.formatDuration(((leg.arriveMs - leg.departMs) / 1000L).toInt())}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                JourneyStopPair(
                    fromLabel = if (leg.fromName == leg.toName) "Partenza a piedi" else "Da ${leg.fromName}",
                    fromTime = Formatters.formatClock(leg.departMs),
                    toLabel = if (leg.fromName == leg.toName) "Arrivo a ${leg.toName}" else "Fino a ${leg.toName}",
                    toTime = Formatters.formatClock(leg.arriveMs),
                    stops = null,
                )
            }
        }
    }
}

@Composable
private fun JourneyStopPair(
    fromLabel: String,
    fromTime: String,
    toLabel: String,
    toTime: String,
    stops: Int?,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = fromLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(fromTime, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = toLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(toTime, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black)
            }
            if (stops != null) {
                Text(
                    text = "$stops ${if (stops == 1) "fermata" else "fermate"} di viaggio",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 17.dp),
                )
            }
        }
    }
}

@Composable
private fun NextLegPreview(leg: JourneyLeg, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "POI",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.width(8.dp))
        if (leg.type == LegType.TRANSIT) {
            LineBadge(code = leg.lineCode ?: "", color = leg.lineColor ?: 0xFFD9480F, height = 24.dp, fontSize = 11)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${leg.lineName} · dir. ${leg.headsign} · ${Formatters.formatClock(leg.departMs)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            Icon(Icons.Rounded.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "A piedi fino a ${leg.toName} · ${Formatters.formatDistance(leg.walkMeters)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Start/end coordinates of every walking leg, derived from adjacent transit legs and trip endpoints. */
private fun walkEndpoints(journey: Journey): Map<Int, Pair<LatLng, LatLng>> {
    val result = HashMap<Int, Pair<LatLng, LatLng>>()
    journey.legs.forEachIndexed { index, leg ->
        if (leg.type != LegType.WALK) return@forEachIndexed
        val from = if (index == 0) journey.origin.position else journey.legs.getOrNull(index - 1)?.takeIf { it.type == LegType.TRANSIT }?.stops?.lastOrNull()?.position
        val to = if (index == journey.legs.lastIndex) journey.destination.position else journey.legs.getOrNull(index + 1)?.takeIf { it.type == LegType.TRANSIT }?.stops?.firstOrNull()?.position
        if (from != null && to != null) result[index] = from to to
    }
    return result
}

private fun smoothWalk(from: LatLng, to: LatLng): List<LatLng> {
    if (from == to) return listOf(from, to)
    val midLat = (from.lat + to.lat) / 2 + (to.lon - from.lon) * 0.12
    val midLon = (from.lon + to.lon) / 2 - (to.lat - from.lat) * 0.12
    return listOf(from, LatLng(midLat, midLon), to)
}
