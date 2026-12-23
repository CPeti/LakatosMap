package com.pczumbel.navigator.ui

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pczumbel.navigator.R
import com.pczumbel.navigator.appContainer
import com.pczumbel.navigator.str

object Routes {
    const val MAP = "map"
    const val CAVES = "caves"
    const val LOGBOOK = "logbook"
    const val MORE = "more"
    const val PACKS = "packs"

    // Keys contain ':', so they are encoded into the route.
    fun cave(key: String) = "cave/${Uri.encode(key)}"
    fun visit(id: String) = "visit/$id"
    fun editVisit(id: String) = "visit/$id/edit"
    fun logVisit(caveKey: String, osmId: Long? = null) =
        "log?cave=${Uri.encode(caveKey)}" + (osmId?.let { "&osm=$it" } ?: "")
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.MAP, R.string.tab_map, Icons.Rounded.Map),
    Tab(Routes.CAVES, R.string.tab_caves, Icons.Rounded.Terrain),
    Tab(Routes.LOGBOOK, R.string.tab_logbook, Icons.AutoMirrored.Rounded.MenuBook),
    Tab(Routes.MORE, R.string.tab_more, Icons.Rounded.MoreHoriz),
)

private fun NavController.toTab(route: String) = navigate(route) {
    popUpTo(Routes.MAP) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun NavRoot() {
    val container = LocalContext.current.appContainer
    val nav = rememberNavController()
    // Created outside the NavHost, so it belongs to the activity and every tab shares it.
    val mapVm: MapViewModel = viewModel()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            // Only on the tabs themselves; pages opened from them get the full height.
            if (TABS.any { it.route == current }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.route == current,
                            onClick = { nav.toTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(str(tab.label)) },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.MAP,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
        ) {
            composable(Routes.MAP) {
                MapScreen(
                    vm = mapVm,
                    onOpenPacks = { nav.navigate(Routes.PACKS) },
                    onLogVisit = { nav.navigate(Routes.logVisit(it.key, it.id)) },
                    onOpenVisit = { nav.navigate(Routes.visit(it.id)) },
                )
            }
            composable(Routes.CAVES) {
                CavesScreen(mapVm, onOpenCave = { nav.navigate(Routes.cave(it.key)) })
            }
            composable("cave/{key}") { entry ->
                val key = entry.arguments?.getString("key").orEmpty()
                CaveDetailScreen(
                    caveKey = key,
                    mapVm = mapVm,
                    onBack = { nav.popBackStack() },
                    onGoToMap = { nav.toTab(Routes.MAP) },
                    onLogVisit = { nav.navigate(Routes.logVisit(key)) },
                    onOpenVisit = { nav.navigate(Routes.visit(it.id)) },
                )
            }
            composable(Routes.LOGBOOK) {
                LogbookScreen(
                    mapVm,
                    onOpenVisit = { nav.navigate(Routes.visit(it.id)) },
                    onOpenCave = { nav.navigate(Routes.cave(it)) },
                )
            }
            composable("visit/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                VisitScreen(
                    id = id,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate(Routes.editVisit(id)) },
                    onOpenCave = { nav.navigate(Routes.cave(it)) },
                )
            }
            composable("visit/{id}/edit") { VisitEditorScreen(onDone = { nav.popBackStack() }) }
            composable(
                "log?cave={cave}&osm={osm}",
                arguments = listOf(navArgument("osm") { nullable = true }),
            ) { VisitEditorScreen(onDone = { nav.popBackStack() }) }
            composable(Routes.MORE) {
                MoreScreen(vm = mapVm, onOpenPacks = { nav.navigate(Routes.PACKS) })
            }
            composable(Routes.PACKS) {
                TilePacksScreen(repo = container.tilePacks, onBack = { nav.popBackStack() })
            }
        }
    }
}
