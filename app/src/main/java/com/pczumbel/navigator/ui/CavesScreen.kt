package com.pczumbel.navigator.ui

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.CatalogueCave
import com.pczumbel.navigator.data.CaveFilter
import com.pczumbel.navigator.data.CaveSort
import com.pczumbel.navigator.data.accessLabel
import com.pczumbel.navigator.data.filterCaves
import com.pczumbel.navigator.data.foldAccents
import com.pczumbel.navigator.data.formatDistance
import com.pczumbel.navigator.data.protectionLabel
import com.pczumbel.navigator.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

class CavesViewModel(app: Application) : AndroidViewModel(app) {

    private val container = app.appContainer

    /** Where distances are measured from. */
    data class Origin(val lat: Double, val lon: Double, val isMyLocation: Boolean)

    data class Listing(
        val filter: CaveFilter,
        val caves: List<CatalogueCave>,
        val visited: Set<String>,
        val wished: Set<String>,
        val origin: Origin,
    )

    /** Text field state lives apart from the filter flow so typing never waits for filtering. */
    var query by mutableStateOf("")
        private set
    val filter = MutableStateFlow(CaveFilter())
    private val origin = MutableStateFlow(Origin(47.4979, 19.0402, false))

    fun search(text: String) {
        query = text
        filter.value = filter.value.copy(query = text)
    }

    fun update(change: CaveFilter.() -> CaveFilter) {
        filter.value = filter.value.change()
    }

    fun clearFilters() = update { CaveFilter(query = query, sort = sort) }

    /** Taken when the tab opens, not live: a list that reorders itself while you read is no use. */
    fun measureFrom(from: Origin) {
        origin.value = from
    }

    /** Null until the catalogue has loaded. */
    val listing = combine(
        container.catalogue.caves, filter, container.logbook.visits, container.logbook.wishes, origin,
    ) { caves, filter, visits, wishes, from ->
        if (caves == null) return@combine null
        val visited = visits.flatMapTo(HashSet()) { it.caveKeys }
        val wished = wishes.mapTo(HashSet()) { it.caveKey }
        Listing(filter, filterCaves(caves, filter, visited, wished, from.lat, from.lon), visited, wished, from)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settlements = combine(container.catalogue.caves, filter) { caves, _ ->
        caves.orEmpty().mapNotNull { it.settlement }.distinct().sortedBy(::foldAccents)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

private val LENGTHS = listOf(10, 50, 200, 1000)
private val DEPTHS = listOf(10, 30, 50, 100)
private val PROTECTION = listOf("védett", "megkülönböztetetten védett", "fokozottan védett")
private val ACCESS = listOf(
    "NPI hozzájárulásával látogatható (jogszabályban nevesített)",
    "magánterületen nyíló",
    "lezárt",
    "fokozottan védett területen nyíló",
    "beomlott, jelenleg nem látogatható",
)

/** The cadastre: every cave in the national register, plus map entrances it doesn't list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CavesScreen(mapVm: MapViewModel, onOpenCave: (CatalogueCave) -> Unit) {
    val vm: CavesViewModel = viewModel()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val listing by vm.listing.collectAsStateWithLifecycle()
    var showSettlements by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        val fix = mapVm.lastFix
        vm.measureFrom(
            if (fix != null) CavesViewModel.Origin(fix.latitude, fix.longitude, true)
            else CavesViewModel.Origin(mapVm.camera.lat, mapVm.camera.lon, false),
        )
    }
    // A changed search, filter or sort starts from the top; coming back from a cave does not. Keyed
    // on the filter of the list on screen, so it runs once the new list is in place: any earlier, and
    // the list would follow the cave that used to be first to wherever it is now.
    var shownFilter by remember { mutableStateOf<CaveFilter?>(null) }
    LaunchedEffect(listing?.filter) {
        val now = listing?.filter ?: return@LaunchedEffect
        if (shownFilter != null && shownFilter != now) listState.scrollToItem(0)
        shownFilter = now
    }

    TabScaffold(
        header = {
            ScreenHeader(str(R.string.tab_caves), listing?.let { str(R.string.list_count, it.caves.size) }) {
                SortMenu(filter.sort) { vm.update { copy(sort = it) } }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SearchField(
                value = vm.query,
                onValueChange = vm::search,
                placeholder = str(R.string.list_search_hint),
                modifier = Modifier.padding(horizontal = 16.dp),
                trailing = if (vm.query.isEmpty()) null else {
                    {
                        IconButton(onClick = { vm.search("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear_search))
                        }
                    }
                },
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (filter.active) TextButton(onClick = vm::clearFilters) { Text(str(R.string.clear)) }
                ToggleChip(str(R.string.filter_on_map), filter.onMap) { vm.update { copy(onMap = !onMap) } }
                ChoiceChip(
                    label = str(R.string.length), chosen = filter.minLengthM, options = LENGTHS,
                    text = { str(R.string.over_metres, it) }, onChoose = { vm.update { copy(minLengthM = it) } },
                )
                ChoiceChip(
                    label = str(R.string.depth), chosen = filter.minVerticalM, options = DEPTHS,
                    text = { str(R.string.over_metres_deep, it) }, onChoose = { vm.update { copy(minVerticalM = it) } },
                )
                ChoiceChip(
                    label = str(R.string.visited), chosen = filter.visited, options = listOf(true, false),
                    text = { if (it) str(R.string.visited) else str(R.string.not_visited) }, onChoose = { vm.update { copy(visited = it) } },
                )
                ToggleChip(str(R.string.want_to_visit), filter.wished) { vm.update { copy(wished = !wished) } }
                FilterChip(
                    selected = filter.settlement != null,
                    onClick = { showSettlements = true },
                    label = { Text(filter.settlement ?: str(R.string.settlement)) },
                    trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null) },
                    shape = CircleShape,
                )
                ChoiceChip(
                    label = str(R.string.protection), chosen = filter.protection, options = PROTECTION,
                    text = ::protectionLabel, onChoose = { vm.update { copy(protection = it) } },
                )
                ChoiceChip(
                    label = str(R.string.access), chosen = filter.access, options = ACCESS,
                    text = ::accessLabel, onChoose = { vm.update { copy(access = it) } },
                )
            }
            if (filter.sort == CaveSort.DISTANCE && listing?.origin?.isMyLocation == false) {
                Text(
                    str(R.string.distance_from_centre),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            val shown = listing
            when {
                shown == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                shown.caves.isEmpty() -> EmptyState(str(R.string.no_caves_match), str(R.string.no_caves_match_hint))
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(shown.caves, key = { it.key }) { cave ->
                        CaveRow(
                            cave = cave,
                            visited = cave.keys.any { it in shown.visited },
                            wished = cave.keys.any { it in shown.wished },
                            distance = cave.distanceFrom(shown.origin.lat, shown.origin.lon),
                            onClick = { onOpenCave(cave) },
                        )
                    }
                }
            }
        }
    }

    if (showSettlements) {
        SettlementDialog(
            settlements = vm.settlements.collectAsStateWithLifecycle().value,
            chosen = filter.settlement,
            onChoose = {
                showSettlements = false
                vm.update { copy(settlement = it) }
            },
            onDismiss = { showSettlements = false },
        )
    }
}

@Composable
private fun CaveRow(cave: CatalogueCave, visited: Boolean, wished: Boolean, distance: Double?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CaveMark(visited = visited, onMap = cave.entrances.isNotEmpty())
        Column(Modifier.weight(1f)) {
            Text(cave.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    cave.settlement ?: if (cave.inRegister) null else str(if (cave.isExpedition) R.string.hse_short else R.string.map_only),
                    distance?.let { str(R.string.distance_away, formatDistance(it)) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (wished) {
            Icon(
                Icons.Rounded.Star,
                contentDescription = str(R.string.want_to_visit),
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            cave.lengthM?.let { Text(formatMetres(it), style = MaterialTheme.typography.titleSmall) }
            cave.verticalM?.let {
                Text(
                    "↕ " + formatMetres(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SortMenu(sort: CaveSort, onChoose: (CaveSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = str(R.string.sort))
            Text(sort.label, modifier = Modifier.padding(start = 6.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CaveSort.entries.forEach {
                DropdownMenuItem(
                    text = { Text(it.label) },
                    trailingIcon = { if (it == sort) Icon(Icons.Rounded.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onChoose(it)
                    },
                )
            }
        }
    }
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) =
    FilterChip(selected = on, onClick = onClick, label = { Text(label) }, shape = CircleShape)

@Composable
private fun <T : Any> ChoiceChip(
    label: String,
    chosen: T?,
    options: List<T>,
    text: (T) -> String,
    onChoose: (T?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = chosen != null,
            onClick = { open = true },
            label = { Text(chosen?.let(text) ?: label) },
            trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, contentDescription = null) },
            shape = CircleShape,
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(str(R.string.any)) },
                onClick = {
                    open = false
                    onChoose(null)
                },
            )
            options.forEach {
                DropdownMenuItem(
                    text = { Text(text(it)) },
                    trailingIcon = { if (it == chosen) Icon(Icons.Rounded.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onChoose(it)
                    },
                )
            }
        }
    }
}

@Composable
private fun SettlementDialog(
    settlements: List<String>,
    chosen: String?,
    onChoose: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    val shown = remember(text, settlements) {
        val needle = foldAccents(text)
        settlements.filter { needle in foldAccents(it) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(str(R.string.settlement)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text(str(R.string.search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(shown, key = { it }) {
                        Text(
                            it,
                            color = if (it == chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.fillMaxWidth().clickable { onChoose(it) }.padding(vertical = 12.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onChoose(null) }) { Text(str(R.string.any_settlement)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } },
    )
}
