package com.pczumbel.navigator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.data.CaveHit
import com.pczumbel.navigator.data.CaveSearchIndex
import com.pczumbel.navigator.data.formatDistance
import com.pczumbel.navigator.plural
import com.pczumbel.navigator.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Holds the search text itself, so a keystroke redraws this bar and not the whole map screen, and
 * closing the search clears it. [index] is null until the caves have loaded.
 */
@Composable
fun CaveSearchBar(
    index: CaveSearchIndex?,
    origin: () -> Pair<Double, Double>,
    onPick: (CaveHit) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CaveHit>?>(null) }
    val listState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    LaunchedEffect(query, index) {
        if (index == null) return@LaunchedEffect
        val (lat, lon) = origin()
        // Null, not empty: "no match" for a blank search would flash at the first letter typed.
        results = if (query.isBlank()) null else withContext(Dispatchers.Default) { index.search(query, lat, lon) }
    }
    // Otherwise the list holds on to the row it was showing and the best match is off the top.
    LaunchedEffect(results) { listState.scrollToItem(0) }

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(shape = CircleShape, shadowElevation = 4.dp, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            SearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = str(R.string.search_hint),
                container = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = str(R.string.close_search)) }
            }
        }

        val shown = results
        if (query.isNotBlank() && index != null && shown != null) {
            Spacer(Modifier.padding(top = 4.dp))
            // Takes what the results need, up to the keyboard.
            MapPanel(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (shown.isEmpty()) {
                    Text(
                        text = if (index.size == 0) {
                            str(R.string.search_no_data)
                        } else {
                            str(R.string.search_no_match, index.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    LazyColumn(state = listState) {
                        items(shown, key = { it.cave.id }) { hit ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(hit) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(hit.cave.displayName, style = MaterialTheme.typography.bodyLarge)
                                    val subtitle = listOfNotNull(
                                        hit.partOf,
                                        hit.cave.number,
                                        if (hit.cave.isExpedition) str(R.string.hse_short) else null,
                                        hit.cave.entranceType?.takeIf { it != "cave_entrance" }?.let { entranceLabel(hit.cave.tags, it) },
                                        if (hit.entrances > 1) plural(R.plurals.entrances, hit.entrances) else null,
                                    ).joinToString(" · ")
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    formatDistance(hit.distanceMetres),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
