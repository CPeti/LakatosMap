package com.pczumbel.navigator.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pczumbel.navigator.data.AppSettings
import com.pczumbel.navigator.map.MapyKey

/** Settings and one-off actions: everything not needed while looking at the map. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(vm: MapViewModel, onOpenPacks: () -> Unit) {
    var showKeyDialog by remember { mutableStateOf(false) }

    TabScaffold(header = { ScreenHeader("More") }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            SettingsGroup("Maps") {
                ActionRow(Icons.Rounded.SdStorage, "Offline maps", "Downloaded areas and routing data", onOpenPacks)
                ToggleRow(
                    Icons.Rounded.CloudOff, "Offline mode", "Don't load map tiles or register pages, even with signal",
                    vm.settings.offlineOnly,
                )
                ActionRow(
                    Icons.Rounded.Key, "Mapy.com API key",
                    if (MapyKey.isSet) "Set" else "Needed for the Mapy.com outdoor map",
                ) { showKeyDialog = true }

            }
            SettingsGroup("Cave data") {
                ActionRow(
                    Icons.Rounded.Sync, "Update cave data",
                    vm.message ?: if (vm.fetchingCaves) "Updating…" else "Register list and map positions, about 3 MB",
                ) { vm.updateCaveData() }
                if (vm.fetchingCaves) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))

            }
            SettingsGroup("Competition") {
                ToggleRow(
                    Icons.Rounded.Flag, "Competition mode",
                    "Orienteering events: control points, visited progress and shortest-route planning",
                    vm.settings.competitionMode,
                )
            }
        }
    }

    if (showKeyDialog) {
        MapyKeyDialog(
            current = MapyKey.value,
            onSave = {
                showKeyDialog = false
                vm.saveMapyKey(it)
            },
            onDismiss = { showKeyDialog = false },
        )
    }
}

@Composable
private fun SettingsGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    GroupLabel(label, Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))
    Panel(Modifier.fillMaxWidth(), content)
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(title) },
    supportingContent = { Text(detail) },
    leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    modifier = Modifier.clickable(onClick = onClick),
)

@Composable
private fun ToggleRow(icon: ImageVector, title: String, detail: String, toggle: AppSettings.Toggle) {
    val on by toggle.flow.collectAsStateWithLifecycle()
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = { Switch(checked = on, onCheckedChange = toggle::set) },
        modifier = Modifier.clickable { toggle.set(!on) },
    )
}
