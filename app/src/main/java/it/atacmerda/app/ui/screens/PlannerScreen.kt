package it.atacmerda.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.atacmerda.app.data.DemoNetwork
import it.atacmerda.app.data.Formatters
import it.atacmerda.app.data.Journey
import it.atacmerda.app.data.JourneyLeg
import it.atacmerda.app.data.LegType
import it.atacmerda.app.data.Place
import it.atacmerda.app.data.PlaceKind
import it.atacmerda.app.ui.PlannerUiState
import it.atacmerda.app.ui.TransitViewModel
import it.atacmerda.app.ui.components.DemoChip
import it.atacmerda.app.ui.components.EmptyState
import it.atacmerda.app.ui.components.LineBadge
import it.atacmerda.app.ui.components.PrimaryCta
import it.atacmerda.app.ui.components.SectionLabel
import it.atacmerda.app.ui.components.SoftDivider
import it.atacmerda.app.ui.theme.BrandGold

private enum class PickerTarget { ORIGIN, DESTINATION }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(
    vm: TransitViewModel,
    onNavigateToNavigation: () -> Unit,
) {
    val state by vm.planner.collectAsStateWithLifecycle()
    val data by vm.dataState.collectAsStateWithLifecycle()
    val isDemo = !data.source.isReal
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
                    Spacer(Modifier.width(8.dp))
                    DemoChip()
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Dimmi dove vai: al resto penso io",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
            item(key = "suggestions") {
                QuickSuggestions(
                    onPick = { originId, destinationId -> vm.planQuick(originId, destinationId) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        } else {
            item(key = "results-title") {
                SectionLabel(
                    text = "Percorsi consigliati",
                    trailing = (if (isDemo) "orari demo" else "orari GTFS").let { label -> if (state.journeys.isEmpty()) label else "${state.journeys.size} opzioni · $label" },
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
                text = if (isDemo) "Percorsi calcolati sul telefono con orari dimostrativi: nessun ritardo reale applicato. I tempi a piedi sono stime." else "Percorsi calcolati sul telefono con gli orari GTFS del feed aperto: i ritardi non sono applicati al piano. I tempi a piedi sono stime.",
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
        )
    }

    if (detailJourney != null) {
        JourneyDetailSheet(
            journey = detailJourney,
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
                            text = if (place.kind == PlaceKind.LANDMARK) "Luogo" else "Fermata",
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

private data class QuickRoute(val originId: String, val destinationId: String, val label: String, val caption: String)

private val quickRoutes = listOf(
    QuickRoute("lm-venezia", "lm-colosseo", "Piazza Venezia → Colosseo", "Centro storico in pochi minuti"),
    QuickRoute("lm-termini", "lm-san-pietro", "Roma Termini → San Pietro", "Bus 64, 40 o metro + a piedi"),
    QuickRoute("lm-trastevere", "lm-eur", "Trastevere → EUR", "Tram, metro e bus"),
    QuickRoute("lm-venezia", "lm-cinecitta", "Piazza Venezia → Cinecittà", "Attraversa la città con la Metro A"),
)

@Composable
private fun QuickSuggestions(
    onPick: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(
            text = "Prova subito",
            trailing = "tocca un percorso",
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
        )
        quickRoutes.forEach { route ->
            Surface(
                onClick = { onPick(route.originId, route.destinationId) },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.NorthEast,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(route.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(1.dp))
                        Text(route.caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(query, dataVersion, network) { network.searchPlaces(query, limit = 80) }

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
                placeholder = { Text("Cerca fermata, linea o luogo…") },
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
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 470.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(results, key = { it.id }) { place ->
                    PlacePickerRow(place = place, onClick = { onSelect(place) })
                }
                if (results.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = "Nessun luogo o fermata trovati.",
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
            text = if (isStop) "Fermata" else "Luogo",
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
            PrimaryCta(
                text = "Avvia navigazione",
                onClick = onStart,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Chiudi")
            }
        }
    }
}

@Composable
fun JourneyTimeline(journey: Journey) {
    Column {
        journey.legs.forEachIndexed { index, leg ->
            if (index > 0) {
                val waitMs = leg.departMs - journey.legs[index - 1].arriveMs
                if (waitMs >= 60_000L) {
                    WaitRow(waitMs = waitMs, departMs = journey.legs[index - 1].arriveMs)
                }
            }
            TimelineLegRow(leg = leg)
        }
    }
}

@Composable
private fun WaitRow(waitMs: Long, departMs: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = Formatters.formatClock(departMs),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.width(42.dp),
        )
        Box(Modifier.width(46.dp), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = "Attesa ${Formatters.formatDuration((waitMs / 1000L).toInt())}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TimelineLegRow(leg: JourneyLeg) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(42.dp), horizontalAlignment = Alignment.Start) {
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
        Box(Modifier.width(46.dp), contentAlignment = Alignment.TopCenter) {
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
