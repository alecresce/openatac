package it.atacmerda.app.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import it.atacmerda.app.data.ApkDownloadManager
import it.atacmerda.app.data.AppSettings
import it.atacmerda.app.data.Arrival
import it.atacmerda.app.data.DemoDataSource
import it.atacmerda.app.data.DemoNetwork
import it.atacmerda.app.data.Favorites
import it.atacmerda.app.data.FavoritesRepository
import it.atacmerda.app.data.InstallerState
import it.atacmerda.app.data.Journey
import it.atacmerda.app.data.LineDirection
import it.atacmerda.app.data.LoadedNetwork
import it.atacmerda.app.data.NearbyStop
import it.atacmerda.app.data.Place
import it.atacmerda.app.data.RealDataSource
import it.atacmerda.app.data.RealTransitEngine
import it.atacmerda.app.data.RealtimeRepository
import it.atacmerda.app.data.SettingsRepository
import it.atacmerda.app.data.SnapshotInfo
import it.atacmerda.app.data.SnapshotRepository
import it.atacmerda.app.data.ThemeMode
import it.atacmerda.app.data.TransitDataSource
import it.atacmerda.app.data.TransitEngine
import it.atacmerda.app.data.TransitLine
import it.atacmerda.app.data.TransitNetwork
import it.atacmerda.app.data.TransitStop
import it.atacmerda.app.data.UpdateChecker
import it.atacmerda.app.data.UpdateScheduler
import it.atacmerda.app.data.VehicleOnMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class PlannerUiState(
    val origin: Place = DemoNetwork.landmarks.first(),
    val destination: Place? = null,
    val departureOffsetMinutes: Int = 0,
    val journeys: List<Journey> = emptyList(),
    val selectedJourneyId: String? = null,
    val activeJourney: Journey? = null,
    val navigationStepIndex: Int = 0,
    val hasSearched: Boolean = false,
)

@Immutable
data class DataUiState(
    val source: TransitDataSource = DemoDataSource(),
    val version: Int = 0,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val realtimeActive: Boolean = false,
    val info: SnapshotInfo? = null,
    val message: String? = null,
)

class TransitViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val settingsRepository = SettingsRepository(app)
    private val snapshotRepository = SnapshotRepository(app)
    private val realtimeRepository = RealtimeRepository()
    private val apkDownloadManager = ApkDownloadManager(app)
    private val favoritesRepository = FavoritesRepository(app)

    private val demoSource: TransitDataSource = DemoDataSource()
    private val _dataState = MutableStateFlow(DataUiState())
    val dataState: StateFlow<DataUiState> = _dataState.asStateFlow()

    /** Current network/engine; reading dataState in each screen with data.version keeps these fresh. */
    val network: TransitNetwork get() = _dataState.value.source.network
    val engine: TransitEngine get() = _dataState.value.source.engine

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _checkingUpdate = MutableStateFlow(false)
    val checkingUpdate: StateFlow<Boolean> = _checkingUpdate.asStateFlow()

    val installerState: StateFlow<InstallerState> = apkDownloadManager.state

    private var realtimeJob: Job? = null
    private var lastUseRealData: Boolean? = null
    private var firstSettingsEmission = true

    /**
     * One clock for the whole app. It ticks once per second only while at least one screen is
     * collecting it, and pauses shortly after the app goes to the background.
     */
    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1000L)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), System.currentTimeMillis())

    val favorites: StateFlow<Favorites> = favoritesRepository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), Favorites())

    private val _planner = MutableStateFlow(PlannerUiState())
    val planner: StateFlow<PlannerUiState> = _planner.asStateFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settings.collectLatest { prefs ->
                if (firstSettingsEmission) {
                    firstSettingsEmission = false
                    UpdateScheduler.syncPeriodic(app, prefs.autoUpdateCheck)
                    if (prefs.autoUpdateCheck) UpdateScheduler.maybeCheckOnStartup(app)
                }
                if (lastUseRealData != prefs.useRealData) {
                    lastUseRealData = prefs.useRealData
                    applyDataMode(prefs.useRealData)
                }
            }
        }
    }

    // ------------------------------------------------------------------ data source

    private fun applyDataMode(useReal: Boolean) {
        realtimeJob?.cancel()
        realtimeJob = null
        if (!useReal) {
            _dataState.update {
                it.copy(
                    source = demoSource,
                    version = it.version + 1,
                    loading = false,
                    refreshing = false,
                    realtimeActive = false,
                    info = null,
                    message = null,
                )
            }
            resetPlannerForNetwork()
            return
        }
        _dataState.update { it.copy(loading = true, message = null) }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { snapshotRepository.loadLocal() } }
            if (lastUseRealData != true) return@launch
            loaded.onSuccess { local ->
                installRealSource(local)
                // Then try a silent update from GitHub Pages (if configured).
                refreshSnapshotInternal(manual = false, currentMd5 = local.info.md5)
            }.onFailure { error ->
                _dataState.update {
                    it.copy(
                        source = demoSource,
                        version = it.version + 1,
                        loading = false,
                        realtimeActive = false,
                        info = null,
                        message = "Dati reali non disponibili, uso la demo: ${error.message ?: "errore"}",
                    )
                }
                resetPlannerForNetwork()
            }
        }
    }

    private fun installRealSource(loaded: LoadedNetwork) {
        val realEngine = RealTransitEngine(loaded.network)
        val realSource = RealDataSource(loaded.network, realEngine, loaded.info)
        _dataState.update {
            it.copy(
                source = realSource,
                version = it.version + 1,
                loading = false,
                refreshing = false,
                realtimeActive = false,
                info = loaded.info,
                message = null,
            )
        }
        resetPlannerForNetwork()
        startRealtime(realEngine)
    }

    private suspend fun refreshSnapshotInternal(manual: Boolean, currentMd5: String?) {
        if (!snapshotRepository.remoteConfigured) {
            if (manual) {
                _dataState.update {
                    it.copy(
                        refreshing = false,
                        message = "Aggiornamento automatico non configurato: i dati inclusi nell'app restano validi.",
                    )
                }
            }
            return
        }
        _dataState.update { it.copy(refreshing = true) }
        val refreshed = withContext(Dispatchers.IO) { snapshotRepository.refreshFromRemote(currentMd5) }
        if (lastUseRealData != true) return
        if (refreshed != null) {
            realtimeJob?.cancel()
            installRealSource(refreshed)
            _dataState.update { it.copy(message = "Dati di rete aggiornati da GitHub Pages.") }
        } else {
            _dataState.update {
                it.copy(
                    refreshing = false,
                    message = if (manual) "I dati di rete sono già aggiornati." else it.message,
                )
            }
        }
    }

    /** Manual "Aggiorna dati" action in Settings. */
    fun refreshDataNow() {
        val current = _dataState.value
        if (!current.source.isReal) {
            applyDataModeIfEnabled()
            return
        }
        if (current.refreshing) return
        viewModelScope.launch { refreshSnapshotInternal(manual = true, currentMd5 = current.info?.md5) }
    }

    private fun applyDataModeIfEnabled() {
        val useReal = settings.value.useRealData
        if (useReal) applyDataMode(true)
    }

    private fun startRealtime(engine: RealTransitEngine) {
        realtimeJob?.cancel()
        realtimeJob = viewModelScope.launch {
            var lastSuccessMs = 0L
            while (isActive) {
                val current = (_dataState.value.source as? RealDataSource)?.realEngine
                if (current !== engine) break
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        realtimeRepository.fetch().onSuccess { engine.updateRealtime(it) }
                        engine.realtimeActive
                    }
                }
                val active = result.getOrDefault(false)
                val data = _dataState.value
                if ((data.source as? RealDataSource)?.realEngine === engine) {
                    val nowMs = System.currentTimeMillis()
                    val message = if (!active && (lastSuccessMs == 0L || nowMs - lastSuccessMs > 5 * 60_000L)) {
                        "Feed real-time non raggiungibile: orari programmati."
                    } else data.message
                    if (active) lastSuccessMs = nowMs
                    if (data.realtimeActive != active || data.message != message) {
                        _dataState.update { it.copy(realtimeActive = active, message = message) }
                    }
                }
                delay(30_000L)
            }
        }
    }

    private fun resetPlannerForNetwork() {
        val origin = network.landmarks.firstOrNull() ?: DemoNetwork.landmarks.first()
        _planner.update {
            PlannerUiState(origin = origin, departureOffsetMinutes = it.departureOffsetMinutes)
        }
    }

    // ------------------------------------------------------------------ settings

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setAutoUpdateCheck(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoUpdateCheck(enabled)
            UpdateScheduler.syncPeriodic(app, enabled)
            if (enabled) UpdateScheduler.maybeCheckOnStartup(app)
        }
    }

    fun setUseRealData(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setUseRealData(enabled) }
    }

    // ------------------------------------------------------------------ updates

    fun checkForUpdatesNow() {
        if (_checkingUpdate.value) return
        viewModelScope.launch {
            _checkingUpdate.value = true
            withContext(Dispatchers.IO) {
                runCatching { UpdateChecker(app, settingsRepository).check() }
            }
            _checkingUpdate.value = false
        }
    }

    fun downloadUpdate() {
        val update = settings.value.availableUpdate ?: return
        apkDownloadManager.start(update)
    }

    fun installUpdate() = apkDownloadManager.install()

    fun refreshDownloadProgress() = apkDownloadManager.refreshProgress()

    fun resetInstallerState() = apkDownloadManager.reset()

    // ------------------------------------------------------------------ favorites & catalog

    fun toggleStopFavorite(stopId: String) {
        viewModelScope.launch { favoritesRepository.toggleStop(stopId) }
    }

    fun toggleLineFavorite(lineId: String) {
        viewModelScope.launch { favoritesRepository.toggleLine(lineId) }
    }

    fun stop(stopId: String): TransitStop? = network.stopsById[stopId]

    fun line(lineId: String): TransitLine? = network.linesById[lineId]

    fun direction(lineId: String, directionIndex: Int): LineDirection? = network.linesById[lineId]?.directions?.getOrNull(directionIndex)

    fun arrivals(stopId: String, nowMs: Long): List<Arrival> = engine.arrivalsAt(stopId, nowMs)

    fun nearby(nowMs: Long): List<NearbyStop> = engine.nearbyStops(network.demoPosition, nowMs)

    fun vehicles(lineId: String, directionIndex: Int, nowMs: Long): List<VehicleOnMap> =
        engine.vehiclesForLine(lineId, directionIndex, nowMs)

    // ------------------------------------------------------------------ planner

    fun setOrigin(place: Place) {
        _planner.update { it.copy(origin = place, journeys = emptyList(), selectedJourneyId = null, hasSearched = false) }
    }

    fun setDestination(place: Place) {
        _planner.update { it.copy(destination = place, journeys = emptyList(), selectedJourneyId = null, hasSearched = false) }
    }

    fun swapPlaces() {
        _planner.update { state ->
            val destination = state.destination ?: return@update state
            state.copy(
                origin = destination,
                destination = state.origin,
                journeys = emptyList(),
                selectedJourneyId = null,
                hasSearched = false,
            )
        }
    }

    fun setDepartureOffset(minutes: Int) {
        _planner.update { it.copy(departureOffsetMinutes = minutes) }
    }

    fun planQuick(originId: String, destinationId: String, offsetMinutes: Int = 0) {
        val origin = network.defaultPlace(originId) ?: return
        val destination = network.defaultPlace(destinationId) ?: return
        _planner.update {
            it.copy(origin = origin, destination = destination, departureOffsetMinutes = offsetMinutes)
        }
        plan()
    }

    fun plan() {
        val state = _planner.value
        val destination = state.destination ?: return
        val journeys = engine.planJourneys(
            origin = state.origin,
            destination = destination,
            nowMs = System.currentTimeMillis(),
            departureOffsetSeconds = state.departureOffsetMinutes * 60,
        )
        _planner.update {
            it.copy(
                journeys = journeys,
                selectedJourneyId = journeys.firstOrNull()?.id,
                hasSearched = true,
                activeJourney = null,
                navigationStepIndex = 0,
            )
        }
    }

    fun selectJourney(journeyId: String?) {
        _planner.update { it.copy(selectedJourneyId = journeyId) }
    }

    fun startNavigation(journey: Journey) {
        _planner.update {
            it.copy(
                selectedJourneyId = journey.id,
                activeJourney = journey,
                navigationStepIndex = 0,
            )
        }
    }

    fun nextNavigationStep() {
        _planner.update { state ->
            val journey = state.activeJourney ?: return@update state
            state.copy(navigationStepIndex = (state.navigationStepIndex + 1).coerceAtMost(journey.legs.lastIndex))
        }
    }

    fun previousNavigationStep() {
        _planner.update { state ->
            state.copy(navigationStepIndex = (state.navigationStepIndex - 1).coerceAtLeast(0))
        }
    }

    fun endNavigation() {
        _planner.update { it.copy(activeJourney = null, navigationStepIndex = 0) }
    }

    val favoritesCount: StateFlow<Int> = favorites.map { it.stopIds.size + it.lineIds.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    override fun onCleared() {
        realtimeJob?.cancel()
        apkDownloadManager.release()
        super.onCleared()
    }
}
