package com.pczumbel.navigator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.CavePosition
import com.pczumbel.navigator.data.Visit
import com.pczumbel.navigator.data.accessLabel
import com.pczumbel.navigator.data.parseCoordinates
import com.pczumbel.navigator.data.protectionLabel
import kotlinx.coroutines.launch

/** One cave from the cadastre, whether or not it has a known position. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CaveDetailScreen(
    caveKey: String,
    mapVm: MapViewModel,
    onBack: () -> Unit,
    onGoToMap: () -> Unit,
    onLogVisit: () -> Unit,
    onOpenVisit: (Visit) -> Unit,
) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    val caves by container.catalogue.caves.collectAsStateWithLifecycle()
    val visits by mapVm.visits.collectAsStateWithLifecycle()
    val wishes by mapVm.wishes.collectAsStateWithLifecycle()
    val cave = remember(caves, caveKey) { caves?.firstOrNull { caveKey in it.keys } }
    val register = rememberRegister(cave?.ref)
    var positioning by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            PageBar("", onBack) {
                if (cave != null) {
                    WishButton(wishes.any { it.caveKey in cave.keys }) { mapVm.toggleWish(cave.keys, cave.name) }
                }
            }
        },
    ) { padding ->
        if (cave == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (caves == null) CircularProgressIndicator() else Text("This cave is no longer in the catalogue.")
            }
            return@Scaffold
        }
        val custom = cave.entrances.firstOrNull { it.isCustomPosition }

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(cave.name, style = MaterialTheme.typography.headlineMedium)
            Text(
                listOfNotNull(cave.ref, cave.settlement, if (cave.inRegister) null else "Not in the national register")
                    .joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StatRow(
                listOfNotNull(
                    cave.lengthM?.let { formatMetres(it) to "long" },
                    cave.verticalM?.let { formatMetres(it) to "vertical extent" },
                    if (cave.entrances.size > 1) "${cave.entrances.size}" to "entrances" else null,
                ),
                Modifier.padding(top = 20.dp),
            )
            Tags(
                listOfNotNull(cave.protection?.let(::protectionLabel)) + cave.access.map(::accessLabel),
                Modifier.padding(top = 16.dp),
            )
            Spacer(Modifier.height(16.dp))
            // All three fit on one line of a phone.
            val tight = PaddingValues(horizontal = 16.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cave.mainEntrance?.let { entrance ->
                    Button(contentPadding = tight, onClick = {
                        mapVm.showCave(cave)
                        onGoToMap()
                    }) { IconLabel(Icons.Rounded.Map, "Map") }
                    FilledTonalButton(contentPadding = tight, onClick = {
                        mapVm.showCave(cave)
                        mapVm.select(null)
                        mapVm.openPlannerTo(entrance)
                        onGoToMap()
                    }) { IconLabel(Icons.Rounded.Directions, "Directions") }
                }
                OutlinedButton(contentPadding = tight, onClick = onLogVisit) { IconLabel(Icons.Rounded.EditNote, "Log visit") }
            }

            if (cave.entrances.isEmpty()) {
                Panel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Position not known", style = MaterialTheme.typography.titleSmall)
                        Muted(
                            "The register doesn't publish coordinates, and nobody has mapped this cave in " +
                                "OpenStreetMap. If you know where it is, you can add it on this phone.",
                        )
                        TextButton(onClick = { positioning = true }) { Text("Add position") }
                    }
                }
            } else if (custom != null) {
                TextButton(onClick = { positioning = true }) { Text("Change the position you entered") }
            }

            val mine = visits.filter { v -> v.caveKeys.any { it in cave.keys } }
            if (mine.isNotEmpty()) VisitsSection(mine, onOpenVisit)

            (register as? RegisterState.Loaded)?.entry?.images?.takeIf { it.isNotEmpty() }?.let { Gallery(it) }
            if (cave.ref != null) RegisterSection(cave.ref, register)

            if (cave.entrances.size > 1) {
                SectionTitle("Entrances (${cave.entrances.size})")
                cave.entrances.forEach { entrance ->
                    Text(
                        entrance.displayName,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().clickable {
                            mapVm.showCave(entrance)
                            onGoToMap()
                        }.padding(vertical = 10.dp),
                    )
                }
            }
            cave.mainEntrance?.let { OsmSection(it, it.tags) }
        }

        if (positioning) {
            PositionDialog(
                current = custom?.let { "%.6f, %.6f".format(java.util.Locale.ROOT, it.lat, it.lon) } ?: "",
                myPosition = mapVm.lastFix?.let { it.latitude to it.longitude },
                mapCentre = mapVm.camera.lat to mapVm.camera.lon,
                canRemove = custom != null,
                onSave = { (lat, lon) ->
                    positioning = false
                    scope.launch { container.logbook.setPosition(CavePosition(cave.key, cave.name, lat, lon)) }
                },
                onRemove = {
                    positioning = false
                    scope.launch { container.logbook.deletePosition(cave.key) }
                },
                onDismiss = { positioning = false },
            )
        }
    }
}

@Composable
private fun IconLabel(icon: ImageVector, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Text(text, modifier = Modifier.padding(start = 6.dp))
}

@Composable
private fun PositionDialog(
    current: String,
    myPosition: Pair<Double, Double>?,
    mapCentre: Pair<Double, Double>,
    canRemove: Boolean,
    onSave: (Pair<Double, Double>) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    val parsed = parseCoordinates(text)
    fun fill(p: Pair<Double, Double>) {
        // ROOT: a Hungarian locale would write a decimal comma, which can't be read back.
        text = "%.6f, %.6f".format(java.util.Locale.ROOT, p.first, p.second)
    }
    AlertDialog(
        modifier = Modifier.imePadding(),
        onDismissRequest = onDismiss,
        title = { Text("Cave position") },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Coordinates") },
                    placeholder = { Text("47.5329, 19.0161") },
                    isError = text.isNotBlank() && parsed == null,
                    supportingText = {
                        Text(
                            when {
                                text.isBlank() -> "Decimal, or degrees-minutes-seconds"
                                parsed == null -> "Can't read that as coordinates"
                                else -> "%.5f, %.5f".format(java.util.Locale.ROOT, parsed.first, parsed.second)
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { myPosition?.let(::fill) }, enabled = myPosition != null) {
                    Text(if (myPosition != null) "Use my position" else "Use my position (no fix yet)")
                }
                TextButton(onClick = { fill(mapCentre) }) { Text("Use the middle of the map") }
                if (canRemove) TextButton(onClick = onRemove) { Text("Remove position") }
            }
        },
        confirmButton = { TextButton(onClick = { parsed?.let(onSave) }, enabled = parsed != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
