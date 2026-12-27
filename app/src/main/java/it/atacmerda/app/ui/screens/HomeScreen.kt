package it.atacmerda.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Arrival
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.LineDirection
import it.atacmerda.app.data.LocationProvider
import it.atacmerda.app.data.NearbyStop
import it.atacmerda.app.data.TransitLine
import it.atacmerda.app.ui.LocationUiState
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.AnimatedEta
import it.atacmerda.app.ui.components.ArrivalRow
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.components.SoftDivider
import it.atacmerda.app.ui.components.StatusBadge
import it.atacmerda.app.ui.map.MapCamera
import it.atacmerda.app.ui.map.MapStopPoint
import it.atacmerda.app.ui.map.TransitMap
import it.atacmerda.app.ui.map.TransitMapData

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: TransitViewModel,
    onStopClick: (String) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit = {},
) {
    val now by vm.now.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    val location by vm.location.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.any { it } || LocationProvider.hasPermission(context)) {
            vm.locateDevice()
        } else {
            vm.setLocationError("Permesso posizione negato: puoi concederlo dalle impostazioni di Android.")
        }
    }
    LaunchedEffect(Unit) {
        if (LocationProvider.hasPermission(context) && location.position == null && !location.loading) {
            vm.locateDevice()
        }
    }
    val nearby = remember(data.version, now, location.position) { vm.nearby(now) }
    val defaultPosition = remember(data.version) { vm.network.defaultPosition }
    val activePosition = location.position ?: defaultPosition
    val stopKey = remember(nearby) { nearby.joinToString("|") { it.stop.id } }
    val mapData = remember(stopKey, activePosition) {
        TransitMapData(
            stops = nearby.map { nearbyStop ->
                val firstLine = vm.network.linesById[nearbyStop.stop.lineIds.firstOrNull()]
                MapStopPoint(
                    id = nearbyStop.stop.id,
                    position = nearbyStop.stop.position,
                    color = firstLine?.color ?: 0xFFD9480F,
                )
            },
            userPosition = activePosition,
        )
    }
    // The visible map area sits above the bottom sheet, so centre the camera slightly north of the
    // position to keep the blue dot and nearby stops in the upper part of the screen.
    val camera = remember(activePosition) {
        MapCamera(
            center = it.atacmerda.app.data.LatLng(
                activePosition.lat - 0.0063,
                activePosition.lon,
            ),
            zoom = 13.95,
            paddingTop = 0,
            paddingBottom = 0,
        )
    }
    val cameraKey = remember(data.version, activePosition) {
        "home-${data.version}-${activePosition.lat}-${activePosition.lon}"
    }
    val sheetState = rememberBottomSheetScaffoldState()
    val surfaceColor = MaterialTheme.colorScheme.surface

    BottomSheetScaffold(
        scaffoldState = sheetState,
        sheetPeekHeight = 292.dp,
        sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        sheetContainerColor = surfaceColor,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        sheetDragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
        },
        topBar = {
            HomeTopBar(onSearch = onSearch, onSettings = onSettings)
        },
        sheetContent = {
            NearbySheetContent(
                nearby = nearby,
                location = location,
                onStopClick = onStopClick,
                onLocate = {
                    if (LocationProvider.hasPermission(context)) {
                        vm.locateDevice()
                    } else {
                        permissionLauncher.launch(LocationProvider.requestedPermissions)
                    }
                },
            )
        },
    ) {
        TransitMap(
            data = mapData,
            camera = camera,
            cameraKey = cameraKey,
            attributionTopPadding = 2.dp,
            onStopClick = onStopClick,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun HomeTopBar(onSearch: () -> Unit, onSettings: () -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to surface,
                    0.72f to surface.copy(alpha = 0.92f),
                    1.0f to surface.copy(alpha = 0f),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "ATAC merda",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.width(8.dp))
                }
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
            ) {
                IconButton(onClick = onSearch) {
                    Icon(Icons.Rounded.Search, contentDescription = "Cerca fermate, linee e luoghi", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
            ) {
                IconButton(onClick = onSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Impostazioni", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun NearbySheetContent(
    nearby: List<NearbyStop>,
    location: LocationUiState,
    onStopClick: (String) -> Unit,
    onLocate: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 590.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Fermate vicine",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "Posizione · ${location.place?.name ?: "Piazza Venezia (riferimento)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = "${nearby.size} fermate",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "locate") {
            Column(Modifier.fillMaxWidth()) {
                Surface(
                    onClick = onLocate,
                    enabled = !location.loading,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (location.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        } else {
                            Icon(
                                Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                location.loading -> "Recupero posizione…"
                                location.hasFix -> "Aggiorna posizione"
                                else -> "Usa la mia posizione"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (location.error != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = location.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
        if (nearby.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = if (location.hasFix) {
                        "Nessuna fermata entro 1,1 km dalla tua posizione."
                    } else {
                        "Nessuna fermata vicino a Piazza Venezia."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                )
            }
        }
        items(nearby, key = { it.stop.id }) { nearbyStop ->
            NearbyStopCard(nearbyStop = nearbyStop, onClick = { onStopClick(nearbyStop.stop.id) })
        }
        item(key = "footer") {
            Text(
                text = "Dati GTFS aperti di Roma Mobilità · arrivi e veicoli in tempo reale quando disponibili.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun NearbyStopCard(
    nearbyStop: NearbyStop,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = nearbyStop.stop.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = Formatters.formatDistance(nearbyStop.distanceMeters),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (nearbyStop.nextArrivals.isEmpty()) {
                Text(
                    text = "Nessun passaggio nei prossimi 30 minuti",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                nearbyStop.nextArrivals.forEachIndexed { index, arrival ->
                    if (index > 0) Spacer(Modifier.height(6.dp))
                    NearbyPreviewRow(arrival)
                }
            }
        }
    }
}

@Composable
private fun NearbyPreviewRow(arrival: Arrival) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        LineBadge(code = arrival.lineCode, color = arrival.lineColor, height = 23.dp, fontSize = 11)
        Spacer(Modifier.width(8.dp))
        Text(
            text = arrival.headsign,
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
