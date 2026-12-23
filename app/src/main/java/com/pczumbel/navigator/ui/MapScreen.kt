package com.pczumbel.navigator.ui

import android.Manifest
import android.app.Activity
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.Cave
import com.pczumbel.navigator.data.EventEntity
import com.pczumbel.navigator.data.EventPoint
import com.pczumbel.navigator.data.OfflineRouter
import com.pczumbel.navigator.data.RoutingData
import com.pczumbel.navigator.data.Visit
import com.pczumbel.navigator.data.haversineMetres
import com.pczumbel.navigator.location.HeadingLocationOverlay
import com.pczumbel.navigator.location.HeadingProvider
import com.pczumbel.navigator.location.headingChanged
import com.pczumbel.navigator.map.CameraState
import com.pczumbel.navigator.map.CaveIconFactory
import com.pczumbel.navigator.map.CaveLayer
import com.pczumbel.navigator.map.EventLayer
import com.pczumbel.navigator.map.LayerController
import com.pczumbel.navigator.map.MapLayers
import com.pczumbel.navigator.map.MapyKey
import com.pczumbel.navigator.map.RangeRingsOverlay
import com.pczumbel.navigator.map.RouteLayer
import com.pczumbel.navigator.map.ScaleMode
import com.pczumbel.navigator.map.TerrainMap
import com.pczumbel.navigator.map.applyCamera
import com.pczumbel.navigator.map.metresPerPixel
import com.pczumbel.navigator.map.rememberMapViewWithLifecycle
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.DownloadState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider

/** Snapping the viewport to a grid stops a re-query on every pixel of pan. ~2 km cells. */
private const val BOX_STEP = 0.02

private data class BoxKey(
    val south: Double,
    val north: Double,
    val west: Double,
    val east: Double,
) {
    fun toBoundingBox() = BoundingBox(north, east, south, west)
}

private fun floorTo(value: Double, step: Double) = kotlin.math.floor(value / step) * step
private fun ceilTo(value: Double, step: Double) = kotlin.math.ceil(value / step) * step

/** What a cave picked from the search bar is for. */
private sealed interface SearchTarget {
    data object Select : SearchTarget
    data class PlannerRow(val index: Int) : SearchTarget
    data class Event(val eventId: Long, val target: EventPickTarget) : SearchTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    vm: MapViewModel,
    onOpenPacks: () -> Unit,
    onLogVisit: (Cave) -> Unit,
    onOpenVisit: (Visit) -> Unit,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val caveRepo = container.caves
    val eventRepo = container.events
    val scope = rememberCoroutineScope()

    val camera = vm.camera
    val selectedCave = vm.selectedCave
    val offlineOnly by vm.settings.offlineOnly.flow.collectAsStateWithLifecycle()
    val showCaveNames by vm.settings.showCaveNames.flow.collectAsStateWithLifecycle()
    val competitionMode by vm.settings.competitionMode.flow.collectAsStateWithLifecycle()
    var showDownloadSheet by remember { mutableStateOf(false) }
    var showLayersSheet by remember { mutableStateOf(false) }
    var showMapyKeyDialog by remember { mutableStateOf(false) }
    var heading by remember { mutableFloatStateOf(0f) }

    val visits by vm.visits.collectAsStateWithLifecycle()
    val wishes by vm.wishes.collectAsStateWithLifecycle()
    val positions by vm.positions.collectAsStateWithLifecycle()
    val visitedKeys = remember(visits) { visits.flatMapTo(HashSet()) { it.caveKeys } }

    // Non-null while the search bar is open.
    var searchTarget by remember { mutableStateOf<SearchTarget?>(null) }
    val searchIndex by vm.searchIndex.collectAsStateWithLifecycle()

    var showEventSheet by remember { mutableStateOf(false) }
    var editingEventId by remember { mutableStateOf<Long?>(null) }
    val activeEventId by vm.activeEventId.collectAsStateWithLifecycle()
    val activeEvent by vm.activeEvent.collectAsStateWithLifecycle()
    val eventPoints by vm.eventPoints.collectAsStateWithLifecycle()
    val eventMode = activeEventId != null
    // Looked up from the live list so the card reflects visited changes immediately.
    val focusedEventPoint = eventPoints.find { it.id == vm.focusedEventPointId }

    val density = LocalDensity.current
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var rootHeightPx by remember { mutableIntStateOf(0) }

    val mapView = rememberMapViewWithLifecycle(onCameraChanged = vm::onCameraChanged)
    val layerController = remember(mapView) { LayerController(context, mapView) }
    val iconFactory = remember { CaveIconFactory(context) }
    val routeLayer = remember(mapView) { RouteLayer(mapView, iconFactory) }
    val downloadState by vm.downloader.state.collectAsStateWithLifecycle()

    // Clusters are recomputed only when the integer zoom changes, not on every frame of a pinch.
    val zoomLevel = camera.zoom.toInt()

    var queryBox by remember { mutableStateOf<BoxKey?>(null) }
    LaunchedEffect(mapView) { mapView.applyCamera(camera) }
    LaunchedEffect(vm.baseLayer) { layerController.setBase(vm.baseLayer) }

    // Below the two effects above, and effects run in order: a map that was just rebuilt (coming
    // back from another tab) sits at 0°,0° until its camera is restored, and the base layer's
    // tile scale decides how much ground the view covers.
    LaunchedEffect(mapView, camera, vm.cavesVisible, vm.baseLayer) {
        if (!vm.cavesVisible) {
            queryBox = null
            return@LaunchedEffect
        }
        while (!mapView.isLayoutOccurred) delay(16)
        val box = mapView.boundingBox
        val key = BoxKey(
            south = floorTo(box.latSouth, BOX_STEP),
            north = ceilTo(box.latNorth, BOX_STEP),
            west = floorTo(box.lonWest, BOX_STEP),
            east = ceilTo(box.lonEast, BOX_STEP),
        )
        if (key != queryBox) queryBox = key
    }

    val mappedCaves by remember(queryBox) {
        queryBox?.let { caveRepo.observeInBox(it.toBoundingBox()) } ?: flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // The user's own positions are few, so they are simply always there with the caves shown.
    val caves = remember(mappedCaves, positions, vm.cavesVisible) {
        if (vm.cavesVisible) mappedCaves + positions.map { it.asCave() } else emptyList()
    }

    val headingProvider = remember { HeadingProvider(context) }
    val locationOverlay = remember(mapView) {
        HeadingLocationOverlay(GpsMyLocationProvider(context), mapView).apply { onFix = { vm.lastFix = it } }
    }

    // ---- map rotation ----------------------------------------------------------------------
    // Mirrors mapView.mapOrientation so Compose can show the compass button; every code path
    // that rotates the map goes through setOrientation() to keep the two in step.
    var mapOrientation by remember { mutableFloatStateOf(0f) }
    // Null while the map is flat. Read through a State, as long-running effects outlive a switch.
    var terrain by remember { mutableStateOf<TerrainMap?>(null) }
    var terrainShown by remember { mutableStateOf(false) }
    fun setOrientation(degrees: Float) {
        // While the compass steers, the 3D map turns and moves in one go; see TerrainContent.
        if (vm.locateMode != LocateMode.FOLLOW_ROTATE) terrain?.setOrientation(degrees)
        val normalised = ((degrees % 360f) + 360f) % 360f
        mapView.mapOrientation = normalised
        mapOrientation = normalised
        mapView.invalidate()
    }
    DisposableEffect(mapView) {
        // Two-finger twist rotates the map, as in every other map app.
        val rotation = object : RotationGestureOverlay(mapView) {
            override fun onRotate(deltaAngle: Float) {
                super.onRotate(deltaAngle)
                mapOrientation = ((mapView.mapOrientation % 360f) + 360f) % 360f
                // Rotating by hand means you no longer want the compass steering the map.
                if (vm.locateMode == LocateMode.FOLLOW_ROTATE) vm.locateMode = LocateMode.FOLLOW
            }
        }.apply { isEnabled = true }
        mapView.overlays.add(rotation)
        onDispose { mapView.overlays.remove(rotation) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        vm.hasLocationPermission = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (vm.hasLocationPermission) {
            vm.locateMode = LocateMode.FOLLOW
        } else {
            vm.message = str(R.string.location_denied)
        }
    }

    DisposableEffect(mapView, locationOverlay) {
        mapView.overlays.add(locationOverlay)
        onDispose {
            locationOverlay.disableMyLocation()
            locationOverlay.disableFollowLocation()
            mapView.overlays.remove(locationOverlay)
        }
    }

    // Before the cave layer, and overlays draw in the order they were added: rings go under markers.
    val rings = remember(mapView) {
        RangeRingsOverlay(context) { locationOverlay.myLocation }.also { mapView.overlays.add(it) }
    }
    LaunchedEffect(rings, vm.scaleMode) {
        rings.isEnabled = vm.scaleMode == ScaleMode.RINGS
        mapView.invalidate()
    }
    // Below setBase, which changes the tile size this is worked out from.
    var groundScale by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(mapView, camera.lat, camera.zoom, vm.baseLayer) {
        groundScale = metresPerPixel(camera.lat, camera.zoom)
    }

    val caveLayer = remember(mapView) { CaveLayer(mapView, iconFactory) }
    LaunchedEffect(caves, visitedKeys, selectedCave?.id, showCaveNames, zoomLevel, eventMode) {
        caveLayer.update(
            // Event mode shows only the event's own points (EventLayer); the catalogue is hidden.
            caves = if (eventMode) emptyList() else caves,
            // Shown even with caves hidden: a cave picked from search should still be on the map.
            selected = if (eventMode) null else selectedCave,
            visitedKeys = visitedKeys,
            showLabels = showCaveNames,
            zoom = zoomLevel,
            onTap = { vm.select(it) },
            onClusterTap = { box ->
                // A cluster of near-identical points has a degenerate bbox; just step in.
                if (box.latitudeSpan < 1e-4 && box.longitudeSpanWithDateLine < 1e-4) {
                    mapView.controller.setZoom(vm.camera.zoom + 2)
                    mapView.controller.animateTo(box.centerWithDateLine)
                } else {
                    mapView.zoomToBoundingBox(box.increaseByScale(1.6f), true)
                }
            },
        )
    }

    fun onEventPointTap(point: EventPoint) {
        vm.focusedEventPointId = point.id
        // Same sheet as outside event mode: the catalogue cave when the point is one,
        // otherwise a stand-in carrying the custom location's name and position.
        scope.launch {
            vm.select(point.caveId?.let { caveRepo.byId(it) } ?: eventPointAsCave(point))
        }
    }

    val eventLayer = remember(mapView) { EventLayer(mapView, iconFactory) }
    LaunchedEffect(eventPoints, vm.focusedEventPointId, showCaveNames, eventMode) {
        eventLayer.update(
            points = if (eventMode) eventPoints else emptyList(),
            focusedId = vm.focusedEventPointId,
            showLabels = showCaveNames,
            onTap = ::onEventPointTap,
        )
    }

    // ---- 3D ----------------------------------------------------------------------------------
    // The 2D map stays underneath with its camera kept in step, so everything that asks it where
    // the map is (search order, downloads, "use map centre") keeps working. It isn't drawn, so it
    // fetches no tiles.
    DisposableEffect(mapView, vm.show3d) {
        if (vm.show3d) {
            terrain = TerrainMap(
                context, vm.camera, mapOrientation,
                object : TerrainMap.Listener {
                    override fun onShown() {
                        terrainShown = true
                    }

                    override fun onMoved(camera: CameraState) = mapView.applyCamera(camera)

                    override fun onRotated(orientation: Float, byHand: Boolean) {
                        mapOrientation = ((orientation % 360f) + 360f) % 360f
                        mapView.mapOrientation = mapOrientation
                        if (byHand && vm.locateMode == LocateMode.FOLLOW_ROTATE) vm.locateMode = LocateMode.FOLLOW
                    }

                    override fun onDragged() {
                        vm.locateMode = LocateMode.OFF
                    }

                    override fun onTapped(id: String) {
                        val number = id.substringAfter('|').toLong()
                        if (id.startsWith("event|")) {
                            vm.eventPoints.value.find { it.id == number }?.let(::onEventPointTap)
                        } else {
                            scope.launch {
                                vm.select(vm.positions.value.map { it.asCave() }.find { it.id == number } ?: caveRepo.byId(number))
                            }
                        }
                    }

                    override fun onFailed(reason: String) {
                        vm.show3d = false
                        vm.message = str(R.string.terrain_failed, reason)
                    }
                },
            )
        }
        onDispose {
            terrain?.destroy()
            terrain = null
            terrainShown = false
        }
    }
    LaunchedEffect(mapView, terrainShown) {
        mapView.visibility = if (terrainShown) View.INVISIBLE else View.VISIBLE
    }
    terrain?.let {
        TerrainContent(
            terrain = it,
            vm = vm,
            positions = remember(positions) { positions.map { p -> p.asCave() } },
            visitedKeys = visitedKeys,
            showNames = showCaveNames,
            offlineOnly = offlineOnly,
            eventPoints = if (eventMode) eventPoints else null,
            heading = heading.takeIf { locationOverlay.heading != null },
        )
    }

    LaunchedEffect(mapView, vm.route, vm.plannerOpen) {
        routeLayer.showRoute(if (vm.plannerOpen) vm.route else null)
    }

    // Pins follow the list live, before any route is computed. "My location" is resolved
    // against the last fix at the moment the list changes — good enough for a start pin.
    LaunchedEffect(mapView, vm.waypoints, vm.plannerOpen) {
        routeLayer.showWaypoints(
            if (!vm.plannerOpen) {
                emptyList()
            } else {
                vm.resolvedWaypoints().mapIndexedNotNull { i, p ->
                    p?.let { it to waypointBadge(i, vm.waypoints.size) }
                }
            },
        )
    }

    LaunchedEffect(vm.message, vm.fetchingCaves, vm.routing) {
        if (vm.message != null && !vm.fetchingCaves && !vm.routing) {
            delay(5_000)
            vm.message = null
        }
    }

    LaunchedEffect(vm.overlayLayers) { layerController.setOverlays(vm.overlayLayers) }
    LaunchedEffect(offlineOnly) { layerController.setOfflineOnly(offlineOnly) }

    var previousLocateMode by remember { mutableStateOf(vm.locateMode) }
    LaunchedEffect(vm.locateMode, vm.hasLocationPermission) {
        val mode = vm.locateMode
        if (previousLocateMode == LocateMode.FOLLOW_ROTATE && mode != LocateMode.FOLLOW_ROTATE) {
            setOrientation(0f)
        }
        // Entering rotate mode: turn to the current heading now. The compass collector only
        // reacts to a change of ≥1.5°, so with the phone held still it would never rotate.
        if (mode == LocateMode.FOLLOW_ROTATE && previousLocateMode != LocateMode.FOLLOW_ROTATE) {
            locationOverlay.heading?.let { setOrientation(-it) }
        }
        previousLocateMode = mode
        if (!vm.hasLocationPermission || mode == LocateMode.OFF) {
            locationOverlay.disableFollowLocation()
            // OFF means "stop moving the map", not "hide me": once permission is granted the
            // dot stays, so you can look at a planned route and still see where you are.
            if (vm.hasLocationPermission) locationOverlay.enableMyLocation() else locationOverlay.disableMyLocation()
            mapView.invalidate()
            return@LaunchedEffect
        }
        locationOverlay.enableMyLocation()
        locationOverlay.enableFollowLocation()
        locationOverlay.myLocation?.let {
            headingProvider.lastLocation = locationOverlay.lastFix
            mapView.controller.animateTo(GeoPoint(it.latitude, it.longitude))
        }
    }

    // Moves asked for by the view model or another tab. Must stay below the locate effect:
    // leaving follow mode makes osmdroid stop whatever animation is running, and effects run in
    // this order. Waits for layout because a box can't be fitted into a view with no size yet.
    LaunchedEffect(mapView, vm.pendingMove) {
        val move = vm.pendingMove ?: return@LaunchedEffect
        while (!mapView.isLayoutOccurred) delay(16)
        terrain?.let {
            when (move) {
                is MapMove.Centre -> it.move(move.lat, move.lon, move.minZoom)
                is MapMove.Frame -> it.frame(move.box)
            }
            vm.pendingMove = null
            return@LaunchedEffect
        }
        when (move) {
            is MapMove.Centre -> mapView.controller.animateTo(
                GeoPoint(move.lat, move.lon),
                maxOf(mapView.zoomLevelDouble, move.minZoom ?: 0.0),
                null,
            )
            is MapMove.Frame -> mapView.zoomToBoundingBox(move.box, true)
        }
        vm.pendingMove = null
    }

    // The compass runs whenever the map is on screen and location is allowed, because the
    // marker's heading beam needs it — not only in rotate mode. Stopped when the app goes to the
    // background, so it costs nothing in a pocket.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm.hasLocationPermission) {
        if (!vm.hasLocationPermission) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            headingProvider.headings().collect { bearing ->
                headingProvider.lastLocation = locationOverlay.lastFix
                if (headingChanged(heading, bearing)) {
                    heading = bearing
                    locationOverlay.heading = bearing
                    if (vm.locateMode == LocateMode.FOLLOW_ROTATE) {
                        setOrientation(-bearing)
                    } else {
                        mapView.invalidate()
                    }
                }
            }
        }
    }

    // Tiles the planned route would need to be computed on the phone.
    val routingStates by RoutingData.states.collectAsStateWithLifecycle()
    val missingRouting = remember(vm.waypoints, routingStates, vm.lastFix != null) {
        val points = vm.resolvedWaypoints().filterNotNull()
        if (points.size < 2) emptyList()
        else OfflineRouter.segmentsNeeded(points).filter { routingStates[it] !is RoutingData.State.Installed }
    }

    fun reopenEventEditor(eventId: Long) {
        editingEventId = eventId
        showEventSheet = true
    }

    fun onSearchPick(cave: Cave) {
        val target = searchTarget
        searchTarget = null
        when (target) {
            is SearchTarget.Event -> {
                // Opened from the event editor: fill the start or add a point, then go back.
                scope.launch {
                    if (target.target == EventPickTarget.START) {
                        eventRepo.event(target.eventId).firstOrNull()?.let {
                            eventRepo.update(
                                it.copy(
                                    startKind = EventEntity.START_POINT,
                                    startLat = cave.lat,
                                    startLon = cave.lon,
                                    startLabel = cave.displayName,
                                ),
                            )
                        }
                    } else if (!eventRepo.addCave(target.eventId, cave)) {
                        vm.message = str(R.string.already_in_this_event, cave.displayName)
                    }
                }
                reopenEventEditor(target.eventId)
            }
            // Fill that row; don't select the cave or move the map.
            is SearchTarget.PlannerRow -> vm.editWaypoints { list ->
                list.toMutableList().also { it[target.index] = Waypoint.CavePoint(cave) }
            }
            else -> vm.showCave(cave)
        }
    }

    // Every map layer is light, whatever the theme, so the clock needs dark digits here.
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    DisposableEffect(view, dark) {
        val bars = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.isAppearanceLightStatusBars = true
        onDispose { bars?.isAppearanceLightStatusBars = !dark }
    }

    Box(modifier = Modifier.fillMaxSize().onSizeChanged { rootHeightPx = it.height }) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // Loads underneath, and comes to the top once there is something to see.
        terrain?.let {
            key(it) {
                AndroidView(factory = { _ -> it.view }, modifier = Modifier.fillMaxSize().zIndex(if (terrainShown) 0f else -1f))
            }
        }

        Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {

            // ---- compass: only when the map isn't north-up; tap to reset -----------------
            if (mapOrientation in 1f..359f) {
                CompassButton(
                    orientation = mapOrientation,
                    onClick = {
                        if (vm.locateMode == LocateMode.FOLLOW_ROTATE) vm.locateMode = LocateMode.FOLLOW
                        terrain?.let {
                            it.setOrientation(0f)
                            return@CompassButton
                        }
                        val from = mapOrientation
                        // Spin the short way round.
                        val to = if (from > 180f) 360f else 0f
                        scope.launch {
                            animate(from, to, animationSpec = tween(350)) { v, _ ->
                                mapView.mapOrientation = v
                                mapView.invalidate()
                            }
                            setOrientation(0f)
                        }
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 72.dp, end = 12.dp),
                )
            }

            // ---- top: search, or the event banner in event mode --------------------------
            Column(Modifier.align(Alignment.TopCenter).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    searchTarget != null -> CaveSearchBar(
                        index = searchIndex,
                        origin = {
                            vm.lastFix?.let { it.latitude to it.longitude } ?: (vm.camera.lat to vm.camera.lon)
                        },
                        onPick = { onSearchPick(it.cave) },
                        onClose = {
                            // Cancelled a pick for the event editor: go back to it.
                            (searchTarget as? SearchTarget.Event)?.let { reopenEventEditor(it.eventId) }
                            searchTarget = null
                        },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    eventMode -> EventBanner(
                        name = activeEvent?.name ?: str(R.string.event),
                        visited = eventPoints.count { it.visited },
                        total = eventPoints.size,
                        routing = vm.routing,
                        onPlanRoute = { vm.planEventRoute() },
                        onSearch = { searchTarget = SearchTarget.Select },
                        onExit = { vm.setActiveEvent(null) },
                    )
                    else -> SearchPill(onClick = { searchTarget = SearchTarget.Select })
                }
                if (offlineOnly && searchTarget == null) OfflineBadge()
                (downloadState as? DownloadState.Running)?.let {
                    DownloadProgressCard(it, onCancel = { vm.downloader.cancel() })
                }
            }

            // ---- bottom stack: side buttons, status, route planner -----------------------
            // The side buttons live in the same column as the cards, above them, so an open
            // card pushes them up instead of covering them.
            Column(
                // fillMaxWidth: without it the column shrinks to its widest child, which with
                // no card open is the button column — and the whole stack lands mid-screen.
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Search results need the room, and an open cave's sheet would half cover the buttons.
                if (searchTarget == null && selectedCave == null) Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 4.dp)) {
                    // One scale can't hold for a tilted view, so there is none in 3D.
                    if (vm.scaleMode != ScaleMode.OFF && groundScale > 0 && !vm.show3d) {
                        ScaleButton(
                            mode = vm.scaleMode,
                            metresPerPixel = groundScale,
                            hasPosition = vm.lastFix != null,
                            onSwitch = {
                                vm.chooseScale(if (vm.scaleMode == ScaleMode.RINGS) ScaleMode.RULER else ScaleMode.RINGS)
                            },
                            modifier = Modifier.align(Alignment.BottomStart),
                        )
                    }
                    MapSideButtons(
                        busy = vm.fetchingCaves || vm.routing || (vm.show3d && !terrainShown),
                        showEvents = competitionMode,
                        eventMode = eventMode,
                        plannerOpen = vm.plannerOpen,
                        cavesVisible = vm.cavesVisible,
                        show3d = vm.show3d,
                        locateMode = vm.locateMode,
                        onLayers = { showLayersSheet = true },
                        onToggle3d = {
                            if (!vm.show3d) {
                                vm.show3d = true
                            } else {
                                scope.launch {
                                    // Tilt back first, so the flat map takes over the same view.
                                    if (terrainShown) {
                                        terrain?.flatten()
                                        delay(550)
                                    }
                                    vm.show3d = false
                                }
                            }
                        },
                        onEvents = {
                            // Opens straight into the active event's editor when there is one.
                            editingEventId = activeEventId
                            showEventSheet = true
                        },
                        onDirections = { vm.togglePlanner() },
                        onToggleCaves = { vm.toggleCavesVisible() },
                        onLocate = {
                            if (!vm.hasLocationPermission) {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            } else {
                                vm.locateMode = when (vm.locateMode) {
                                    LocateMode.OFF -> LocateMode.FOLLOW
                                    LocateMode.FOLLOW -> LocateMode.FOLLOW_ROTATE
                                    LocateMode.FOLLOW_ROTATE -> LocateMode.OFF
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }

                vm.message?.let { StatusMessage(it) }

                // Last in the stack, so it sits at the bottom edge and other cards stack above.
                if (vm.plannerOpen && searchTarget == null) {
                    RoutePlannerCard(
                        waypoints = vm.waypoints,
                        plan = vm.route,
                        routing = vm.routing,
                        error = vm.routeError,
                        missingData = missingRouting,
                        dataStates = routingStates,
                        onCancelRoute = { vm.cancelRouting() },
                        collapsed = vm.plannerCollapsed,
                        selectedCave = selectedCave,
                        canUseMyLocation = vm.hasLocationPermission,
                        onSetWaypoint = { i, w ->
                            vm.editWaypoints { it.toMutableList().also { l -> l[i] = w } }
                        },
                        onSearchFor = { i -> searchTarget = SearchTarget.PlannerRow(i) },
                        onUseMapCentre = { i ->
                            val c = mapView.mapCenter
                            vm.editWaypoints {
                                it.toMutableList().also { l -> l[i] = Waypoint.MapPoint(c.latitude, c.longitude) }
                            }
                        },
                        onMove = { from, to ->
                            vm.editWaypoints { it.toMutableList().also { l -> l.add(to, l.removeAt(from)) } }
                        },
                        onRemove = { i -> vm.editWaypoints { it.filterIndexed { j, _ -> j != i } } },
                        onAddStop = { vm.editWaypoints { it.dropLast(1) + Waypoint.Unset + it.last() } },
                        onReverse = { vm.editWaypoints { it.reversed() } },
                        onRoute = { vm.computeRoute() },
                        onToggleCollapsed = { vm.plannerCollapsed = !vm.plannerCollapsed },
                        onClose = { vm.closePlanner() },
                    )
                }
            }
        }

        // Cave sheet last, so it draws over the side buttons and cards instead of moving them.
        selectedCave?.let { cave ->
            CaveSheet(
                cave = cave,
                distanceMetres = vm.lastFix?.let {
                    haversineMetres(it.latitude, it.longitude, cave.lat, cave.lon)
                },
                plannerOpen = vm.plannerOpen,
                eventName = activeEvent?.name,
                visited = focusedEventPoint?.visited,
                onToggleVisited = {
                    focusedEventPoint?.let { p -> scope.launch { eventRepo.setVisited(p, !p.visited) } }
                },
                isCatalogueCave = !cave.isEventLocation,
                visits = visits.filter { v -> v.caveKeys.any { it in cave.keys } },
                wished = wishes.any { it.caveKey in cave.keys },
                onToggleWish = { vm.toggleWish(cave.keys, cave.displayName) },
                onLogVisit = { onLogVisit(cave) },
                onOpenVisit = onOpenVisit,
                halfHeightPx = rootHeightPx * 0.5f,
                fullHeightPx = rootHeightPx - with(density) { (statusBarInset + 8.dp).toPx() },
                onDirections = {
                    vm.openPlannerTo(cave)
                    vm.select(null)
                },
                onAddToRoute = {
                    vm.addCaveToRoute(cave)
                    vm.select(null)
                },
                onAddToEvent = {
                    val id = activeEventId ?: return@CaveSheet
                    scope.launch {
                        vm.message = if (eventRepo.addCave(id, cave)) {
                            str(R.string.added_to_event, cave.displayName, activeEvent?.name.orEmpty())
                        } else {
                            str(R.string.already_in_event, cave.displayName, activeEvent?.name.orEmpty())
                        }
                    }
                },
                onCentre = { vm.pendingMove = MapMove.Centre(cave.lat, cave.lon) },
                onClose = { vm.select(null) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    // Back closes what's on top of the map before it leaves the app.
    BackHandler(enabled = selectedCave != null) { vm.select(null) }
    BackHandler(enabled = searchTarget != null) {
        (searchTarget as? SearchTarget.Event)?.let { reopenEventEditor(it.eventId) }
        searchTarget = null
    }

    if (showEventSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEventSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            EventSheet(
                repo = eventRepo,
                editingId = editingEventId,
                activeId = activeEventId,
                selectedCave = selectedCave,
                mapCentre = { mapView.mapCenter.let { GeoPoint(it.latitude, it.longitude) } },
                onEdit = { editingEventId = it },
                onSetActive = { id ->
                    // Entering: get out of the way; the view model frames the event's points.
                    if (id != null) showEventSheet = false
                    vm.setActiveEvent(id)
                },
                onSearchCave = { eventId, target ->
                    showEventSheet = false
                    searchTarget = SearchTarget.Event(eventId, target)
                },
                onMessage = { vm.message = it },
                lookupCave = { caveRepo.byId(it) },
            )
        }
    }

    if (showLayersSheet) {
        ModalBottomSheet(onDismissRequest = { showLayersSheet = false }) {
            LayersSheet(
                selectedBase = vm.baseLayer,
                selectedOverlays = vm.overlayLayers,
                onBaseSelected = {
                    if (it.id == MapLayers.MAPY_OUTDOOR.id && !MapyKey.isSet) {
                        // Without a key every tile fails; ask for one instead of showing a blank map.
                        showLayersSheet = false
                        showMapyKeyDialog = true
                    } else {
                        vm.chooseBase(it)
                    }
                },
                onOverlayToggled = vm::setOverlay,
                scaleMode = vm.scaleMode,
                onChooseScale = vm::chooseScale,
                showCaveNames = showCaveNames,
                onToggleCaveNames = { vm.settings.showCaveNames.set(it) },
                onDownloadArea = {
                    showLayersSheet = false
                    showDownloadSheet = true
                },
                onFetchCaves = {
                    showLayersSheet = false
                    vm.fetchCavesIn(mapView.boundingBox)
                },
                onOpenPacks = {
                    showLayersSheet = false
                    onOpenPacks()
                },
                mapyKeySet = MapyKey.isSet,
            )
        }
    }

    if (showMapyKeyDialog) {
        MapyKeyDialog(
            current = MapyKey.value,
            onDismiss = { showMapyKeyDialog = false },
            onSave = { key ->
                showMapyKeyDialog = false
                vm.saveMapyKey(key)
                // Drop tiles that failed without a key so they are fetched again with it.
                mapView.tileProvider.clearTileCache()
                mapView.invalidate()
            },
        )
    }

    if (showDownloadSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDownloadSheet = false },
            sheetState = rememberModalBottomSheetState(),
        ) {
            DownloadAreaSheet(
                downloader = vm.downloader,
                layers = listOf(vm.baseLayer) + vm.overlayLayers,
                currentZoom = camera.zoom.toInt(),
                boundingBoxProvider = { mapView.boundingBox },
                onStart = { name, zoomMin, zoomMax ->
                    vm.downloadArea(name, mapView.boundingBox, zoomMin, zoomMax)
                    showDownloadSheet = false
                },
            )
        }
    }
}

/** Custom (non-cave) event points are shown in the cave sheet via a stand-in with a negative id. */
private fun eventPointAsCave(point: EventPoint) = Cave(
    id = -point.id,
    name = point.name,
    lat = point.lat,
    lon = point.lon,
    ref = null,
    elevationM = null,
    entranceType = null,
    length = null,
    depth = null,
    description = null,
    fetchedAtEpochMs = 0,
)
