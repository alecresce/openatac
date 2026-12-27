package it.atacmerda.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.Geo
import it.atacmerda.app.data.Journey
import it.atacmerda.app.data.JourneyLeg
import it.atacmerda.app.data.LegType
import it.atacmerda.app.data.LocationProvider
import it.atacmerda.app.data.Place
import it.atacmerda.app.data.PlaceKind
import it.atacmerda.app.data.SavedRoute
import it.atacmerda.app.ui.PlannerUiState
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.components.PrimaryCta
import it.atacmerda.app.ui.components.SectionLabel
import it.atacmerda.app.ui.components.SoftDivider
import it.atacmerda.app.ui.theme.BrandGold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class PickerTarget { ORIGIN, DESTINATION }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(
    vm: TransitViewModel,
    onNavigateToNavigation: () -> Unit,
) {
    val state by vm.planner.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    val savedRoutes by vm.savedRoutes.collectAsStateWithLifecycle()
    var pickerTarget by remember { mutableStateOf<PickerTarget?>(null) }
    var detailJourneyId by rememberSaveable { mutableStateOf<String?>(null) }
    val detailJourney = state.journeys.firstOrNull { it.id == detailJourneyId }

    val hasTransitOptions = state.journeys.any { journey -> journey.legs.any { it.type == LegType.TRANSIT } }
    val minTransfers = state.journeys.filter { it.legs.any { leg -> leg.type == LegType.TRANSIT } }
        .minOfOrNull { it.transfers }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Pianifica",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                    )
                }
            }
        }
        item(key = "input") {
            PlannerInputCard(
                state = state,
                onPickOrigin = { pickerTarget = PickerTarget.ORIGIN },
                onPickDestination = { pickerTarget = PickerTarget.DESTINATION },
                onSwap = { vm.swapPlaces() },
                onOffset = { vm.setDepartureOffset(it) },
                onPlan = { vm.plan() },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (!state.hasSearched) {
            item(key = "saved-routes") {
                SavedRoutesSection(
                    routes = savedRoutes,
                    onRouteClick = { vm.planSavedRoute(it) },
                    onRemove = { vm.removeSavedRoute(it.id) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        } else {
            item(key = "results-title") {
                SectionLabel(
                    text = "Percorsi consigliati",
                    trailing = if (state.journeys.isEmpty()) "orari GTFS" else "${state.journeys.size} opzioni · orari GTFS",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
                )
            }
            if (state.journeys.isEmpty()) {
                item(key = "no-results") {
                    EmptyState(
                        title = "Nessun percorso trovato",
                        body = "Prova con un'altra destinazione o con un orario di partenza diverso.",
                    )
                }
            } else {
                itemsIndexed(state.journeys, key = { _, journey -> journey.id }) { index, journey ->
                    JourneyCard(
                        journey = journey,
                        isFastest = index == 0 && hasTransitOptions,
                        isFewestTransfers = hasTransitOptions && journey.transfers == minTransfers && index > 0 &&
                            journey.transfers < (state.journeys.firstOrNull()?.transfers ?: Int.MAX_VALUE),
                        isSaved = savedRoutes.any { it.id == SavedRoute.idFor(journey) },
                        onToggleSave = { vm.toggleSavedRoute(journey) },
                        onClick = { detailJourneyId = journey.id },
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .animateItem(),
                    )
                }
            }
        }
        item(key = "planner-footer") {
            Text(
                text = "Percorsi calcolati sul telefono con gli orari GTFS del feed aperto: i ritardi non sono applicati al piano. I tempi a piedi sono stime.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
    }

    pickerTarget?.let { target ->
        PlacePickerSheet(
            network = vm.network,
            dataVersion = data.version,
            title = if (target == PickerTarget.ORIGIN) "Da dove partiamo?" else "Dove vuoi andare?",
            onDismiss = { pickerTarget = null },
            onSelect = { place ->
                if (target == PickerTarget.ORIGIN) vm.setOrigin(place) else vm.setDestination(place)
                pickerTarget = null
            },
            searchAddresses = { query -> vm.searchAddresses(query) },
            reverseGeocode = { position -> vm.reverseGeocode(position) },
        )
    }

    if (detailJourney != null) {
        JourneyDetailSheet(
            journey = detailJourney,
            isSaved = savedRoutes.any { it.id == SavedRoute.idFor(detailJourney) },
            onToggleSave = { vm.toggleSavedRoute(detailJourney) },
            onDismiss = { detailJourneyId = null },
            onStart = {
                vm.startNavigation(detailJourney)
                detailJourneyId = null
                onNavigateToNavigation()
            },
        )
    }
}

@Composable
private fun PlannerInputCard(
    state: PlannerUiState,
    onPickOrigin: () -> Unit,
    onPickDestination: () -> Unit,
    onSwap: () -> Unit,
    onOffset: (Int) -> Unit,
    onPlan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        shadowElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    PlaceField(
                        label = "Partenza",
                        place = state.origin,
                        placeholder = "Scegli la partenza",
                        dotColor = MaterialTheme.colorScheme.primary,
                        filledDot = false,
                        onClick = onPickOrigin,
                    )
                    SoftDivider(Modifier.padding(start = 26.dp, top = 2.dp, bottom = 2.dp))
                    PlaceField(
                        label = "Destinazione",
                        place = state.destination,
                        placeholder = "Dove vuoi andare?",
                        dotColor = BrandGold,
                        filledDot = true,
                        onClick = onPickDestination,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalIconButton(onClick = onSwap, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.SwapVert, contentDescription = "Inverti partenza e destinazione")
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "PARTENZA",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold,
                )
                listOf(0 to "Adesso", 15 to "Tra 15 min", 30 to "Tra 30 min").forEach { (minutes, label) ->
                    DepartureChip(
                        label = label,
                        selected = state.departureOffsetMinutes == minutes,
                        onClick = { onOffset(minutes) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            PrimaryCta(
                text = "Trova il percorso",
                onClick = onPlan,
                enabled = state.destination != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlaceField(
    label: String,
    place: Place?,
    placeholder: String,
    dotColor: Color,
    filledDot: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = if (filledDot) dotColor else Color.Transparent,
            border = if (filledDot) null else BorderStroke(2.dp, dotColor),
            modifier = Modifier.size(15.dp),
        ) {}
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(1.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = place?.name ?: placeholder,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (place != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (place != null) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = place.kind.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Icon(
            Icons.Rounded.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DepartureChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        label = "departure-chip",
    )
    val content by androidx.compose.animation.animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "departure-chip-text",
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun SavedRoutesSection(
    routes: List<SavedRoute>,
    onRouteClick: (SavedRoute) -> Unit,
    onRemove: (SavedRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(
            text = "Percorsi salvati",
            trailing = if (routes.isEmpty()) null else "${routes.size}",
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        )
        if (routes.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.BookmarkBorder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Nessun percorso salvato", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(1.dp))
                        Text(
                            "Apri un risultato e tocca Salva: lo ritrovi qui per ripartire al volo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            routes.forEach { route ->
                Surface(
                    onClick = { onRouteClick(route) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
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
                        IconButton(onClick = { onRemove(route) }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Rimuovi percorso salvato",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JourneyCard(
    journey: Journey,
    isFastest: Boolean,
    isFewestTransfers: Boolean,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val transitLegs = journey.legs.filter { it.type == LegType.TRANSIT }
    val summary = journey.legs.mapNotNull { leg ->
        when (leg.type) {
            LegType.WALK -> if (leg.walkMeters >= 120) "A piedi ${Formatters.formatDistance(leg.walkMeters)}" else null
            LegType.TRANSIT -> "${leg.lineName} fino a ${leg.toName}"
        }
    }.joinToString(" · ")

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (transitLegs.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.height(30.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("A piedi", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        transitLegs.take(4).forEach { leg ->
                            LineBadge(
                                code = leg.lineCode ?: "",
                                color = leg.lineColor ?: 0xFFD9480F,
                                height = 30.dp,
                                fontSize = 14,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = Formatters.formatDuration(journey.durationSeconds),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "${Formatters.formatClock(journey.departMs)} → ${Formatters.formatClock(journey.arriveMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isFastest) JourneyTag("Più veloce", primary = true)
                if (isFewestTransfers) JourneyTag("Meno cambi", primary = true)
                if (transitLegs.isEmpty()) {
                    JourneyTag("Solo a piedi", primary = false)
                } else if (journey.transfers == 0) {
                    JourneyTag("Dritto", primary = false)
                } else {
                    JourneyTag("${journey.transfers} ${if (journey.transfers == 1) "cambio" else "cambi"}", primary = false)
                }
                if (journey.walkSeconds >= 60) JourneyTag("${Formatters.formatDuration(journey.walkSeconds)} a piedi", primary = false)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleSave, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isSaved) "Rimuovi percorso salvato" else "Salva percorso",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun JourneyTag(text: String, primary: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (primary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (primary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacePickerSheet(
    network: it.atacmerda.app.data.TransitNetwork,
    dataVersion: Int,
    title: String,
    onDismiss: () -> Unit,
    onSelect: (Place) -> Unit,
    searchAddresses: suspend (String) -> List<Place>,
    reverseGeocode: suspend (it.atacmerda.app.data.LatLng) -> Place?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    val localResults = remember(query, dataVersion, network) { network.searchPlaces(query, limit = 80) }
    var remoteResults by remember { mutableStateOf<List<Place>>(emptyList()) }
    var remoteLoading by remember { mutableStateOf(false) }
    var remoteError by remember { mutableStateOf<String?>(null) }
    var locationBusy by remember { mutableStateOf(false) }
    var locationError by remember { mutableStateOf<String?>(null) }

    fun loadCurrentLocation() {
        if (locationBusy) return
        locationBusy = true
        locationError = null
        scope.launch {
            val position = LocationProvider.currentLocation(context)
            if (position == null) {
                locationBusy = false
                locationError = "Posizione non disponibile: attiva il GPS o concedi il permesso."
                return@launch
            }
            val place = reverseGeocode(position) ?: Place(
                id = "current:${"%.5f".format(position.lat)},${"%.5f".format(position.lon)}",
                name = "Posizione corrente",
                subtitle = "Posizione GPS del telefono",
                position = position,
                kind = PlaceKind.CURRENT,
            )
            locationBusy = false
            onSelect(place)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.any { it } || LocationProvider.hasPermission(context)) {
            loadCurrentLocation()
        } else {
            locationError = "Permesso posizione negato: puoi cercare una via, una piazza o una fermata."
        }
    }

    LaunchedEffect(query, dataVersion) {
        val q = query.trim()
        remoteResults = emptyList()
        remoteError = null
        remoteLoading = false
        if (q.length < 2) return@LaunchedEffect
        delay(450)
        remoteLoading = true
        val result = runCatching { searchAddresses(q) }
        remoteLoading = false
        result.onSuccess { list ->
            remoteResults = list.filter { candidate ->
                localResults.none { local ->
                    local.name.equals(candidate.name, ignoreCase = true) &&
                        Geo.distanceMeters(local.position, candidate.position) < 150.0
                }
            }
        }.onFailure {
            remoteError = "Ricerca su strade e piazze non disponibile: controlla la connessione."
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(10.dp))
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Cerca via, piazza, fermata o luogo…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancella ricerca")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                onClick = {
                    if (locationBusy) return@Surface
                    if (LocationProvider.hasPermission(context)) {
                        loadCurrentLocation()
                    } else {
                        permissionLauncher.launch(
                            arrayOf(
                                android.Manifest.permission.ACCESS_FINE_LOCATION,
                                android.Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                    }
                },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (locationBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Rounded.MyLocation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (locationBusy) "Recupero posizione…" else "Usa la posizione corrente",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "GPS del telefono, solo per questo percorso",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            if (locationError != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = locationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 430.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(localResults, key = { "local-${it.id}" }) { place ->
                    PlacePickerRow(place = place, onClick = { onSelect(place) })
                }
                if (remoteLoading || remoteResults.isNotEmpty()) {
                    item(key = "remote-header") {
                        SectionLabel(
                            text = "Strade e piazze",
                            trailing = if (remoteLoading) "ricerca…" else "${remoteResults.size}",
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                        )
                    }
                }
                items(remoteResults, key = { "remote-${it.id}" }) { place ->
                    PlacePickerRow(place = place, onClick = { onSelect(place) })
                }
                if (localResults.isEmpty() && remoteResults.isEmpty() && !remoteLoading) {
                    item(key = "empty") {
                        Text(
                            text = if (remoteError != null || query.trim().length >= 2) {
                                remoteError ?: "Nessun luogo, via o fermata trovati."
                            } else {
                                "Nessun luogo o fermata trovati."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacePickerRow(place: Place, onClick: () -> Unit) {
    val isStop = place.kind == PlaceKind.STOP
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = if (isStop) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isStop) Icons.Rounded.NearMe else Icons.Rounded.Place,
                    contentDescription = null,
                    tint = if (isStop) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = place.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = place.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = place.kind.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun SheetHandle() {
    Box(
        Modifier
            .padding(top = 10.dp, bottom = 10.dp)
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneyDetailSheet(
    journey: Journey,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val transitLegs = journey.legs.filter { it.type == LegType.TRANSIT }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${journey.origin.name} → ${journey.destination.name}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "${Formatters.formatClock(journey.departMs)} → ${Formatters.formatClock(journey.arriveMs)} · ${if (transitLegs.isEmpty()) "solo a piedi" else if (journey.transfers == 0) "diretto" else "${journey.transfers} ${if (journey.transfers == 1) "cambio" else "cambi"}"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Formatters.formatDuration(journey.durationSeconds),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                transitLegs.take(4).forEach { leg ->
                    LineBadge(code = leg.lineCode ?: "", color = leg.lineColor ?: 0xFFD9480F, height = 28.dp, fontSize = 13)
                }
                if (journey.walkMeters > 0) {
                    JourneyTag("${Formatters.formatDistance(journey.walkMeters)} a piedi", primary = false)
                }
            }
            Spacer(Modifier.height(16.dp))
            SoftDivider()
            Spacer(Modifier.height(16.dp))
            JourneyTimeline(journey)
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onToggleSave,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.height(54.dp),
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSaved) "Salvato" else "Salva")
                }
                PrimaryCta(
                    text = "Avvia navigazione",
                    onClick = onStart,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Chiudi")
            }
        }
    }
}

private val WalkRailColor = Color(0xFF9AA0A6)

private sealed interface TimelineEntry {
    data class LegEntry(val leg: JourneyLeg) : TimelineEntry
    data class WaitEntry(val waitMs: Long, val departMs: Long) : TimelineEntry
}

@Composable
fun JourneyTimeline(journey: Journey) {
    val entries = remember(journey.id, journey.legs) {
        buildList {
            journey.legs.forEachIndexed { index, leg ->
                if (index > 0) {
                    val waitMs = leg.departMs - journey.legs[index - 1].arriveMs
                    if (waitMs >= 60_000L) {
                        add(TimelineEntry.WaitEntry(waitMs, journey.legs[index - 1].arriveMs))
                    }
                }
                add(TimelineEntry.LegEntry(leg))
            }
        }
    }
    Column {
        entries.forEachIndexed { index, entry ->
            val isFirst = index == 0
            val isLast = index == entries.lastIndex
            when (entry) {
                is TimelineEntry.WaitEntry -> WaitRow(
                    waitMs = entry.waitMs,
                    departMs = entry.departMs,
                    isFirst = isFirst,
                    isLast = isLast,
                )
                is TimelineEntry.LegEntry -> TimelineLegRow(
                    leg = entry.leg,
                    isFirst = isFirst,
                    isLast = isLast,
                )
            }
        }
    }
}

/** Vertical connector behind the timeline icons: gray for walks, line colour for rides. */
@Composable
private fun TimelineRail(
    color: Color,
    drawTop: Boolean,
    drawBottom: Boolean,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(Modifier.matchParentSize()) {
            val x = size.width / 2f
            val centerY = 17.dp.toPx()
            val top = if (drawTop) 0f else centerY
            val bottom = if (drawBottom) size.height else centerY
            if (bottom > top) {
                drawLine(
                    color = color,
                    start = Offset(x, top),
                    end = Offset(x, bottom),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        content()
    }
}

@Composable
private fun WaitRow(waitMs: Long, departMs: Long, isFirst: Boolean, isLast: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = Formatters.formatClock(departMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier
                .width(42.dp)
                .padding(top = 1.dp),
        )
        TimelineRail(color = WalkRailColor, drawTop = !isFirst, drawBottom = !isLast) {
            Icon(
                Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(16.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Attesa ${Formatters.formatDuration((waitMs / 1000L).toInt())}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun TimelineLegRow(leg: JourneyLeg, isFirst: Boolean, isLast: Boolean) {
    val railColor = when (leg.type) {
        LegType.TRANSIT -> Color(leg.lineColor ?: 0xFFD9480F)
        LegType.WALK -> WalkRailColor
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .width(42.dp)
                .padding(top = 1.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = Formatters.formatClock(leg.departMs),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = Formatters.formatClock(leg.arriveMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TimelineRail(color = railColor, drawTop = !isFirst, drawBottom = !isLast) {
            when (leg.type) {
                LegType.TRANSIT -> LineBadge(
                    code = leg.lineCode ?: "",
                    color = leg.lineColor ?: 0xFFD9480F,
                    height = 34.dp,
                    fontSize = 15,
                )
                LegType.WALK -> Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.DirectionsWalk,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            when (leg.type) {
                LegType.TRANSIT -> {
                    Text(
                        text = "${leg.lineName} · dir. ${leg.headsign}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${leg.fromName} → ${leg.toName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${(leg.stops.size - 1).coerceAtLeast(0)} fermate · ${Formatters.formatDuration(((leg.arriveMs - leg.departMs) / 1000L).toInt())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (leg.stops.size > 2) {
                        Spacer(Modifier.height(3.dp))
                        val preview = leg.stops.take(4).joinToString(" → ") { it.name } + if (leg.stops.size > 4) " → …" else ""
                        Text(
                            text = preview,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                LegType.WALK -> {
                    Text(
                        text = "A piedi · ${Formatters.formatDistance(leg.walkMeters)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (leg.fromName == leg.toName) "A piedi fino a ${leg.toName}" else "${leg.fromName} → ${leg.toName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = Formatters.formatDuration(((leg.arriveMs - leg.departMs) / 1000L).toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
