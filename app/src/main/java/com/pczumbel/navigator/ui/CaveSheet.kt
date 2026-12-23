package com.pczumbel.navigator.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.pczumbel.navigator.R
import com.pczumbel.navigator.Strings
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.coordinates
import com.pczumbel.navigator.data.Cadastre
import com.pczumbel.navigator.data.CadastreEntry
import com.pczumbel.navigator.data.Cave
import com.pczumbel.navigator.data.ExpeditionCaves
import com.pczumbel.navigator.data.Visit
import com.pczumbel.navigator.data.explorationLabel
import com.pczumbel.navigator.data.featureLabel
import com.pczumbel.navigator.data.formatDistance
import com.pczumbel.navigator.data.protectionLabel
import com.pczumbel.navigator.data.registerLabel
import com.pczumbel.navigator.plural
import com.pczumbel.navigator.reason
import com.pczumbel.navigator.str
import java.text.DateFormat
import java.util.Date
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface RegisterState {
    data object None : RegisterState
    data object Loading : RegisterState
    /** [saved]: from the on-phone cache; [refreshing]: a live fetch is still in flight. */
    data class Loaded(val entry: CadastreEntry, val saved: Boolean, val refreshing: Boolean) : RegisterState
    data class Failed(val message: String) : RegisterState
}

/** The register's page for a cave: the saved copy at once, then a refresh unless offline mode is on. */
@Composable
fun rememberRegister(ref: String?): RegisterState {
    val offline = LocalContext.current.appContainer.settings.offlineOnly
    var register by remember(ref) { mutableStateOf<RegisterState>(RegisterState.None) }
    LaunchedEffect(ref) {
        if (ref == null) return@LaunchedEffect
        val cached = withContext(Dispatchers.IO) { Cadastre.cached(ref) }
        if (offline.value) {
            register = cached?.let { RegisterState.Loaded(it, saved = true, refreshing = false) }
                ?: RegisterState.Failed(str(R.string.register_offline))
            return@LaunchedEffect
        }
        register = cached?.let { RegisterState.Loaded(it, saved = true, refreshing = true) } ?: RegisterState.Loading
        Cadastre.fetch(ref).fold(
            onSuccess = { register = RegisterState.Loaded(it, saved = false, refreshing = false) },
            onFailure = {
                register = cached?.let { c -> RegisterState.Loaded(c, saved = true, refreshing = false) }
                    ?: RegisterState.Failed(it.reason(R.string.register_unreachable))
            },
        )
    }
    return register
}

/** Velocity (px/s) above which a release flings to the next stop instead of the nearest one. */
private const val FLING_VELOCITY = 1200f

/**
 * The cave detail sheet, modelled on ut.no. Three resting heights:
 *  - **collapsed** — exactly the header (name, actions, key facts), ending on the divider;
 *  - **half** — the map stays visible above, and the content scrolls inside the sheet;
 *  - **full** — reading mode, stops below the status bar.
 *
 * Only the header drags the sheet. The content below it only ever scrolls, so at half height
 * you can read the whole entry without the sheet jumping to full. Drawn on top of the map's
 * side buttons rather than pushing them around.
 */
@Composable
fun CaveSheet(
    cave: Cave,
    distanceMetres: Double?,
    plannerOpen: Boolean,
    eventName: String?,
    /** Non-null when the sheet shows an event point: adds the Mark visited button. */
    visited: Boolean? = null,
    onToggleVisited: () -> Unit = {},
    /** False for an event's custom location: no register lookup, no OSM section. */
    isCatalogueCave: Boolean = true,
    /** Logged visits to this cave, newest first. */
    visits: List<Visit>,
    wished: Boolean,
    onToggleWish: () -> Unit,
    onLogVisit: () -> Unit,
    onOpenVisit: (Visit) -> Unit,
    halfHeightPx: Float,
    fullHeightPx: Float,
    onDirections: () -> Unit,
    onAddToRoute: () -> Unit,
    onAddToEvent: () -> Unit,
    onCentre: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tags = cave.tags
    val ref = if (isCatalogueCave) cave.pageRef else null
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val register = rememberRegister(ref)

    // ---- sizing ------------------------------------------------------------------------
    var headerPx by remember { mutableIntStateOf(0) }
    val peekPx = headerPx.toFloat()
    val stops = listOf(peekPx, halfHeightPx.coerceAtLeast(peekPx), fullHeightPx.coerceAtLeast(peekPx))
    var stop by remember(cave.id) { mutableIntStateOf(0) }
    var heightPx by remember(cave.id) { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    // Slide in on open, and follow the collapsed height as the header grows (e.g. when the
    // register loads and adds a protection chip) — but never fight an active drag.
    LaunchedEffect(cave.id, headerPx, halfHeightPx, fullHeightPx) {
        if (headerPx == 0 || dragging) return@LaunchedEffect
        animate(heightPx, stops[stop]) { v, _ -> heightPx = v }
    }

    val dragState = rememberDraggableState { delta ->
        heightPx = (heightPx - delta).coerceIn(peekPx, stops.last())
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(with(density) { heightPx.toDp() }),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.fillMaxSize()) {
            // ---- header: the draggable part, and all that shows when collapsed -----------
            Column(
                Modifier
                    // Measured at its natural height even while the sheet is still sliding in.
                    .wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .onSizeChanged { headerPx = it.height }
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStarted = { dragging = true },
                        onDragStopped = { velocity ->
                            val upward = -velocity
                            val target = when {
                                upward > FLING_VELOCITY ->
                                    stops.indexOfFirst { it > heightPx + 1 }.takeIf { it >= 0 } ?: stops.lastIndex
                                upward < -FLING_VELOCITY ->
                                    stops.indexOfLast { it < heightPx - 1 }.takeIf { it >= 0 } ?: 0
                                else -> stops.indices.minBy { kotlin.math.abs(stops[it] - heightPx) }
                            }
                            stop = target
                            scope.launch {
                                animate(heightPx, stops[target], initialVelocity = upward) { v, _ -> heightPx = v }
                                dragging = false
                            }
                        },
                    )
                    .padding(horizontal = 20.dp),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        Modifier.size(width = 36.dp, height = 4.dp),
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    ) {}
                }
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            cave.displayName,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            listOfNotNull(
                                if (isCatalogueCave) entranceLabel(tags, cave.entranceType) else str(R.string.event_location),
                                if (visited == true || visits.isNotEmpty()) str(R.string.visited) else null,
                                if (isCatalogueCave) cave.number else null,
                                distanceMetres?.let { str(R.string.distance_away, formatDistance(it)) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isCatalogueCave) WishButton(wished, onToggleWish)
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = str(R.string.close)) }
                }

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Scrolls, because in event mode there are more buttons than fit.
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // In event mode, marking it done is the main action, so it comes first.
                        if (visited != null) {
                            if (visited) {
                                OutlinedButton(onClick = onToggleVisited) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(str(R.string.unmark))
                                }
                            } else {
                                Button(onClick = onToggleVisited) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(str(R.string.mark_visited))
                                }
                            }
                        }
                        if (plannerOpen) {
                            FilledTonalButton(onClick = onAddToRoute) {
                                Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(str(R.string.add_to_route))
                            }
                        } else {
                            FilledTonalButton(onClick = onDirections) {
                                Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(str(R.string.directions))
                            }
                        }
                        if (isCatalogueCave && visited == null) {
                            OutlinedButton(onClick = onLogVisit) {
                                Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(str(R.string.log_visit), maxLines = 1)
                            }
                        }
                        if (eventName != null && visited == null) {
                            OutlinedButton(onClick = onAddToEvent) {
                                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(str(R.string.add_to_event), maxLines = 1)
                            }
                        }
                    }
                    IconButton(onClick = onCentre) {
                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = str(R.string.centre_on_map))
                    }
                }

                KeyFacts(cave, tags, register)
                Spacer(Modifier.height(10.dp))
                // The collapsed sheet ends exactly on this line.
                HorizontalDivider()
            }

            // ---- body: scrolls, never drags --------------------------------------------
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                if (visits.isNotEmpty()) VisitsSection(visits, onOpenVisit)
                (register as? RegisterState.Loaded)?.entry?.images?.takeIf { it.isNotEmpty() }?.let { images ->
                    Gallery(images, str(if (cave.isExpedition) R.string.hse_short else R.string.gallery_caption))
                }
                if (cave.isExpedition) {
                    ExpeditionSection(cave, register)
                } else if (isCatalogueCave) {
                    RegisterSection(ref, register)
                    OsmSection(cave, tags)
                } else {
                    SectionTitle(str(R.string.location))
                    KeyValue(str(R.string.coordinates), coordinates(cave.lat, cave.lon))
                    Muted(str(R.string.custom_event_point))
                }
            }
        }
    }
}

/** Horizontal strip of register photos; tapping one opens a full-screen swipeable viewer. */
@Composable
fun Gallery(images: List<Any>, caption: String? = str(R.string.gallery_caption)) {
    var openAt by remember { mutableStateOf<Int?>(null) }
    Spacer(Modifier.height(12.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(images) { i, url ->
            AsyncImage(
                model = url,
                contentDescription = str(R.string.photo_number, i + 1),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 168.dp, height = 120.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { openAt = i },
            )
        }
    }
    Text(
        listOfNotNull(plural(R.plurals.photos, images.size), caption).joinToString(" · "),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )

    openAt?.let { start ->
        Dialog(
            onDismissRequest = { openAt = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            val pager = rememberPagerState(initialPage = start) { images.size }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                    ZoomableImage(images[page])
                }
                Text(
                    "${pager.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(16.dp),
                )
                IconButton(
                    onClick = { openAt = null },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(4.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = str(R.string.close_photos), tint = Color.White)
                }
            }
        }
    }
}

/** Pinch to zoom, drag to pan while zoomed; double-tap toggles 2.5×. Swiping pages works at 1×. */
@Composable
private fun ZoomableImage(url: Any) {
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(url) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            }
            .pointerInput(url) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        // Only take over when zooming or already zoomed, so the pager can still
                        // swipe between photos at normal size.
                        if (zoom != 1f || scale > 1f) {
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        )
    }
}

fun entranceLabel(tags: Map<String, String>, entranceType: String?): String = when {
    tags["natural"] == "sinkhole" -> when (tags["sinkhole"]) {
        "pit" -> str(R.string.entrance_pit)
        "doline" -> str(R.string.entrance_doline)
        else -> str(R.string.entrance_sinkhole)
    }
    tags["sinkhole"] == "pit" -> str(R.string.entrance_shaft)
    else -> when (entranceType) {
        null, "cave_entrance" -> str(R.string.entrance_cave)
        else -> str(R.string.entrance_cave_type, entranceType.replace('_', ' '))
    }
}

/**
 * The three numbers people actually want, preferring the register (authoritative) and falling
 * back to OSM. Kept in the collapsed area so they're readable without dragging.
 */
@Composable
private fun KeyFacts(cave: Cave, tags: Map<String, String>, register: RegisterState) {
    val reg = (register as? RegisterState.Loaded)?.entry
    fun regField(label: String) = reg?.fields?.firstOrNull { it.label == label }?.value
        ?.takeUnless { it.startsWith("0 ") }
    fun metres(text: String) = text.replace("méter", "m")
    val stats = if (cave.isExpedition) listOfNotNull(
        cave.length?.toDoubleOrNull()?.let { formatMetres(it) to str(R.string.stat_long) },
        cave.depth?.toDoubleOrNull()?.let { formatMetres(it) to str(R.string.stat_deep) },
        cave.elevationM?.let { "${it.toInt()} m" to str(R.string.stat_elevation) },
    ) else listOfNotNull(
        (regField("Hossz") ?: (tags["length"] ?: cave.length)?.let { "$it m" })?.let { metres(it) to str(R.string.stat_long) },
        (regField("Mélység") ?: (tags["depth"] ?: cave.depth)?.let { "$it m" })?.let { metres(it) to str(R.string.stat_deep) },
        (tags["ele"] ?: cave.elevationM?.toInt()?.toString())?.let { "$it m" to str(R.string.stat_elevation) },
    )
    StatRow(stats, Modifier.padding(top = 14.dp))
    Tags(listOfNotNull(regField("Védettség")?.let(::protectionLabel)), Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
fun RegisterSection(ref: String?, state: RegisterState) {
    val uri = LocalUriHandler.current
    SectionTitle(str(R.string.register_title))
    when {
        ref == null -> Muted(str(R.string.register_no_ref))
        state is RegisterState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Muted(str(R.string.fetching_ref, ref))
        }
        state is RegisterState.Failed -> Muted(str(R.string.register_load_failed, state.message))
        state is RegisterState.Loaded -> {
            val e = state.entry
            SavedCopyNote(state)
            e.fields.forEach { KeyValue(registerLabel(it.label), it.value) }
            if (e.visiting.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(str(R.string.visiting_rules), style = MaterialTheme.typography.labelLarge)
                e.visiting.forEach { KeyValue(registerLabel(it.label), it.value) }
            }
            e.description?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            LinkButton(str(R.string.open_register_page)) { uri.openUri(e.url) }
        }
    }
}

@Composable
private fun SavedCopyNote(state: RegisterState.Loaded) {
    if (!state.saved) return
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM, Strings.locale).format(Date(state.entry.fetchedAtEpochMs))
    Muted(str(if (state.refreshing) R.string.saved_copy_refreshing else R.string.saved_copy_offline, date))
}

/** What [ExpeditionCaves] knows of a cave, which is always there, then what its page adds. */
@Composable
fun ExpeditionSection(cave: Cave, state: RegisterState) {
    val uri = LocalUriHandler.current
    val tags = cave.tags
    SectionTitle(str(R.string.hse_name))
    tags[ExpeditionCaves.TAG_STATUS]?.let { KeyValue(str(R.string.hse_exploration), explorationLabel(it)) }
    tags[ExpeditionCaves.TAG_FEATURES]?.let { list ->
        KeyValue(str(R.string.hse_features), list.split(';').joinToString(", ", transform = ::featureLabel))
    }
    tags[ExpeditionCaves.TAG_ZONE]?.let { KeyValue(str(R.string.hse_zone), it) }
    CoordinatesRow(cave)
    when (state) {
        is RegisterState.None -> {}
        is RegisterState.Loading -> CircularProgressIndicator(Modifier.padding(top = 8.dp).size(16.dp), strokeWidth = 2.dp)
        is RegisterState.Failed -> Muted(str(R.string.register_load_failed, state.message))
        is RegisterState.Loaded -> {
            // The exploration state is already above, in the app's language.
            state.entry.fields.filterNot { it.label == "Feltártság" }.forEach { KeyValue(registerLabel(it.label), it.value) }
            SavedCopyNote(state)
            state.entry.sections.forEach {
                Spacer(Modifier.height(10.dp))
                Text(registerLabel(it.label), style = MaterialTheme.typography.labelLarge)
                Text(it.value, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    cave.pageRef?.let { key -> LinkButton(str(R.string.hse_open_page)) { uri.openUri(ExpeditionCaves.pageUrl(key)) } }
}

@Composable
private fun CoordinatesRow(cave: Cave) {
    val clipboard = LocalClipboardManager.current
    val coords = coordinates(cave.lat, cave.lon)
    Row(verticalAlignment = Alignment.CenterVertically) {
        KeyValue(str(R.string.coordinates), coords, Modifier.weight(1f))
        IconButton(onClick = { clipboard.setText(AnnotatedString(coords)) }) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = str(R.string.copy_coordinates), modifier = Modifier.size(18.dp))
        }
    }
}

/** Tags worth a friendly label, in the order they're most useful. Everything else goes raw. */
private val FRIENDLY = linkedMapOf(
    "alt_name" to R.string.tag_alt_name,
    "access" to R.string.access,
    "protection_title" to R.string.protection,
    "protection_title:en" to R.string.tag_protection_en,
    "note:hu" to R.string.tag_note,
    "note:en" to R.string.tag_note_en,
    "note" to R.string.tag_note,
    "description" to R.string.tag_description,
    "description:hu" to R.string.tag_description,
    "fee" to R.string.tag_fee,
    "opening_hours" to R.string.tag_opening_hours,
    "operator" to R.string.tag_operator,
    "cave" to R.string.tag_cave_type,
    "sinkhole" to R.string.tag_sinkhole_type,
    "ref:sk" to R.string.tag_ref_sk,
)

@Composable
fun OsmSection(cave: Cave, tags: Map<String, String>) {
    val uri = LocalUriHandler.current
    var showAll by remember(cave.id) { mutableStateOf(false) }

    SectionTitle(if (cave.isCustomPosition) str(R.string.position_you_entered) else str(R.string.layer_osm))
    if (tags.isEmpty() && !cave.isCustomPosition) {
        Muted(str(R.string.osm_details_later))
    }
    FRIENDLY.forEach { (key, label) -> tags[key]?.let { KeyValue(str(label), it) } }

    CoordinatesRow(cave)

    tags["wikipedia"]?.let { wp ->
        val (lang, title) = wp.split(":", limit = 2).let { if (it.size == 2) it[0] to it[1] else "hu" to it[0] }
        LinkButton(str(R.string.wikipedia_link, title)) {
            uri.openUri("https://$lang.wikipedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8"))
        }
    }
    tags["website"]?.takeUnless { it.contains("termeszetvedelem.hu") }?.let { site ->
        LinkButton(str(R.string.website)) { uri.openUri(site) }
    }
    if (!cave.isCustomPosition) LinkButton(str(R.string.osm_node, cave.id.toString())) { uri.openUri("https://www.openstreetmap.org/node/${cave.id}") }

    if (tags.isNotEmpty()) {
        TextButton(onClick = { showAll = !showAll }) {
            Icon(if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
            Text(if (showAll) str(R.string.hide_all_tags) else str(R.string.show_all_tags, tags.size))
        }
        if (showAll) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.padding(10.dp)) {
                    tags.toSortedMap().forEach { (k, v) -> KeyValue(k, v, monospaceKey = true) }
                }
            }
        }
    }
}

/** "Want to visit" star. */
@Composable
fun WishButton(wished: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            if (wished) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = if (wished) str(R.string.remove_wish) else str(R.string.want_to_visit),
            tint = if (wished) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
        )
    }
}

/** The user's own trips to a cave; tapping one opens its report. */
@Composable
fun VisitsSection(visits: List<Visit>, onOpen: (Visit) -> Unit) {
    SectionTitle(str(R.string.your_visits))
    visits.forEach { visit ->
        Row(
            Modifier.fillMaxWidth().clickable { onOpen(visit) }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(formatDate(visit.date), style = MaterialTheme.typography.bodyMedium)
                (visit.title.ifBlank { visit.report }).takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Spacer(Modifier.height(24.dp))
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
}

@Composable
fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun KeyValue(label: String, value: String, modifier: Modifier = Modifier, monospaceKey: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = if (monospaceKey) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (monospaceKey) FontWeight.Medium else null,
            modifier = Modifier.weight(0.42f).padding(end = 8.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.58f))
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
}
