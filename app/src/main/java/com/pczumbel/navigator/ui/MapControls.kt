package com.pczumbel.navigator.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationSearching
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.map.ScaleMode
import com.pczumbel.navigator.map.ringSpacing
import com.pczumbel.navigator.map.roundDistanceLabel
import com.pczumbel.navigator.map.roundDistanceWithin
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.DownloadState
import com.pczumbel.navigator.ui.theme.mapColors

/** The search bar at rest: a full-width target that opens [CaveSearchBar]. */
@Composable
fun SearchPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                str(R.string.search_caves),
                style = MaterialTheme.typography.bodyLarge,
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
            str(R.string.offline_mode),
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
        color = MaterialTheme.mapColors.event,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Flag, contentDescription = null)
            Column(Modifier.weight(1f).padding(start = 8.dp, top = 4.dp, bottom = 4.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(str(R.string.visited_progress, visited, total), style = MaterialTheme.typography.labelSmall)
            }
            TextButton(
                onClick = onPlanRoute,
                enabled = !routing && visited < total,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            ) { Text(str(R.string.plan_route)) }
            IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, contentDescription = str(R.string.search_caves)) }
            IconButton(onClick = onExit) { Icon(Icons.Rounded.Close, contentDescription = str(R.string.exit_event_mode)) }
        }
    }
}

@Composable
fun CompassButton(orientation: Float, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            // Needle points to north on the map: the map is drawn rotated by the orientation,
            // so north on screen is at that same angle.
            Icon(
                Icons.Rounded.Navigation,
                contentDescription = str(R.string.reset_to_north),
                tint = MaterialTheme.mapColors.north,
                modifier = Modifier.size(28.dp).rotate(orientation),
            )
        }
    }
}

@Composable
fun DownloadProgressCard(state: DownloadState.Running, onCancel: () -> Unit) {
    MapPanel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                str(
                    R.string.download_progress, state.layerLabel, state.layerIndex, state.layerCount,
                    state.currentZoom, state.done, state.total,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { state.fraction }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onCancel) { Text(str(R.string.cancel)) }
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

/** The map's scale. Tapping it switches between the ruler and rings round your position. */
@Composable
fun ScaleButton(mode: ScaleMode, metresPerPixel: Double, hasPosition: Boolean, onSwitch: () -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val rings = mode == ScaleMode.RINGS
    val metres = if (rings) ringSpacing(metresPerPixel, density) else roundDistanceWithin(110 * density * metresPerPixel)
    Surface(
        onClick = onSwitch,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
        modifier = modifier.semantics { contentDescription = if (rings) str(R.string.scale_to_ruler) else str(R.string.scale_to_rings) },
    ) {
        if (rings) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TrackChanges, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (hasPosition) roundDistanceLabel(metres) else str(R.string.no_position_yet),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        } else {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(roundDistanceLabel(metres), style = MaterialTheme.typography.titleSmall)
                val colour = LocalContentColor.current
                Canvas(Modifier.width((metres / metresPerPixel / density).dp).height(6.dp)) {
                    val line = 2.dp.toPx()
                    val half = line / 2
                    // Ends measured to the outside of the ticks, which is the full distance.
                    drawLine(colour, Offset(0f, size.height - half), Offset(size.width, size.height - half), line)
                    drawLine(colour, Offset(half, 0f), Offset(half, size.height), line)
                    drawLine(colour, Offset(size.width - half, 0f), Offset(size.width - half, size.height), line)
                }
            }
        }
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
    show3d: Boolean,
    locateMode: LocateMode,
    onLayers: () -> Unit,
    onToggle3d: () -> Unit,
    onEvents: () -> Unit,
    onDirections: () -> Unit,
    onToggleCaves: () -> Unit,
    onLocate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy) CircularProgressIndicator(modifier = Modifier.size(24.dp))
        // One rail for what the map shows and does; locating is used most, so it stands alone.
        Rail {
            RailButton(rememberVectorPainter(Icons.Rounded.Layers), str(R.string.map_layers), active = false, onLayers)
            RailButton(if (show3d) str(R.string.back_to_2d) else str(R.string.show_in_3d), active = show3d, onToggle3d) {
                Text(str(R.string.button_3d), style = MaterialTheme.typography.titleMedium)
            }
            if (showEvents) {
                RailButton(
                    rememberVectorPainter(Icons.Rounded.Flag), str(R.string.events), active = eventMode, onEvents,
                    activeColor = MaterialTheme.mapColors.event, activeTint = Color.White,
                )
            }
            RailButton(rememberVectorPainter(Icons.Rounded.Directions), str(R.string.directions), active = plannerOpen, onDirections)
            RailButton(
                painterResource(R.drawable.ic_cave_toggle),
                if (cavesVisible) str(R.string.hide_caves) else str(R.string.show_caves),
                active = cavesVisible,
                onToggleCaves,
            )
        }
        Rail {
            RailButton(
                rememberVectorPainter(
                    when (locateMode) {
                        LocateMode.OFF -> Icons.Rounded.LocationSearching
                        LocateMode.FOLLOW -> Icons.Rounded.MyLocation
                        LocateMode.FOLLOW_ROTATE -> Icons.Rounded.Explore
                    },
                ),
                when (locateMode) {
                    LocateMode.OFF -> str(R.string.centre_on_me)
                    LocateMode.FOLLOW -> str(R.string.align_to_heading)
                    LocateMode.FOLLOW_ROTATE -> str(R.string.stop_following)
                },
                active = locateMode != LocateMode.OFF,
                onLocate,
            )
        }
    }
}

@Composable
private fun Rail(content: @Composable ColumnScope.() -> Unit) = Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shadowElevation = 4.dp,
) { Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content) }

@Composable
private fun RailButton(
    painter: Painter,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    activeTint: Color = MaterialTheme.colorScheme.onPrimary,
) = RailButton(description, active, onClick, activeColor, activeTint) {
    Icon(painter, contentDescription = null, modifier = Modifier.size(24.dp))
}

@Composable
private fun RailButton(
    description: String,
    active: Boolean,
    onClick: () -> Unit,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    activeTint: Color = MaterialTheme.colorScheme.onPrimary,
    content: @Composable () -> Unit,
) {
    val background by animateColorAsState(if (active) activeColor else Color.Transparent, label = "rail")
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = background,
            contentColor = if (active) activeTint else MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier.size(48.dp).semantics { contentDescription = description },
    ) {
        content()
    }
}
