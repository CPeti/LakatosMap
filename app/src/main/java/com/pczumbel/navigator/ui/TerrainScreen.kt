package com.pczumbel.navigator.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.Cave
import com.pczumbel.navigator.data.EventPoint
import com.pczumbel.navigator.map.MapyKey
import com.pczumbel.navigator.map.TerrainMap
import com.pczumbel.navigator.map.TerrainPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps the 3D map showing what the 2D one would. */
@Composable
fun TerrainContent(
    terrain: TerrainMap,
    vm: MapViewModel,
    positions: List<Cave>,
    visitedKeys: Set<String>,
    showNames: Boolean,
    offlineOnly: Boolean,
    eventPoints: List<EventPoint>?,
    heading: Float?,
) {
    val container = LocalContext.current.appContainer
    val all by remember(container) { container.caves.observeAll() }.collectAsStateWithLifecycle(emptyList())

    LaunchedEffect(terrain, vm.baseLayer, vm.overlayLayers, offlineOnly, MapyKey.value) {
        terrain.setLayers(vm.baseLayer, vm.overlayLayers, offlineOnly, MapyKey.value)
    }

    fun point(cave: Cave, selected: Boolean) = TerrainPoint(
        id = "cave|${cave.id}",
        lat = cave.lat,
        lon = cave.lon,
        icon = if (selected) "cave|selected" else if (cave.keys.any { it in visitedKeys }) "cave|visited" else "cave|plain",
        name = cave.displayName.takeIf { showNames },
    )

    LaunchedEffect(terrain, all, positions, visitedKeys, showNames, vm.cavesVisible, eventPoints != null) {
        val shown = if (vm.cavesVisible && eventPoints == null) all + positions else emptyList()
        val points = withContext(Dispatchers.Default) { shown.map { point(it, false) } }
        terrain.setPoints("caves", points)
    }
    LaunchedEffect(terrain, vm.selectedCave, showNames, eventPoints != null) {
        terrain.setPoints("selected", listOfNotNull(vm.selectedCave.takeIf { eventPoints == null }).map { point(it, true) })
    }
    LaunchedEffect(terrain, eventPoints, vm.focusedEventPointId, showNames) {
        terrain.setPoints(
            "points",
            // Visited first, so the ones still to do are drawn on top.
            eventPoints.orEmpty().sortedByDescending { it.visited }.map {
                TerrainPoint(
                    id = "event|${it.id}",
                    lat = it.lat,
                    lon = it.lon,
                    icon = "event|${it.caveId != null}|${it.visited}|${it.id == vm.focusedEventPointId}",
                    name = it.name.takeIf { showNames },
                )
            },
        )
    }

    LaunchedEffect(terrain, vm.route, vm.plannerOpen) {
        terrain.setRoute(vm.route?.takeIf { vm.plannerOpen }?.points.orEmpty().map { it.latitude to it.longitude })
    }
    LaunchedEffect(terrain, vm.waypoints, vm.plannerOpen) {
        val pins = if (vm.plannerOpen) vm.resolvedWaypoints() else emptyList()
        terrain.setPoints(
            "pins",
            pins.mapIndexedNotNull { i, p ->
                p?.let { TerrainPoint("pin|$i", it.latitude, it.longitude, "pin|" + waypointBadge(i, pins.size)) }
            },
        )
    }

    LaunchedEffect(terrain, vm.lastFix, heading) {
        vm.lastFix?.let { terrain.setPosition(it.latitude, it.longitude, heading) }
    }
    val turning = vm.locateMode == LocateMode.FOLLOW_ROTATE
    LaunchedEffect(terrain, vm.lastFix, vm.locateMode, heading.takeIf { turning }) {
        val fix = vm.lastFix ?: return@LaunchedEffect
        if (vm.locateMode != LocateMode.OFF) terrain.follow(fix.latitude, fix.longitude, heading.takeIf { turning })
    }

    // Stops drawing while the app is in the background.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(terrain, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) terrain.view.onResume()
            if (event == Lifecycle.Event.ON_PAUSE) terrain.view.onPause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
