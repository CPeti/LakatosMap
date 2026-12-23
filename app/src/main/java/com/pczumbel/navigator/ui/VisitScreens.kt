package com.pczumbel.navigator.ui

import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.Visit
import com.pczumbel.navigator.reason
import com.pczumbel.navigator.str
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private const val DAY_MS = 86_400_000L

/**
 * A visit being written. The draft is kept in saved state on every change, so a long trip report
 * survives Android killing the app in the background.
 */
class VisitEditorViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val container = app.appContainer
    private val logbook = container.logbook
    val isNew = saved.get<String>("id") == null

    /** Null while loading. */
    var draft by mutableStateOf(restore("draft"))
        private set
    private var original: Visit? = restore("original")
    var failed by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    val changed: Boolean get() = draft != original

    private fun restore(key: String): Visit? = saved.get<String>(key)?.let { Json.decodeFromString<Visit>(it) }
    private fun keep(key: String, visit: Visit) {
        saved[key] = Json.encodeToString(Visit.serializer(), visit)
    }

    init {
        if (draft == null) viewModelScope.launch {
            val id = saved.get<String>("id")
            val start = if (id != null) logbook.visit(id).first() else blank()
            if (start == null) {
                failed = str(R.string.visit_gone)
            } else {
                original = start
                keep("original", start)
                draft = start
            }
        }
    }

    private suspend fun blank(): Visit? {
        val key = saved.get<String>("cave") ?: return null
        val cave = container.catalogue.find(key) ?: return null
        val osmId = saved.get<String>("osm")?.toLongOrNull()
        val entrance = cave.entrances.firstOrNull { it.id == osmId } ?: cave.mainEntrance
        return Visit(
            caveKey = cave.key,
            // A position the user typed in has no OSM node behind it.
            osmId = entrance?.id?.takeIf { it > 0 },
            caveName = cave.name,
            settlement = cave.settlement,
            lat = entrance?.lat,
            lon = entrance?.lon,
            epochDay = LocalDate.now().toEpochDay(),
        )
    }

    fun edit(change: Visit.() -> Visit) {
        draft = draft?.change()?.also { keep("draft", it) }
    }

    fun addPhotos(uris: List<Uri>) {
        busy = true
        viewModelScope.launch {
            uris.forEach { uri ->
                logbook.addPhoto(uri).fold(
                    onSuccess = { name -> edit { copy(photos = (photoNames + name).joinToString("\n")) } },
                    onFailure = { failed = str(R.string.photo_failed, it.reason()) },
                )
            }
            busy = false
        }
    }

    fun removePhoto(name: String) = edit { copy(photos = (photoNames - name).joinToString("\n")) }

    fun save(onDone: () -> Unit) {
        val visit = draft ?: return
        busy = true
        viewModelScope.launch {
            logbook.save(visit.copy(title = visit.title.trim(), report = visit.report.trim(), companions = visit.companions.trim()))
            // Only once saved, so the files of a photo taken out are never gone while still listed.
            logbook.deletePhotos(original?.photoNames.orEmpty() - visit.photoNames.toSet())
            // Visiting a cave settles the wish to.
            if (isNew) logbook.setWish(visit.caveKeys, visit.caveName, wished = false)
            onDone()
        }
    }

    /** Drops the draft and any photos copied in for it. */
    fun discard(onDone: () -> Unit) {
        val added = draft?.photoNames.orEmpty() - original?.photoNames.orEmpty().toSet()
        container.scope.launch { logbook.deletePhotos(added) }
        onDone()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisitEditorScreen(onDone: () -> Unit) {
    val vm: VisitEditorViewModel = viewModel()
    val logbook = LocalContext.current.appContainer.logbook
    val visit = vm.draft
    var pickingDate by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val close = { if (vm.changed) confirmDiscard = true else vm.discard(onDone) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) {
        if (it.isNotEmpty()) vm.addPhotos(it)
    }

    BackHandler(onBack = close)

    Scaffold(
        topBar = {
            PageBar(if (vm.isNew) str(R.string.log_visit) else str(R.string.edit_visit), close, Icons.Rounded.Close, str(R.string.close)) {
                Button(
                    onClick = { vm.save(onDone) },
                    enabled = visit != null && !vm.busy,
                    modifier = Modifier.padding(end = 12.dp),
                ) { Text(str(R.string.save)) }
            }
        },
    ) { padding ->
        if (visit == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                vm.failed?.let { Text(it) } ?: CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(visit.caveName, style = MaterialTheme.typography.headlineSmall)
            OutlinedButton(onClick = { pickingDate = true }) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(formatDate(visit.date), modifier = Modifier.padding(start = 8.dp))
            }
            val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            OutlinedTextField(
                value = visit.title,
                onValueChange = { vm.edit { copy(title = it) } },
                label = { Text(str(R.string.title)) },
                singleLine = true,
                keyboardOptions = sentences,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = visit.report,
                onValueChange = { vm.edit { copy(report = it) } },
                label = { Text(str(R.string.trip_report)) },
                minLines = 6,
                keyboardOptions = sentences,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = visit.companions,
                onValueChange = { vm.edit { copy(companions = it) } },
                label = { Text(str(R.string.companions)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            DurationFields(visit.minutesUnderground) { vm.edit { copy(minutesUnderground = it) } }
            Column {
                Text(str(R.string.rating), style = MaterialTheme.typography.labelLarge)
                // The first star lines up with the fields, not its touch target.
                Row(Modifier.offset(x = (-12).dp)) {
                    (1..5).forEach { n ->
                        // Tapping the current rating again clears it.
                        IconButton(onClick = { vm.edit { copy(rating = n.takeIf { it != rating }) } }) {
                            Icon(
                                if (n <= (visit.rating ?: 0)) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = str(R.string.rating_choice, n),
                                tint = if (n <= (visit.rating ?: 0)) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visit.photoNames, key = { it }) { name ->
                    Box {
                        AsyncImage(
                            model = logbook.photo(name),
                            contentDescription = str(R.string.photo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(MaterialTheme.shapes.medium),
                        )
                        IconButton(onClick = { vm.removePhoto(name) }, modifier = Modifier.align(Alignment.TopEnd)) {
                            Icon(Icons.Rounded.Cancel, contentDescription = str(R.string.remove_photo), tint = Color.White)
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !vm.busy,
            ) {
                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (vm.busy) str(R.string.adding) else str(R.string.add_photos), modifier = Modifier.padding(start = 8.dp))
            }
            vm.failed?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        if (pickingDate) {
            val state = rememberDatePickerState(initialSelectedDateMillis = visit.epochDay * DAY_MS)
            DatePickerDialog(
                onDismissRequest = { pickingDate = false },
                confirmButton = {
                    TextButton(onClick = {
                        pickingDate = false
                        // The picker works in UTC midnights, which is what an epoch day is.
                        state.selectedDateMillis?.let { vm.edit { copy(epochDay = Math.floorDiv(it, DAY_MS)) } }
                    }) { Text(str(R.string.ok)) }
                },
                dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(str(R.string.cancel)) } },
            ) { DatePicker(state) }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(if (vm.isNew) str(R.string.discard_visit) else str(R.string.discard_changes)) },
            confirmButton = { TextButton(onClick = { vm.discard(onDone) }) { Text(str(R.string.discard)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(str(R.string.keep_editing)) } },
        )
    }
}

@Composable
private fun DurationFields(minutes: Int?, onChange: (Int?) -> Unit) {
    // Kept as typed: deriving the text from the total would turn a cleared field back into "0".
    var h by remember { mutableStateOf(minutes?.let { (it / 60).toString() } ?: "") }
    var m by remember { mutableStateOf(minutes?.let { (it % 60).toString() } ?: "") }
    fun update() = onChange(
        if (h.isEmpty() && m.isEmpty()) null else ((h.toIntOrNull() ?: 0) * 60 + (m.toIntOrNull() ?: 0)).takeIf { it > 0 },
    )
    val digits = KeyboardOptions(keyboardType = KeyboardType.Number)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(str(R.string.time_underground), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = h,
                onValueChange = { t -> h = t.filter(Char::isDigit).take(3); update() },
                suffix = { Text(str(R.string.unit_hours)) },
                singleLine = true,
                keyboardOptions = digits,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = m,
                onValueChange = { t -> m = t.filter(Char::isDigit).take(2); update() },
                suffix = { Text(str(R.string.unit_minutes)) },
                singleLine = true,
                keyboardOptions = digits,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A finished trip report, to read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisitScreen(id: String, onBack: () -> Unit, onEdit: () -> Unit, onOpenCave: (String) -> Unit) {
    val container = LocalContext.current.appContainer
    val logbook = container.logbook
    val visit by remember(id) { logbook.visit(id) }.collectAsStateWithLifecycle(null)
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            PageBar("", onBack) {
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, contentDescription = str(R.string.edit_visit)) }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = str(R.string.delete_visit))
                }
            }
        },
    ) { padding ->
        val v = visit ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(formatDate(v.date), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(v.title.ifBlank { v.caveName }, style = MaterialTheme.typography.headlineMedium)
            LinkRow(listOfNotNull(v.caveName, v.settlement).joinToString(" · ")) { onOpenCave(v.caveKey) }
            v.rating?.let { Stars(it, Modifier.padding(vertical = 4.dp), size = 22.dp) }
            StatRow(
                listOfNotNull(v.minutesUnderground?.let { formatMinutes(it) to str(R.string.stat_underground) }),
                Modifier.padding(top = 8.dp),
            )
            v.companions.ifBlank { null }?.let { KeyValue(str(R.string.companions), it, Modifier.padding(top = 8.dp)) }
            if (v.photoNames.isNotEmpty()) Gallery(v.photoNames.map(logbook::photo), caption = null)
            if (v.report.isNotBlank()) {
                SelectionContainer {
                    Text(v.report, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 16.dp))
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(str(R.string.delete_visit_confirm)) },
            text = { Text(str(R.string.delete_visit_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    visit?.let { container.scope.launch { logbook.delete(it) } }
                    onBack()
                }) { Text(str(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(str(R.string.cancel)) } },
        )
    }
}

@Composable
private fun LinkRow(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(text) }
