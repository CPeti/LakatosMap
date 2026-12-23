package com.pczumbel.navigator.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pczumbel.navigator.R
import com.pczumbel.navigator.str
import com.pczumbel.navigator.ui.theme.mapColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// What every screen is built from. A new screen should need nothing else for its frame.

/** The cave mouth from the map marker. Give it a box at least as tall as it is wide. */
val ArchShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 22, bottomStartPercent = 22)

/** Contour lines round a hilltop in the top right corner, fainter with each line outwards. */
private fun Modifier.contours(color: Color): Modifier = clipToBounds().drawWithCache {
    val step = 22.dp.toPx()
    val cx = size.width - 70.dp.toPx()
    val cy = 34.dp.toPx()
    val lines = (1..7).map { i ->
        Path().apply {
            for (n in 0..120) {
                val a = n / 120.0 * 2 * PI
                // The same few bumps on every line, fading outwards like real slopes do.
                val r = step * i * (1 + 0.13 * sin(2 * a + 0.6) + 0.07 * sin(3 * a + 1.9 + i * 0.12) + 0.03 * sin(5 * a + i * 0.3))
                val x = cx + (r * 1.35 * cos(a)).toFloat()
                val y = cy + (r * sin(a)).toFloat()
                if (n == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
    val stroke = Stroke(1.dp.toPx())
    onDrawBehind {
        lines.forEachIndexed { i, line -> drawPath(line, color.copy(alpha = 0.30f - i * 0.04f), style = stroke) }
    }
}

/** The frame of a tab. The contours run on behind the content instead of stopping at the header. */
@Composable
fun TabScaffold(
    header: @Composable () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    modifier = Modifier.background(MaterialTheme.colorScheme.background).contours(MaterialTheme.colorScheme.primary),
    containerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onBackground,
    topBar = header,
    snackbarHost = snackbarHost,
    content = content,
)

/** The top of a tab. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
            actions()
        }
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The top of a page opened from somewhere else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageBar(
    title: String,
    onBack: () -> Unit,
    icon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    iconDescription: String = str(R.string.back),
    actions: @Composable RowScope.() -> Unit = {},
) = TopAppBar(
    title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { IconButton(onClick = onBack) { Icon(icon, contentDescription = iconDescription) } },
    actions = actions,
)

/** Names a group of rows. */
@Composable
fun GroupLabel(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier,
)

/** Groups related rows or fields on a page. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
) { Column(content = content) }

/** Anything floating on the map. */
@Composable
fun MapPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier = modifier,
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shadowElevation = 4.dp,
) { Column(content = content) }

/** A figure worth reading at a glance. */
@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatRow(stats: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    if (stats.isEmpty()) return
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { stats.forEach { (value, label) -> Stat(value, label) } }
}

/** Facts in words. Not a chip: it can't be tapped, so it doesn't look as if it could. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Tags(tags: List<String>, modifier: Modifier = Modifier) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tags.forEach {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

/** A cave in a list, told apart as on the map: filled purple when visited, hollow when it isn't on it. */
@Composable
fun CaveMark(visited: Boolean, onMap: Boolean, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    val scheme = MaterialTheme.colorScheme
    val description = listOfNotNull(if (visited) str(R.string.visited) else null, if (onMap) null else str(R.string.not_on_map)).joinToString()
    Box(
        modifier.size(size)
            .then(
                when {
                    visited -> Modifier.background(MaterialTheme.mapColors.visited, ArchShape)
                    onMap -> Modifier.background(scheme.primaryContainer, ArchShape)
                    else -> Modifier.border(1.dp, scheme.outlineVariant, ArchShape)
                },
            )
            .then(if (description.isEmpty()) Modifier else Modifier.semantics { contentDescription = description }),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Icon(
            painterResource(R.drawable.ic_cave_toggle),
            contentDescription = null,
            tint = if (visited) Color.White else if (onMap) scheme.onPrimaryContainer else scheme.outline,
            modifier = Modifier.padding(bottom = size * 0.14f).size(size * 0.56f),
        )
    }
}

/** An arch with something in it: a photo, a date. */
@Composable
fun ArchBox(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) = Box(
    modifier.size(width = 48.dp, height = 56.dp).clip(ArchShape).background(MaterialTheme.colorScheme.primaryContainer),
    contentAlignment = Alignment.Center,
    content = content,
)

/** The user's own rating, 1 to 5. */
@Composable
fun Stars(rating: Int, modifier: Modifier = Modifier, size: Dp = 16.dp) = Row(
    modifier.semantics { contentDescription = str(R.string.rated, rating) },
) {
    repeat(5) {
        Icon(
            Icons.Rounded.Star,
            contentDescription = null,
            tint = if (it < rating) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
fun EmptyState(title: String, text: String) = Column(
    Modifier.fillMaxSize().padding(40.dp).offset(y = (-24).dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    CaveMark(visited = false, onMap = true, size = 72.dp)
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 280.dp),
    )
}

/** The one search box, on the map and in lists. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
) = TextField(
    value = value,
    onValueChange = onValueChange,
    placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
    trailingIcon = trailing,
    singleLine = true,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    shape = CircleShape,
    colors = TextFieldDefaults.colors(
        focusedContainerColor = container,
        unfocusedContainerColor = container,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    ),
    modifier = modifier.fillMaxWidth(),
)
