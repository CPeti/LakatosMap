package com.pczumbel.navigator.ui

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pczumbel.navigator.Language
import com.pczumbel.navigator.R
import com.pczumbel.navigator.Strings
import com.pczumbel.navigator.data.AppSettings
import com.pczumbel.navigator.map.MapyKey
import com.pczumbel.navigator.plural
import com.pczumbel.navigator.str
import java.text.DateFormat
import java.util.Date

/** Settings and one-off actions: everything not needed while looking at the map. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(vm: MapViewModel, onOpenPacks: () -> Unit) {
    var showKeyDialog by remember { mutableStateOf(false) }

    TabScaffold(header = { ScreenHeader(str(R.string.tab_more)) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            LanguageGroup()
            SettingsGroup(str(R.string.maps)) {
                ActionRow(Icons.Rounded.SdStorage, str(R.string.offline_maps), str(R.string.offline_maps_about), onOpenPacks)
                ToggleRow(
                    Icons.Rounded.CloudOff, str(R.string.offline_mode), str(R.string.offline_mode_about),
                    vm.settings.offlineOnly,
                )
                ActionRow(
                    Icons.Rounded.Key, str(R.string.mapy_key),
                    if (MapyKey.isSet) str(R.string.key_set) else str(R.string.mapy_key_about),
                ) { showKeyDialog = true }

            }
            SettingsGroup(str(R.string.cave_data)) {
                ActionRow(
                    Icons.Rounded.Sync, str(R.string.update_cave_data),
                    vm.message ?: if (vm.fetchingCaves) str(R.string.updating) else str(R.string.update_cave_data_about),
                ) { vm.updateCaveData() }
                if (vm.fetchingCaves) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))

            }
            SettingsGroup(str(R.string.hse_group)) {
                val synced by vm.expedition.collectAsStateWithLifecycle()
                ToggleRow(Icons.Rounded.Terrain, str(R.string.hse_toggle), str(R.string.hse_toggle_about), vm.settings.expeditionCaves)
                ActionRow(
                    Icons.Rounded.Download, str(if (synced == null) R.string.hse_download else R.string.hse_sync),
                    when {
                        vm.syncingExpedition -> str(R.string.updating)
                        else -> vm.expeditionError ?: synced?.let {
                            val date = DateFormat.getDateInstance(DateFormat.MEDIUM, Strings.locale).format(Date(it.atMs))
                            plural(R.plurals.hse_synced, it.caveCount, date)
                        } ?: str(R.string.hse_download_about)
                    },
                ) { vm.syncExpedition() }
                if (vm.syncingExpedition) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
            SettingsGroup(str(R.string.competition)) {
                ToggleRow(
                    Icons.Rounded.Flag, str(R.string.competition_mode),
                    str(R.string.competition_mode_about),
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
private fun LanguageGroup() {
    val language by Strings.language.collectAsStateWithLifecycle()
    val activity = LocalContext.current as Activity
    SettingsGroup(str(R.string.language)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Row(Modifier.padding(start = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Language.entries.forEach {
                    FilterChip(
                        selected = it == language,
                        onClick = {
                            if (it != language) {
                                Strings.choose(activity.applicationContext, it)
                                activity.recreate()
                            }
                        },
                        label = { Text(it.label) },
                        shape = CircleShape,
                    )
                }
            }
        }
    }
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
