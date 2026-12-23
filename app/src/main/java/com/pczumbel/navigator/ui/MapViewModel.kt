package com.pczumbel.navigator.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.coordinates
import com.pczumbel.navigator.data.CatalogueCave
import com.pczumbel.navigator.data.Cave
import com.pczumbel.navigator.data.CaveSearchIndex
import com.pczumbel.navigator.data.EventEntity
import com.pczumbel.navigator.data.RoutePlan
import com.pczumbel.navigator.data.RouteService
import com.pczumbel.navigator.data.haversineMetres
import com.pczumbel.navigator.map.CLUSTER_BELOW_ZOOM
import com.pczumbel.navigator.map.CameraState
import com.pczumbel.navigator.map.LayerSource
import com.pczumbel.navigator.map.MapLayers
import com.pczumbel.navigator.map.MapyKey
import com.pczumbel.navigator.map.ScaleMode
import com.pczumbel.navigator.plural
import com.pczumbel.navigator.reason
import com.pczumbel.navigator.route.TourSolver
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.TilePack
import com.pczumbel.navigator.tiles.TilePackDownloader
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint

/**
 * Three-state locate button, matching what every map app trains users to expect:
 * off → centred and following → following with the map turned to face your heading.
 */
enum class LocateMode { OFF, FOLLOW, FOLLOW_ROTATE }

/** Somewhere the map should move to, once it is on screen. */
sealed interface MapMove {
    data class Centre(val lat: Double, val lon: Double, val minZoom: Double? = null) : MapMove
    data class Frame(val box: BoundingBox) : MapMove
}

/**
 * Everything about the map that must outlive the map *view*: switching tabs destroys the
 * MapView, but not the route being planned, the open cave or a running fetch. Shared by the
 * whole activity, so other tabs can send the map somewhere ([showCave], [openPlannerTo]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val container = app.appContainer
    private val caveRepo = container.caves
    private val eventRepo = container.events
    private val layerPrefs = container.layerPrefs
    val settings = container.settings

    // ---- camera and position ---------------------------------------------------------------
    var camera by mutableStateOf(
        saved.get<DoubleArray>(KEY_CAMERA)?.let { CameraState(it[0], it[1], it[2]) } ?: CameraState.Default,
    )
        private set

    fun onCameraChanged(state: CameraState) {
        camera = state
        saved[KEY_CAMERA] = doubleArrayOf(state.lat, state.lon, state.zoom)
    }

    /** Consumed by MapScreen, which clears it after moving. */
    var pendingMove by mutableStateOf<MapMove?>(null)
    var locateMode by mutableStateOf(LocateMode.OFF)
    var lastFix by mutableStateOf<Location?>(null)
    var hasLocationPermission by mutableStateOf(
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED,
    )

    private fun fixPoint(): GeoPoint? = lastFix?.let { GeoPoint(it.latitude, it.longitude) }

    // ---- caves -----------------------------------------------------------------------------
    var selectedCave by mutableStateOf<Cave?>(null)
        private set
    var cavesVisible by mutableStateOf(layerPrefs.cavesVisible)
        private set
    var fetchingCaves by mutableStateOf(false)
        private set

    /** The transient line at the bottom of the map. */
    var message by mutableStateOf<String?>(null)

    /** Every entrance on the map, ready to search; null until the catalogue has loaded. */
    val searchIndex: StateFlow<CaveSearchIndex?> = container.catalogue.caves
        .map { caves ->
            caves?.let {
                val names = HashMap<Long, String>()
                for (c in it) if (c.inRegister) c.entrances.forEach { e -> names[e.id] = c.name }
                CaveSearchIndex(it.flatMap(CatalogueCave::entrances), names)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun select(cave: Cave?) {
        selectedCave = cave
        // Closing the sheet, however it happens, also ends the event-point focus.
        if (cave == null) focusedEventPointId = null
    }

    fun toggleCavesVisible() {
        cavesVisible = !cavesVisible
        layerPrefs.cavesVisible = cavesVisible
    }

    /** Select a cave and bring the map to it, close enough that it isn't inside a cluster. */
    fun showCave(cave: Cave) {
        if (locateMode != LocateMode.OFF) locateMode = LocateMode.OFF
        focusedEventPointId = null
        selectedCave = cave
        pendingMove = MapMove.Centre(cave.lat, cave.lon, minZoom = CLUSTER_BELOW_ZOOM + 1.0)
    }

    /** All entrances in view, with the main one open. */
    fun showCave(cave: CatalogueCave) {
        val main = cave.mainEntrance ?: return
        showCave(main)
        if (cave.entrances.size > 1) {
            pendingMove = MapMove.Frame(
                BoundingBox.fromGeoPointsSafe(cave.entrances.map { GeoPoint(it.lat, it.lon) }).increaseByScale(1.6f),
            )
        }
    }

    fun fetchCavesIn(box: BoundingBox) {
        if (fetchingCaves) return
        fetchingCaves = true
        message = str(R.string.fetching_view)
        viewModelScope.launch {
            val result = caveRepo.downloadArea(box, System.currentTimeMillis())
            fetchingCaves = false
            message = result.fold(
                onSuccess = { str(R.string.fetched_view, it) },
                onFailure = { str(R.string.fetch_failed, it.reason()) },
            )
        }
    }

    /** Positions from OSM and the list from the register. Either can fail without the other. */
    fun updateCaveData() {
        if (fetchingCaves) return
        fetchingCaves = true
        viewModelScope.launch {
            message = str(R.string.fetching_register)
            val listed = container.register.refresh()
            val mapped = caveRepo.downloadHungary(System.currentTimeMillis()) { message = it }
            fetchingCaves = false
            message = listOf(
                listed.fold({ str(R.string.register_count, it) }, { str(R.string.register_failed, it.reason()) }),
                mapped.fold({ str(R.string.positions_count, it) }, { str(R.string.positions_failed, it.reason()) }),
            ).joinToString("\n")
        }
    }

    // ---- expedition caves --------------------------------------------------------------------
    val expedition = container.expedition.synced
    var syncingExpedition by mutableStateOf(false)
        private set
    var expeditionError by mutableStateOf<String?>(null)
        private set

    /** The first download also switches the caves on: that is what it's for. */
    fun syncExpedition() {
        if (syncingExpedition) return
        syncingExpedition = true
        expeditionError = null
        viewModelScope.launch {
            val first = !container.expedition.hasData()
            container.expedition.sync()
                .onSuccess { if (first) settings.expeditionCaves.set(true) }
                .onFailure { expeditionError = str(R.string.hse_failed, it.reason()) }
            syncingExpedition = false
        }
    }

    // ---- logbook ---------------------------------------------------------------------------
    private val logbook = container.logbook
    val visits = logbook.visits.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val wishes = logbook.wishes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val positions = logbook.positions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun toggleWish(keys: List<String>, name: String) {
        val wished = wishes.value.any { it.caveKey in keys }
        viewModelScope.launch { logbook.setWish(keys, name, !wished) }
    }

    // ---- layers and downloads --------------------------------------------------------------
    var scaleMode by mutableStateOf(layerPrefs.scaleMode)
        private set

    fun chooseScale(mode: ScaleMode) {
        scaleMode = mode
        layerPrefs.scaleMode = mode
    }

    /** Not remembered: the app always opens on the 2D map. */
    var show3d by mutableStateOf(false)

    var baseLayer by mutableStateOf(layerPrefs.base())
        private set
    var overlayLayers by mutableStateOf(layerPrefs.overlays())
        private set
    val downloader = TilePackDownloader()

    fun chooseBase(layer: LayerSource) {
        baseLayer = layer
        layerPrefs.baseId = layer.id
    }

    fun setOverlay(layer: LayerSource, on: Boolean) {
        overlayLayers = overlayLayers.filterNot { it.id == layer.id } + if (on) listOf(layer) else emptyList()
        layerPrefs.overlayIds = overlayLayers.map { it.id }
    }

    /** Blank removes the key, and falls back to a layer that works without one. */
    fun saveMapyKey(key: String) {
        MapyKey.value = key
        layerPrefs.mapyApiKey = key
        if (key.isEmpty()) {
            if (baseLayer.id == MapLayers.MAPY_OUTDOOR.id) chooseBase(MapLayers.OPEN_TOPO)
            message = str(R.string.mapy_key_removed)
        } else {
            chooseBase(MapLayers.MAPY_OUTDOOR)
            message = str(R.string.mapy_key_saved)
        }
    }

    fun downloadArea(name: String, box: BoundingBox, zoomMin: Int, zoomMax: Int) {
        val queue = downloader.downloadableOf(listOf(baseLayer) + overlayLayers)
        val label = name.ifBlank { str(R.string.area_name, coordinates(camera.lat, camera.lon, 3)) }
        downloader.start(getApplication(), queue, box, zoomMin, zoomMax) { tiles ->
            viewModelScope.launch {
                container.tilePacks.add(
                    TilePack(
                        id = UUID.randomUUID().toString(),
                        name = label,
                        north = box.latNorth,
                        south = box.latSouth,
                        east = box.lonEast,
                        west = box.lonWest,
                        zoomMin = zoomMin,
                        zoomMax = zoomMax,
                        tileCount = tiles,
                        createdAtEpochMs = System.currentTimeMillis(),
                        sourceName = queue.joinToString(" + ") { it.label },
                    ),
                )
            }
        }
    }

    // ---- directions ------------------------------------------------------------------------
    var plannerOpen by mutableStateOf(false)
        private set
    var plannerCollapsed by mutableStateOf(false)

    /** Position in the list is the role: first = start, last = end. */
    var waypoints by mutableStateOf(listOf(Waypoint.MyLocation, Waypoint.Unset))
        private set
    var route by mutableStateOf<RoutePlan?>(null)
        private set
    var routing by mutableStateOf(false)
        private set

    /** Shown in the planner until the next attempt or edit. */
    var routeError by mutableStateOf<String?>(null)
        private set
    private var routeJob: Job? = null

    fun cancelRouting() {
        routeJob?.cancel()
        routing = false
    }

    // Any edit to the waypoints invalidates the drawn route; a stale line that no longer
    // matches the list is worse than none.
    fun editWaypoints(change: (List<Waypoint>) -> List<Waypoint>) {
        cancelRouting()
        waypoints = change(waypoints)
        route = null
        routeError = null
    }

    fun togglePlanner() {
        if (plannerOpen) {
            plannerCollapsed = !plannerCollapsed
        } else {
            plannerOpen = true
            plannerCollapsed = false
        }
    }

    fun closePlanner() {
        cancelRouting()
        plannerOpen = false
        route = null
        routeError = null
    }

    fun openPlannerTo(cave: Cave) {
        editWaypoints {
            listOf(
                if (hasLocationPermission) Waypoint.MyLocation else Waypoint.Unset,
                Waypoint.CavePoint(cave),
            )
        }
        plannerOpen = true
        plannerCollapsed = false
    }

    /** From a cave card while planning: fill the end if it's empty, else insert before it. */
    fun addCaveToRoute(cave: Cave) = editWaypoints { list ->
        if (list.last() == Waypoint.Unset) {
            list.dropLast(1) + Waypoint.CavePoint(cave)
        } else {
            list.dropLast(1) + Waypoint.CavePoint(cave) + list.last()
        }
    }

    fun resolvedWaypoints(): List<GeoPoint?> = waypoints.map { it.resolve(fixPoint()) }

    fun computeRoute() {
        val points = resolvedWaypoints()
        if (points.any { it == null }) {
            message = if (waypoints.contains(Waypoint.MyLocation) && lastFix == null) {
                str(R.string.no_fix_for_route)
            } else {
                str(R.string.set_every_point)
            }
            return
        }
        cancelRouting()
        routing = true
        routeError = null
        // Editing or closing the planner cancels this, so a result always answers the current list.
        routeJob = viewModelScope.launch {
            val result = RouteService.route(points.filterNotNull())
            routing = false
            result.fold(
                onSuccess = {
                    route = it
                    // Follow mode would immediately drag the map back to you and off the route.
                    locateMode = LocateMode.OFF
                    // Frame the whole route so a long multi-stop plan is visible at once.
                    pendingMove = MapMove.Frame(BoundingBox.fromGeoPointsSafe(it.points).increaseByScale(1.3f))
                },
                onFailure = {
                    route = null
                    routeError = it.reason(R.string.route_failed)
                },
            )
        }
    }

    // ---- competition mode ------------------------------------------------------------------
    // One event at a time is "active"; while it is, the map shows only its points.
    private val activeId = MutableStateFlow(eventRepo.activeEventId)
    val activeEventId: StateFlow<Long?> get() = activeId
    val activeEvent = activeId
        .flatMapLatest { id -> id?.let { eventRepo.event(it) } ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val eventPoints = activeId
        .flatMapLatest { id -> id?.let { eventRepo.points(it) } ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    var focusedEventPointId by mutableStateOf<Long?>(null)

    fun setActiveEvent(id: Long?) {
        eventRepo.activeEventId = id
        activeId.value = id
        focusedEventPointId = null
        if (id == null) return
        selectedCave = null
        viewModelScope.launch {
            val pts = eventRepo.points(id).first().map { GeoPoint(it.lat, it.lon) }
            if (pts.size == 1) {
                pendingMove = MapMove.Centre(pts[0].latitude, pts[0].longitude)
            } else if (pts.size > 1) {
                pendingMove = MapMove.Frame(BoundingBox.fromGeoPointsSafe(pts).increaseByScale(1.4f))
            }
        }
    }

    /**
     * Shortest order through every unvisited point, then a real hiking route along it.
     *
     * Where it starts: before anything is visited, from the event's start spot; once you've
     * visited something you're mid-course, so from where you are now. Ordering uses straight-line
     * distances (instant), and only the chosen order is routed — routing every pair of 30 points
     * would be 435 routes, minutes on a phone.
     */
    fun planEventRoute() {
        val event = activeEvent.value ?: return
        val points = eventPoints.value
        val todo = points.filterNot { it.visited }
        if (todo.isEmpty()) {
            message = str(R.string.all_points_visited)
            return
        }
        val fixedStart = if (event.startKind == EventEntity.START_POINT && event.startLat != null && event.startLon != null) {
            GeoPoint(event.startLat, event.startLon)
        } else {
            null
        }
        val fromHere = points.any { it.visited } || fixedStart == null
        val start = if (fromHere) fixPoint() else fixedStart
        if (start == null) {
            message = str(R.string.no_fix_for_event)
            return
        }
        val end = if (event.finishAtStart) fixedStart ?: start else null

        val nodes = listOf(start) + todo.map { GeoPoint(it.lat, it.lon) } + listOf(end ?: start)
        val dist = Array(nodes.size) { i ->
            DoubleArray(nodes.size) { j ->
                haversineMetres(nodes[i].latitude, nodes[i].longitude, nodes[j].latitude, nodes[j].longitude)
            }
        }
        val order = TourSolver.solve(dist, todo.size, returnToEnd = end != null)

        val startWaypoint: Waypoint = if (fromHere) {
            Waypoint.MyLocation
        } else {
            Waypoint.NamedPoint(str(R.string.start), start.latitude, start.longitude)
        }
        val stops = order.map { i -> todo[i].let { Waypoint.NamedPoint(it.name, it.lat, it.lon) } }
        val endWaypoint = end?.let {
            if (fromHere && fixedStart == null) Waypoint.MyLocation
            else Waypoint.NamedPoint(str(R.string.finish), it.latitude, it.longitude)
        }
        editWaypoints { listOf(startWaypoint) + stops + listOfNotNull(endWaypoint) }
        plannerOpen = true
        plannerCollapsed = true
        focusedEventPointId = null
        message = plural(R.plurals.visiting_order, todo.size)
        computeRoute()
    }

    init {
        viewModelScope.launch {
            // Switching competition mode off leaves the active event too; otherwise the map
            // would keep hiding the catalogue with no visible way out. Events themselves stay.
            settings.competitionMode.flow.collect { on ->
                if (!on && activeId.value != null) {
                    setActiveEvent(null)
                    select(null)
                }
            }
        }
        viewModelScope.launch {
            settings.expeditionCaves.flow.collect { on ->
                if (!on) {
                    if (selectedCave?.isExpedition == true) select(null)
                } else if (!container.expedition.hasData()) {
                    syncExpedition()
                }
            }
        }
        viewModelScope.launch { container.tilePacks.load() }
        viewModelScope.launch {
            container.register.load()
            container.catalogue // Touching it starts it.
        }
        viewModelScope.launch {
            // Fresh install: caves come from the catalogue bundled in the APK, no network needed.
            runCatching { caveRepo.seedFromBundleIfEmpty() }
                .onSuccess { if (it > 0) message = str(R.string.loaded_entrances, it) }
            // One-time upgrade: caves stored before schema v2 lack cave:ref and their tags. A
            // silent no-op when current; if it fails (no signal) it retries next launch.
            if (caveRepo.needsTagRefresh()) updateCaveData()
        }
    }

    private companion object {
        const val KEY_CAMERA = "camera"
    }
}
