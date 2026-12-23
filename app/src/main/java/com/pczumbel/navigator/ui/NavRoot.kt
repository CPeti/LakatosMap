package com.pczumbel.navigator.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pczumbel.navigator.appContainer

object Routes {
    const val MAP = "map"
    const val MORE = "more"
    const val PACKS = "packs"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.MAP, "Map", Icons.Filled.Map),
    Tab(Routes.MORE, "More", Icons.Filled.MoreHoriz),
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
                NavigationBar {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = tab.route == current,
                            onClick = { nav.toTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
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
                MapScreen(vm = mapVm, onOpenPacks = { nav.navigate(Routes.PACKS) })
            }
            composable(Routes.MORE) {
                MoreScreen(vm = mapVm, onOpenPacks = { nav.navigate(Routes.PACKS) })
            }
            composable(Routes.PACKS) {
                TilePacksScreen(repo = container.tilePacks, onBack = { nav.popBackStack() })
            }
        }
    }
}
