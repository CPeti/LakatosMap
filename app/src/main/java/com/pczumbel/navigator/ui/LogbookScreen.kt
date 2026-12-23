package com.pczumbel.navigator.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.CaveRepository
import com.pczumbel.navigator.data.Visit
import com.pczumbel.navigator.data.VisitedEventPoint
import com.pczumbel.navigator.data.ExpeditionCaves
import com.pczumbel.navigator.data.osmKey
import com.pczumbel.navigator.plural
import com.pczumbel.navigator.reason
import com.pczumbel.navigator.str
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.launch

/** One cave with every visit to it, newest first. */
private data class VisitedCave(val key: String, val visits: List<Visit>)

/** Visits logged from different entrances, or before a cave got its number, still make one cave. */
private fun groupByCave(visits: List<Visit>): List<VisitedCave> {
    val groups = mutableListOf<Pair<MutableSet<String>, MutableList<Visit>>>()
    for (visit in visits) {
        val group = groups.firstOrNull { (keys, _) -> visit.caveKeys.any { it in keys } }
            ?: (mutableSetOf<String>() to mutableListOf<Visit>()).also { groups += it }
        group.first += visit.caveKeys
        group.second += visit
    }
    return groups.map { (_, v) -> VisitedCave(v.first().caveKey, v) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogbookScreen(mapVm: MapViewModel, onOpenVisit: (Visit) -> Unit, onOpenCave: (String) -> Unit) {
    val container = LocalContext.current.appContainer
    val logbook = container.logbook
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val visits by mapVm.visits.collectAsStateWithLifecycle()
    val wishes by mapVm.wishes.collectAsStateWithLifecycle()
    val eventCaves by remember { container.events.visitedCaves() }.collectAsStateWithLifecycle(emptyList())
    val caves = remember(visits) { groupByCave(visits) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var importingEvents by remember { mutableStateOf(false) }

    // On the app's scope: leaving the tab must not cut an export off halfway.
    fun report(work: suspend () -> String) = container.scope.launch {
        val message = work()
        scope.launch { snackbar.showSnackbar(message) }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) report {
            logbook.export(uri).fold({ plural(R.plurals.exported_visits, it) }, { str(R.string.export_failed, it.reason()) })
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report {
            logbook.import(uri).fold({ plural(R.plurals.imported_visits, it) }, { str(R.string.import_failed, it.reason()) })
        }
    }

    TabScaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        header = {
            Column {
                ScreenHeader(str(R.string.tab_logbook)) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.logbook_options))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(str(R.string.export_menu)) }, onClick = {
                            menuOpen = false
                            exporter.launch(str(R.string.export_file, LocalDate.now().toString()) + ".zip")
                        })
                        DropdownMenuItem(text = { Text(str(R.string.import_menu)) }, onClick = {
                            menuOpen = false
                            importer.launch(arrayOf("application/zip", "application/octet-stream"))
                        })
                        if (eventCaves.isNotEmpty()) {
                            DropdownMenuItem(text = { Text(str(R.string.import_events_menu)) }, onClick = {
                                menuOpen = false
                                importingEvents = true
                            })
                        }
                    }
                }
                if (visits.isNotEmpty()) {
                    val minutes = visits.sumOf { it.minutesUnderground ?: 0 }
                    StatRow(
                        listOfNotNull(
                            "${visits.size}" to plural(R.plurals.visit_word, visits.size),
                            "${caves.size}" to plural(R.plurals.cave_word, caves.size),
                            if (minutes > 0) formatMinutes(minutes) to str(R.string.stat_underground) else null,
                        ),
                        Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                listOf(str(R.string.visits_tab), str(R.string.tab_caves), str(R.string.want_to_visit)).forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                }
            }
            when (tab) {
                0 -> if (visits.isEmpty()) {
                    EmptyState(str(R.string.no_visits), str(R.string.no_visits_hint))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        visits.groupBy { it.date.year }.forEach { (year, trips) ->
                            item(key = "year $year") {
                                GroupLabel(
                                    "$year · " + plural(R.plurals.visits, trips.size),
                                    Modifier.padding(start = 20.dp, top = 20.dp, bottom = 4.dp),
                                )
                            }
                            items(trips, key = { it.id }) { visit ->
                                VisitRow(visit, visit.photoNames.firstOrNull()?.let(logbook::photo)) { onOpenVisit(visit) }
                            }
                        }
                    }
                }
                1 -> if (caves.isEmpty()) {
                    EmptyState(str(R.string.no_caves), str(R.string.no_caves_hint))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(caves, key = { it.key }) { cave ->
                            val last = cave.visits.first()
                            TwoLineRow(
                                last.caveName,
                                plural(R.plurals.visits, cave.visits.size) + " · " + str(R.string.last_visit, formatDate(last.date)),
                                mark = { CaveMark(visited = true, onMap = true) },
                            ) { onOpenCave(cave.key) }
                        }
                    }
                }
                else -> if (wishes.isEmpty()) {
                    EmptyState(str(R.string.no_wishes), str(R.string.no_wishes_hint))
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(wishes, key = { it.caveKey }) { wish ->
                            TwoLineRow(
                                wish.caveName,
                                when {
                                    ExpeditionCaves.owns(wish.caveKey) -> str(R.string.hse_short)
                                    wish.caveKey.startsWith("osm:") -> null
                                    else -> wish.caveKey
                                },
                                mark = {
                                    Icon(Icons.Rounded.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                },
                            ) {
                                onOpenCave(wish.caveKey)
                            }
                        }
                    }
                }
            }
        }
    }

    if (importingEvents) {
        ImportEventsDialog(
            points = eventCaves,
            onImport = { points ->
                importingEvents = false
                report {
                    val fresh = eventVisits(points, visits, container.caves)
                    logbook.saveAll(fresh)
                    if (fresh.isEmpty()) str(R.string.import_events_none) else plural(R.plurals.added_visits, fresh.size)
                }
            },
            onDismiss = { importingEvents = false },
        )
    }
}

/** Visits for ticked-off event caves, leaving out any cave already logged on that day. */
private suspend fun eventVisits(points: List<VisitedEventPoint>, existing: List<Visit>, caves: CaveRepository): List<Visit> =
    points.mapNotNull { (point, eventName) ->
        val osmId = point.caveId ?: return@mapNotNull null
        val at = point.visitedAtEpochMs ?: return@mapNotNull null
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val cave = caves.byId(osmId)
        Visit(
            // Derived from the tick itself, so importing an event twice can't add it twice.
            id = UUID.nameUUIDFromBytes("event:${point.id}:$at".toByteArray()).toString(),
            caveKey = cave?.key ?: osmKey(osmId),
            osmId = osmId,
            caveName = cave?.displayName ?: point.name,
            lat = point.lat,
            lon = point.lon,
            epochDay = day,
            title = eventName,
        )
    }.filterNot { new ->
        existing.any { it.id == new.id || (it.epochDay == new.epochDay && it.caveKeys.any { k -> k in new.caveKeys }) }
    }

@Composable
private fun ImportEventsDialog(
    points: List<VisitedEventPoint>,
    onImport: (List<VisitedEventPoint>) -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(str(R.string.import_events)) },
    text = {
        Column {
            Text(str(R.string.import_events_hint))
            points.groupBy { it.point.eventId }.values.forEach { group ->
                TwoLineRow(group.first().eventName, plural(R.plurals.caves_visited, group.size)) { onImport(group) }
            }
        }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
)

@Composable
private fun VisitRow(visit: Visit, photo: java.io.File?, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    ArchBox {
        if (photo != null) {
            AsyncImage(
                model = photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                "${visit.date.dayOfMonth}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(visit.caveName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                formatDate(visit.date),
                visit.title.ifBlank { null },
                visit.minutesUnderground?.let(::formatMinutes),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        visit.rating?.let { Stars(it) }
    }
}

@Composable
private fun TwoLineRow(title: String, detail: String?, mark: (@Composable () -> Unit)? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick)
        // Without a mark it is a row in a dialog, which has margins of its own.
        .padding(horizontal = if (mark != null) 20.dp else 0.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    mark?.invoke()
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
