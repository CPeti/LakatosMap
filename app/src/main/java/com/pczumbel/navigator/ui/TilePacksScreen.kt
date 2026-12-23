package com.pczumbel.navigator.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pczumbel.navigator.R
import com.pczumbel.navigator.coordinates
import com.pczumbel.navigator.data.RoutingData
import com.pczumbel.navigator.reason
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.MbtilesImporter
import com.pczumbel.navigator.tiles.TileCacheCleaner
import com.pczumbel.navigator.tiles.TilePackRepository
import com.pczumbel.navigator.tiles.formatBytes
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TilePacksScreen(
    repo: TilePackRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val packs by repo.packs.collectAsStateWithLifecycle()
    var archives by remember { mutableStateOf(MbtilesImporter.listArchives()) }
    var status by remember { mutableStateOf<String?>(null) }
    val routingStates by RoutingData.states.collectAsStateWithLifecycle()

    // Hungary's two tiles are always offered; plus whatever a downloaded area elsewhere needs,
    // plus anything already on disk.
    val routingSegments = remember(packs, routingStates) {
        (RoutingData.HUNGARY + packs.flatMap { RoutingData.segmentsFor(it.boundingBox()) } + routingStates.keys)
            .distinct()
            .sorted()
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = str(R.string.importing)
            val result = MbtilesImporter.import(context, uri)
            archives = MbtilesImporter.listArchives()
            status = result.fold(
                onSuccess = { str(R.string.pack_imported, it.name, formatBytes(it.length())) },
                onFailure = { str(R.string.import_failed, it.reason()) },
            )
        }
    }

    Scaffold(
        topBar = {
            PageBar(str(R.string.offline_maps), onBack)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                GroupLabel(str(R.string.downloaded_areas))
            }

            if (packs.isEmpty()) {
                item {
                    Text(
                        str(R.string.no_areas),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            items(packs, key = { it.id }) { pack ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(pack.name, style = MaterialTheme.typography.titleSmall)
                            val missing = RoutingData.segmentsFor(pack.boundingBox())
                                .filter { routingStates[it] !is RoutingData.State.Installed }
                            Text(
                                if (missing.isEmpty()) {
                                    str(R.string.area_routing_ready)
                                } else {
                                    str(R.string.area_routing_needs, missing.joinToString())
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (missing.isEmpty()) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Text(
                                str(R.string.pack_details, pack.zoomMin, pack.zoomMax, pack.tileCount, formatBytes(pack.estimatedBytes)),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                coordinates(pack.south, pack.west, 4) + " → " + coordinates(pack.north, pack.east, 4),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                // Tiles first, then the bookkeeping row: if eviction fails we
                                // still want the pack listed rather than orphaning its tiles.
                                TileCacheCleaner.deleteArea(context, pack)
                                    .onFailure { status = str(R.string.clear_tiles_failed, it.reason()) }
                                repo.remove(pack.id)
                            }
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = str(R.string.delete_area))
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                RoutingDataSection(segments = routingSegments, states = routingStates)
            }

            item {
                Spacer(Modifier.height(8.dp))
                GroupLabel(str(R.string.imported_packs))
                Text(
                    str(R.string.import_mbtiles_about),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(str(R.string.import_mbtiles))
                }
                status?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
            }

            items(archives, key = { it.absolutePath }) { archive: File ->
                Panel(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(archive.name, style = MaterialTheme.typography.titleSmall)
                            Text(formatBytes(archive.length()), style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = {
                            MbtilesImporter.delete(archive)
                            archives = MbtilesImporter.listArchives()
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = str(R.string.delete_archive))
                        }
                    }
                }
            }
        }
    }
}
