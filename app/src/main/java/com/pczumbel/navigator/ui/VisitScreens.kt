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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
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
import androidx.compose.material3.TopAppBar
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
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.data.Visit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.LocalDate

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
                failed = "This visit no longer exists."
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
                    onFailure = { failed = "A photo couldn't be added: ${it.message}" },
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
            TopAppBar(
                title = { Text(if (vm.isNew) "Log visit" else "Edit visit") },
                navigationIcon = {
                    IconButton(onClick = close) { Icon(Icons.Filled.Close, contentDescription = "Close") }
                },
                actions = {
                    Button(
                        onClick = { vm.save(onDone) },
                        enabled = visit != null && !vm.busy,
                        modifier = Modifier.padding(end = 12.dp),
                    ) { Text("Save") }
                },
            )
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
            Text(visit.caveName, style = MaterialTheme.typography.titleLarge)
            OutlinedButton(onClick = { pickingDate = true }) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(formatDate(visit.date), modifier = Modifier.padding(start = 8.dp))
            }
            val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            OutlinedTextField(
                value = visit.title,
                onValueChange = { vm.edit { copy(title = it) } },
                label = { Text("Title") },
                singleLine = true,
                keyboardOptions = sentences,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = visit.report,
                onValueChange = { vm.edit { copy(report = it) } },
                label = { Text("Trip report") },
                minLines = 6,
                keyboardOptions = sentences,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = visit.companions,
                onValueChange = { vm.edit { copy(companions = it) } },
                label = { Text("With") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            DurationFields(visit.minutesUnderground) { vm.edit { copy(minutesUnderground = it) } }
            Column {
                Text("Rating", style = MaterialTheme.typography.labelLarge)
                Row {
                    (1..5).forEach { n ->
                        // Tapping the current rating again clears it.
                        IconButton(onClick = { vm.edit { copy(rating = n.takeIf { it != rating }) } }) {
                            Icon(
                                if (n <= (visit.rating ?: 0)) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "$n of 5",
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
                            contentDescription = "Photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(110.dp).clip(RoundedCornerShape(10.dp)),
                        )
                        IconButton(onClick = { vm.removePhoto(name) }, modifier = Modifier.align(Alignment.TopEnd)) {
                            Icon(Icons.Filled.Cancel, contentDescription = "Remove photo", tint = Color.White)
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !vm.busy,
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (vm.busy) "Adding…" else "Add photos", modifier = Modifier.padding(start = 8.dp))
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
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
            ) { DatePicker(state) }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(if (vm.isNew) "Discard this visit?" else "Discard changes?") },
            confirmButton = { TextButton(onClick = { vm.discard(onDone) }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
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
        Text("Time underground", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = h,
                onValueChange = { t -> h = t.filter(Char::isDigit).take(3); update() },
                suffix = { Text("h") },
                singleLine = true,
                keyboardOptions = digits,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = m,
                onValueChange = { t -> m = t.filter(Char::isDigit).take(2); update() },
                suffix = { Text("min") },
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
            TopAppBar(
                title = { Text(visit?.let { formatDate(it.date) } ?: "") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Edit visit") }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete visit")
                    }
                },
            )
        },
    ) { padding ->
        val v = visit ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            Text(v.title.ifBlank { v.caveName }, style = MaterialTheme.typography.headlineSmall)
            LinkRow(listOfNotNull(v.caveName, v.settlement).joinToString(" · ")) { onOpenCave(v.caveKey) }
            v.companions.ifBlank { null }?.let { KeyValue("With", it) }
            v.minutesUnderground?.let { KeyValue("Underground", formatMinutes(it)) }
            v.rating?.let { KeyValue("Rating", "★".repeat(it) + "☆".repeat(5 - it)) }
            if (v.photoNames.isNotEmpty()) Gallery(v.photoNames.map(logbook::photo), caption = "your photos")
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
            title = { Text("Delete this visit?") },
            text = { Text("The report and its photos in the app are deleted. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    visit?.let { container.scope.launch { logbook.delete(it) } }
                    onBack()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LinkRow(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(text) }
