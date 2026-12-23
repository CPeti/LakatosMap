package com.pczumbel.navigator.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.data.RoutingData
import com.pczumbel.navigator.str
import com.pczumbel.navigator.tiles.formatBytes

/** Approximate sizes, for the confirmation text before the real Content-Length is known. */
internal val ROUTING_DATA_SIZES = mapOf("E15_N45" to "~124 MB", "E20_N45" to "~65 MB", "E15_N40" to "~53 MB")

private val KNOWN_COVERAGE = mapOf(
    "E15_N45" to R.string.coverage_west,
    "E20_N45" to R.string.coverage_east,
    "E15_N40" to R.string.coverage_adriatic,
)

@Composable
fun RoutingDataSection(
    segments: List<String>,
    states: Map<String, RoutingData.State>,
) {
    Column(Modifier.fillMaxWidth()) {
        GroupLabel(str(R.string.routing_data))
        Text(
            str(R.string.routing_data_about),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        segments.forEach { segment ->
            val state = states[segment] ?: RoutingData.State.Missing
            Panel(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(segment, style = MaterialTheme.typography.titleSmall)
                        KNOWN_COVERAGE[segment]?.let {
                            Text(str(it), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            text = when (state) {
                                RoutingData.State.Missing -> str(R.string.not_downloaded, ROUTING_DATA_SIZES[segment] ?: str(R.string.size_unknown))
                                is RoutingData.State.Downloading ->
                                    if (state.total > 0) {
                                        str(R.string.downloading, formatBytes(state.bytes), formatBytes(state.total))
                                    } else {
                                        str(R.string.starting_download)
                                    }
                                is RoutingData.State.Installed -> str(R.string.ready_offline, formatBytes(state.bytes))
                                is RoutingData.State.Failed -> str(R.string.failed, state.message)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = when (state) {
                                is RoutingData.State.Installed -> MaterialTheme.colorScheme.primary
                                is RoutingData.State.Failed -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        if (state is RoutingData.State.Downloading) {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { state.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    when (state) {
                        is RoutingData.State.Installed -> IconButton(onClick = { RoutingData.delete(segment) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = str(R.string.delete_routing_data))
                        }
                        is RoutingData.State.Downloading -> IconButton(onClick = { RoutingData.cancel(segment) }) {
                            Icon(Icons.Rounded.Close, contentDescription = str(R.string.cancel_download))
                        }
                        else -> IconButton(onClick = { RoutingData.download(segment) }) {
                            Icon(Icons.Rounded.Download, contentDescription = str(R.string.download_routing_data))
                        }
                    }
                }
            }
        }
    }
}
