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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.pczumbel.navigator.data.CaveHit
import com.pczumbel.navigator.data.CaveSearchIndex
import com.pczumbel.navigator.data.formatDistance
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
        results = withContext(Dispatchers.Default) { index.search(query, lat, lon) }
    }
    // Otherwise the list holds on to the row it was showing and the best match is off the top.
    LaunchedEffect(results) { listState.scrollToItem(0) }

    Column(modifier = modifier.fillMaxWidth()) {
        Card(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                placeholder = { Text("Search caves by name or number") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Close search")
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
        }

        val shown = results
        if (query.isNotBlank() && index != null && shown != null) {
            Spacer(Modifier.padding(top = 6.dp))
            // Takes what the results need, up to the keyboard.
            Card(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                if (shown.isEmpty()) {
                    Text(
                        text = if (index.size == 0) {
                            "No caves on this phone yet — update cave data under More."
                        } else {
                            "No match among the ${index.size} entrances on the map. The Caves tab also lists caves without a position."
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
                                        hit.cave.registerRef,
                                        hit.cave.entranceType?.takeIf { it != "cave_entrance" },
                                        if (hit.entrances > 1) "${hit.entrances} entrances" else null,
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
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
