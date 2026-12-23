package com.pczumbel.navigator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.coordinates
import com.pczumbel.navigator.data.Cave
import com.pczumbel.navigator.data.RoutePlan
import com.pczumbel.navigator.data.RoutingData
import com.pczumbel.navigator.data.formatDistance
import com.pczumbel.navigator.data.formatDuration
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.formatBytes
import com.pczumbel.navigator.ui.theme.mapColors
import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint

/** One row of the planner. Position in the list decides the role: first = start, last = end. */
sealed interface Waypoint {
    data object Unset : Waypoint
    data object MyLocation : Waypoint
    data class CavePoint(val cave: Cave) : Waypoint
    data class MapPoint(val lat: Double, val lon: Double) : Waypoint
    /** A point with its own name — used for event controls that aren't catalogue caves. */
    data class NamedPoint(val name: String, val lat: Double, val lon: Double) : Waypoint

    val label: String
        get() = when (this) {
            Unset -> str(R.string.choose)
            MyLocation -> str(R.string.my_location)
            is CavePoint -> cave.displayName
            is MapPoint -> str(R.string.map_point, coordinates(lat, lon, 4))
            is NamedPoint -> name
        }

    /** Null when unset, or when it is "my location" and there is no fix yet. */
    fun resolve(myFix: GeoPoint?): GeoPoint? = when (this) {
        Unset -> null
        MyLocation -> myFix
        is CavePoint -> GeoPoint(cave.lat, cave.lon)
        is MapPoint -> GeoPoint(lat, lon)
        is NamedPoint -> GeoPoint(lat, lon)
    }
}

/** "S", "1", "2", … "E" — shared by the planner rows and the map pins so they match. */
fun waypointBadge(index: Int, count: Int): String = when (index) {
    0 -> str(R.string.badge_start)
    count - 1 -> str(R.string.badge_end)
    else -> index.toString()
}


/**
 * Non-modal route planner. Lives in the bottom stack with the other cards so the map stays
 * pannable while you build the route, and collapses to a one-line summary for walking.
 */
@Composable
fun RoutePlannerCard(
    waypoints: List<Waypoint>,
    plan: RoutePlan?,
    routing: Boolean,
    error: String?,
    missingData: List<String>,
    dataStates: Map<String, RoutingData.State>,
    onCancelRoute: () -> Unit,
    collapsed: Boolean,
    selectedCave: Cave?,
    canUseMyLocation: Boolean,
    onSetWaypoint: (index: Int, Waypoint) -> Unit,
    onSearchFor: (index: Int) -> Unit,
    onUseMapCentre: (index: Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onRemove: (index: Int) -> Unit,
    onAddStop: () -> Unit,
    onReverse: () -> Unit,
    onRoute: () -> Unit,
    onToggleCollapsed: () -> Unit,
    onClose: () -> Unit,
) {
    MapPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (collapsed) {
                        "${waypoints.first().label} → ${waypoints.last().label}"
                    } else {
                        str(R.string.directions)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onToggleCollapsed) {
                    Icon(
                        if (collapsed) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (collapsed) str(R.string.expand_planner) else str(R.string.collapse_planner),
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = str(R.string.close_directions))
                }
            }

            if (!collapsed) {
                // Capped so a long list of stops scrolls instead of pushing the card off-screen.
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                    waypoints.forEachIndexed { index, waypoint ->
                        WaypointRow(
                            badge = waypointBadge(index, waypoints.size),
                            waypoint = waypoint,
                            canMoveUp = index > 0,
                            canMoveDown = index < waypoints.lastIndex,
                            canRemove = waypoints.size > 2,
                            selectedCave = selectedCave,
                            canUseMyLocation = canUseMyLocation,
                            onSet = { onSetWaypoint(index, it) },
                            onSearch = { onSearchFor(index) },
                            onMapCentre = { onUseMapCentre(index) },
                            onUp = { onMove(index, index - 1) },
                            onDown = { onMove(index, index + 1) },
                            onRemove = { onRemove(index) },
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAddStop) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.add_stop))
                    }
                    TextButton(onClick = onReverse) {
                        Icon(Icons.Rounded.SwapVert, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(str(R.string.reverse))
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onRoute,
                        enabled = !routing && waypoints.none { it == Waypoint.Unset },
                        modifier = Modifier.padding(end = 8.dp),
                    ) { Text(str(R.string.route)) }
                }
            }

            if (routing) RoutingProgress(online = missingData.isNotEmpty(), onCancel = onCancelRoute)
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp, end = 8.dp),
                )
            }
            plan?.let { RouteTotals(it) }
            // Collapsed is for reading the map, unless there is no route to read.
            if (missingData.isNotEmpty() && (!collapsed || plan == null)) MissingRoutingData(missingData, dataStates)
        }
    }
}

@Composable
private fun RoutingProgress(online: Boolean, onCancel: () -> Unit) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            seconds++
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(
            (if (online) str(R.string.routing_online) else str(R.string.routing_offline)) +
                if (seconds > 0) " " + str(R.string.seconds, seconds) else "",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        TextButton(onClick = onCancel) { Text(str(R.string.cancel)) }
    }
}

/** The way out of depending on a public server that is often slow: route on the phone. */
@Composable
private fun MissingRoutingData(segments: List<String>, states: Map<String, RoutingData.State>) {
    val downloading = segments.mapNotNull { states[it] as? RoutingData.State.Downloading }
    val failed = segments.firstNotNullOfOrNull { states[it] as? RoutingData.State.Failed }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                downloading.isNotEmpty() ->
                    str(
                        R.string.routing_downloading,
                        formatBytes(downloading.sumOf { it.bytes }),
                        formatBytes(downloading.sumOf { it.total }),
                    )
                failed != null -> str(R.string.routing_data_failed, failed.message)
                else -> str(R.string.routing_offer)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (downloading.isEmpty()) {
            TextButton(onClick = { segments.forEach(RoutingData::download) }) {
                Text(segments.singleOrNull()?.let { ROUTING_DATA_SIZES[it] }?.let { str(R.string.download_size, it) } ?: str(R.string.download))
            }
        }
    }
}

@Composable
private fun RouteTotals(plan: RoutePlan) {
    Column(Modifier.padding(top = 2.dp, end = 8.dp)) {
        Text(
            text = buildString {
                append(formatDistance(plan.lengthMetres.toDouble()))
                append(" · ")
                append(formatDuration(plan.durationSeconds))
                plan.ascentMetres?.let { append(" · ↑$it m") }
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = str(
                    R.string.route_details,
                    formatDistance(plan.straightLineMetres),
                    plan.detourFactor,
                    if (plan.offline) str(R.string.computed_offline) else str(R.string.computed_online),
                ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WaypointRow(
    badge: String,
    waypoint: Waypoint,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    selectedCave: Cave?,
    canUseMyLocation: Boolean,
    onSet: (Waypoint) -> Unit,
    onSearch: () -> Unit,
    onMapCentre: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = MaterialTheme.mapColors.route, modifier = Modifier.size(26.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(badge, color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }

        Box(Modifier.weight(1f)) {
            Text(
                text = waypoint.label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (waypoint == Waypoint.Unset) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { menuOpen = true }
                    .padding(horizontal = 10.dp, vertical = 12.dp),
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(str(R.string.my_location)) },
                    leadingIcon = { Icon(Icons.Rounded.MyLocation, contentDescription = null) },
                    enabled = canUseMyLocation,
                    onClick = {
                        menuOpen = false
                        onSet(Waypoint.MyLocation)
                    },
                )
                selectedCave?.let { cave ->
                    DropdownMenuItem(
                        text = { Text(str(R.string.selected_cave, cave.displayName), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(Icons.Rounded.Place, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onSet(Waypoint.CavePoint(cave))
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(str(R.string.search_cave_menu)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onSearch()
                    },
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.map_centre)) },
                    leadingIcon = { Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onMapCentre()
                    },
                )
            }
        }

        IconButton(onClick = onUp, enabled = canMoveUp, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = str(R.string.move_up))
        }
        IconButton(onClick = onDown, enabled = canMoveDown, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = str(R.string.move_down))
        }
        IconButton(onClick = onRemove, enabled = canRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = str(R.string.remove))
        }
    }
}
