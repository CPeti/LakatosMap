package com.pczumbel.navigator.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.data.RoutingData
import com.pczumbel.navigator.map.AVG_TILE_BYTES
import com.pczumbel.navigator.map.LayerSource
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.TilePackDownloader
import com.pczumbel.navigator.tiles.formatBytes
import org.osmdroid.util.BoundingBox

@Composable
fun DownloadAreaSheet(
    downloader: TilePackDownloader,
    layers: List<LayerSource>,
    currentZoom: Int,
    boundingBoxProvider: () -> BoundingBox,
    onStart: (name: String, zoomMin: Int, zoomMax: Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var zoomMin by remember { mutableStateOf(currentZoom.coerceIn(8, 16)) }
    var zoomMax by remember { mutableStateOf((currentZoom + 2).coerceIn(zoomMin, 17)) }

    val box = boundingBoxProvider()
    val downloadable = downloader.downloadableOf(layers)
    val skipped = layers - downloadable.toSet()
    val estimate = remember(zoomMin, zoomMax, box.latNorth, box.lonWest, downloadable) {
        downloadable.sumOf { downloader.estimateTiles(it, box, zoomMin, zoomMax) }
    }

    Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
        Text(str(R.string.download_area), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            str(R.string.download_area_hint),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(str(R.string.name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        ZoomStepper(str(R.string.min_zoom), zoomMin, 6, zoomMax) { zoomMin = it }
        ZoomStepper(str(R.string.max_zoom), zoomMax, zoomMin, 17) { zoomMax = it }

        Spacer(Modifier.height(12.dp))
        Text(
            str(R.string.download_estimate, estimate, formatBytes(estimate * AVG_TILE_BYTES)),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (downloadable.isNotEmpty()) {
            Text(
                str(R.string.download_includes, downloadable.joinToString(", ") { it.label }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (skipped.isNotEmpty()) {
            Text(
                str(R.string.download_skips, skipped.joinToString(", ") { it.label }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        // Offer the routing tile(s) this area falls in, so "downloaded area" means map *and*
        // directions work offline. Ticked by default; already-installed tiles aren't listed.
        val missingRouting = remember(box.latNorth, box.lonWest, box.latSouth, box.lonEast) {
            RoutingData.segmentsFor(box).filterNot { RoutingData.isInstalled(it) }
        }
        var withRouting by remember { mutableStateOf(true) }
        if (missingRouting.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = withRouting, onCheckedChange = { withRouting = it })
                Column {
                    Text(str(R.string.also_routing_data), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        str(
                            R.string.routing_data_scope,
                            missingRouting.joinToString(),
                            missingRouting.joinToString(" + ") { ROUTING_DATA_SIZES[it] ?: str(R.string.size_unknown) },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (withRouting) missingRouting.forEach { RoutingData.download(it) }
                onStart(name, zoomMin, zoomMax)
            },
            enabled = estimate in 1..200_000,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(str(R.string.start_download))
        }
    }
}

@Composable
private fun ZoomStepper(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }, enabled = value > min) {
            Text("−")
        }
        Text(
            text = value.toString(),
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        OutlinedButton(onClick = { onChange((value + 1).coerceAtMost(max)) }, enabled = value < max) {
            Text("+")
        }
    }
}
