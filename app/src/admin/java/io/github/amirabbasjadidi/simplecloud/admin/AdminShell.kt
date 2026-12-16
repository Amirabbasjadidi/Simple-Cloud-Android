package io.github.amirabbasjadidi.simplecloud.admin

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.padding
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.settings.LinkRow
import io.github.amirabbasjadidi.simplecloud.settings.SettingsScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.serialization.Serializable

@Serializable object UsersTab
@Serializable object UsersRoute
@Serializable data class UserRoute(val id: Long)
@Serializable object ActivityRoute
@Serializable object SystemRoute
@Serializable object SettingsTab
@Serializable object SettingsHomeRoute
@Serializable object ServerSettingsRoute
@Serializable object AppsRoute

private enum class Tab(val route: Any, @DrawableRes val icon: Int) {
    Users(UsersTab, R.drawable.ic_users),
    Activity(ActivityRoute, R.drawable.ic_list),
    System(SystemRoute, R.drawable.ic_shield),
    Settings(SettingsTab, R.drawable.ic_settings);

    @Composable
    fun label() = when (this) {
        Users -> t("Users")
        Activity -> stringResource(R.string.admin_nav_activity)
        System -> stringResource(R.string.admin_nav_system)
        Settings -> stringResource(R.string.nav_settings)
    }
}

/** Users, activity log, system/storage/backups, and settings (server settings, APKs, this app). No files. */
@Composable
fun AdminShell(openSettings: Boolean, onSettingsOpened: () -> Unit) {
    val nav = rememberNavController()
    LaunchedEffect(openSettings) {
        if (openSettings) {
            nav.openTab(Tab.Settings)
            onSettingsOpened()
        }
    }
    val bar: @Composable () -> Unit = { BottomBar(nav) }
    val back = { nav.popBackStack(); Unit }
    NavHost(nav, startDestination = UsersTab, modifier = Modifier.fillMaxSize()) {
        navigation<UsersTab>(startDestination = UsersRoute) {
            composable<UsersRoute> { UsersScreen(bar, onOpen = { nav.navigate(UserRoute(it)) }) }
            composable<UserRoute> { UserScreen(it.toRoute<UserRoute>().id, onBack = back) }
        }
        composable<ActivityRoute> { ActivityScreen(bar) }
        composable<SystemRoute> { SystemScreen(bar) }
        navigation<SettingsTab>(startDestination = SettingsHomeRoute) {
            composable<SettingsHomeRoute> {
                SettingsScreen(bar, extra = {
                    LinkRow(R.drawable.ic_settings, stringResource(R.string.admin_server_settings), null) { nav.navigate(ServerSettingsRoute) }
                    LinkRow(R.drawable.ic_download, stringResource(R.string.admin_apps), t("Android app") + " · " + t("Admin app")) { nav.navigate(AppsRoute) }
                    HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
                })
            }
            composable<ServerSettingsRoute> { ServerSettingsScreen(onBack = back) }
            composable<AppsRoute> { AppsScreen(onBack = back) }
        }
    }
}

private fun NavHostController.openTab(tab: Tab) = navigate(tab.route) {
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
                selected = entry?.destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true,
                onClick = { nav.openTab(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(tab.label(), maxLines = 1) },
            )
        }
    }
}
