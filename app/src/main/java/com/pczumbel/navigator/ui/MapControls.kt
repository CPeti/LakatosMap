package com.pczumbel.navigator.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.tiles.DownloadState

private val EventOrange = Color(0xFFE8590C)

/** The search bar at rest: a full-width target that opens [CaveSearchBar]. */
@Composable
fun SearchPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Search caves",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** Offline mode survives restarts, so say when it's on: otherwise blank tiles look like a fault. */
@Composable
fun OfflineBadge() {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.inverseSurface) {
        Text(
            "Offline mode",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** Which event, progress, and the things you do mid-course. */
@Composable
fun EventBanner(
    name: String,
    visited: Int,
    total: Int,
    routing: Boolean,
    onPlanRoute: () -> Unit,
    onSearch: () -> Unit,
    onExit: () -> Unit,
) {
    Surface(
        color = EventOrange,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Flag, contentDescription = null)
            Column(Modifier.weight(1f).padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("$visited/$total visited", style = MaterialTheme.typography.labelSmall)
            }
            TextButton(
                onClick = onPlanRoute,
                enabled = !routing && visited < total,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) { Text("Plan route") }
            IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, contentDescription = "Search caves") }
            IconButton(onClick = onExit) { Icon(Icons.Filled.Close, contentDescription = "Exit event mode") }
        }
    }
}

@Composable
fun CompassButton(orientation: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Needle points to north on the map: the map is drawn rotated by the orientation,
            // so north on screen is at that same angle.
            Icon(
                Icons.Filled.Navigation,
                contentDescription = "Reset to north",
                tint = Color(0xFFD93025),
                modifier = Modifier.size(28.dp).rotate(orientation),
            )
        }
    }
}

@Composable
fun DownloadProgressCard(state: DownloadState.Running, onCancel: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${state.layerLabel} (${state.layerIndex}/${state.layerCount}) — " +
                    "z${state.currentZoom}, ${state.done}/${state.total} tiles",
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
fun StatusMessage(message: String) {
    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = MaterialTheme.shapes.small) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** The thumb-reach column: things toggled while looking at the map. */
@Composable
fun MapSideButtons(
    busy: Boolean,
    showEvents: Boolean,
    eventMode: Boolean,
    plannerOpen: Boolean,
    cavesVisible: Boolean,
    locateMode: LocateMode,
    onLayers: () -> Unit,
    onEvents: () -> Unit,
    onDirections: () -> Unit,
    onToggleCaves: () -> Unit,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) CircularProgressIndicator(modifier = Modifier.size(24.dp))
        SideButton(rememberVectorPainter(Icons.Filled.Layers), "Map layers", active = false, onLayers)
        if (showEvents) {
            SideButton(
                rememberVectorPainter(Icons.Filled.Flag), "Events", active = eventMode, onEvents,
                activeColor = EventOrange, activeTint = Color.White,
            )
        }
        SideButton(rememberVectorPainter(Icons.Filled.Directions), "Directions", active = plannerOpen, onDirections)
        SideButton(
            painterResource(R.drawable.ic_cave_toggle),
            if (cavesVisible) "Hide caves" else "Show caves",
            active = cavesVisible,
            onToggleCaves,
        )
        SideButton(
            rememberVectorPainter(
                when (locateMode) {
                    LocateMode.OFF -> Icons.Filled.LocationSearching
                    LocateMode.FOLLOW -> Icons.Filled.MyLocation
                    LocateMode.FOLLOW_ROTATE -> Icons.Filled.Explore
                },
            ),
            when (locateMode) {
                LocateMode.OFF -> "Centre on my location"
                LocateMode.FOLLOW -> "Align map to heading"
                LocateMode.FOLLOW_ROTATE -> "Stop following"
            },
            active = locateMode != LocateMode.OFF,
            onLocate,
        )
    }
}

@Composable
private fun SideButton(
    painter: Painter,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    activeTint: Color = MaterialTheme.colorScheme.onPrimary,
) {
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = if (active) activeColor else MaterialTheme.colorScheme.surface,
        contentColor = if (active) activeTint else MaterialTheme.colorScheme.onSurface,
    ) {
        Icon(painter, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}
