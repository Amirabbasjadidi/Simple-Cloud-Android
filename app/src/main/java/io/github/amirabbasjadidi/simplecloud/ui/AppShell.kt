package io.github.amirabbasjadidi.simplecloud.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.files.FilesScreen
import io.github.amirabbasjadidi.simplecloud.settings.SettingsScreen
import io.github.amirabbasjadidi.simplecloud.upload.TransfersScreen
import kotlinx.serialization.Serializable

@Serializable object FilesRoute
@Serializable object TransfersRoute
@Serializable object SettingsRoute

private enum class Tab(val route: Any, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Files(FilesRoute, R.string.nav_files, R.drawable.ic_folder),
    Transfers(TransfersRoute, R.string.nav_transfers, R.drawable.ic_upload),
    Settings(SettingsRoute, R.string.nav_settings, R.drawable.ic_settings),
}

/** The three top-level tabs: a bottom bar on phones in portrait, a side rail when wider (landscape, tablets). */
@Composable
fun AppShell() {
    val nav = rememberNavController()
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
    val host: @Composable () -> Unit = {
        NavHost(nav, startDestination = FilesRoute, modifier = Modifier.fillMaxSize()) {
            composable<FilesRoute> { FilesScreen(bottomBar = { if (!wide) BottomBar(nav) }) }
            composable<TransfersRoute> { TransfersScreen(bottomBar = { if (!wide) BottomBar(nav) }) }
            composable<SettingsRoute> { SettingsScreen(bottomBar = { if (!wide) BottomBar(nav) }) }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            SideRail(nav)
            host()
        }
    } else {
        host()
    }
}

private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
    // One copy of each tab; back from any tab returns to Files, then leaves the app.
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun BottomBar(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = entry?.destination?.hasRoute(tab.route::class) == true,
                onClick = { nav.openTab(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) }, // the label names it
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}

@Composable
private fun SideRail(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    NavigationRail {
        Tab.entries.forEach { tab ->
            NavigationRailItem(
                selected = entry?.destination?.hasRoute(tab.route::class) == true,
                onClick = { nav.openTab(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}
