package io.github.amirabbasjadidi.simplecloud.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.amirabbasjadidi.simplecloud.files.FolderScreen
import io.github.amirabbasjadidi.simplecloud.files.ImageViewer
import io.github.amirabbasjadidi.simplecloud.files.TrashScreen
import io.github.amirabbasjadidi.simplecloud.files.PreviewScreen
import io.github.amirabbasjadidi.simplecloud.files.LinkFormScreen
import io.github.amirabbasjadidi.simplecloud.files.LinkTarget
import io.github.amirabbasjadidi.simplecloud.files.LinksScreen
import io.github.amirabbasjadidi.simplecloud.files.FetchScreen
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import io.github.amirabbasjadidi.simplecloud.settings.SettingsScreen
import io.github.amirabbasjadidi.simplecloud.backup.BackupScreen
import io.github.amirabbasjadidi.simplecloud.backup.BatteryRow
import io.github.amirabbasjadidi.simplecloud.backup.BatteryScreen
import io.github.amirabbasjadidi.simplecloud.upload.TransfersScreen
import kotlinx.serialization.Serializable

@Serializable object FilesRoute // the Files tab: a graph of folders and the image viewer
@Serializable data class FolderRoute(val id: Long? = null, val name: String? = null) // null = "My files"
@Serializable data class ImageRoute(val name: String, val previewUrl: String)
@Serializable object TrashRoute
@Serializable data class PreviewRoute(val file: String) // the FileItem as JSON
@Serializable data class LinkRoute(val target: String) // a LinkTarget as JSON
@Serializable object LinksRoute
@Serializable data class FetchRoute(val folderId: Long?, val path: String?)
@Serializable object TransfersRoute
@Serializable object SettingsRoute // the Settings tab: settings and the backup screen
@Serializable object SettingsHomeRoute
@Serializable object BackupRoute
@Serializable object BatteryRoute

private enum class Tab(val route: Any, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Files(FilesRoute, R.string.nav_files, R.drawable.ic_folder),
    Transfers(TransfersRoute, R.string.nav_transfers, R.drawable.ic_upload),
    Settings(SettingsRoute, R.string.nav_settings, R.drawable.ic_settings),
}

/**
 * The three top-level tabs: a bottom bar on phones in portrait, a side rail when wider (landscape, tablets).
 * [openSettings]: the update notification was tapped; [onSettingsOpened] clears it.
 */
@Composable
fun AppShell(openSettings: Boolean = false, onSettingsOpened: () -> Unit = {}) {
    val nav = rememberNavController()
    LaunchedEffect(openSettings) {
        if (openSettings) {
            nav.openTab(Tab.Settings)
            onSettingsOpened()
        }
    }
    val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
    val host: @Composable () -> Unit = {
        NavHost(nav, startDestination = FilesRoute, modifier = Modifier.fillMaxSize()) {
            navigation<FilesRoute>(startDestination = FolderRoute()) {
                composable<FolderRoute> { entry ->
                    val folder = entry.toRoute<FolderRoute>()
                    FolderScreen(
                        folderId = folder.id,
                        folderName = folder.name,
                        bottomBar = { if (!wide) BottomBar(nav) },
                        onBack = if (folder.id == null) null else ({ nav.popBackStack() }),
                        onCrumb = { crumb ->
                            // Back to that folder if it is in the history, else open it.
                            val target = FolderRoute(crumb?.id, crumb?.name)
                            if (!nav.popBackStack(target, inclusive = false)) nav.navigate(target)
                        },
                        onOpenFolder = { nav.navigate(FolderRoute(it.id, it.name)) },
                        onViewImage = { nav.navigate(ImageRoute(it.name, it.previewUrl)) },
                        onOpenTrash = { nav.navigate(TrashRoute) { launchSingleTop = true } },
                        onPreview = { nav.navigate(PreviewRoute(ApiClient.json.encodeToString(FileItem.serializer(), it))) },
                        onLink = { nav.navigate(LinkRoute(ApiClient.json.encodeToString(LinkTarget.serializer(), it))) },
                        onOpenLinks = { nav.navigate(LinksRoute) { launchSingleTop = true } },
                        onFetch = { path -> nav.navigate(FetchRoute(folder.id, path)) { launchSingleTop = true } },
                    )
                }
                composable<PreviewRoute> { entry ->
                    val file = ApiClient.json.decodeFromString(FileItem.serializer(), entry.toRoute<PreviewRoute>().file)
                    PreviewScreen(file, onBack = { nav.popBackStack() })
                }
                composable<LinkRoute> { entry ->
                    LinkFormScreen(ApiClient.json.decodeFromString(LinkTarget.serializer(), entry.toRoute<LinkRoute>().target), onBack = { nav.popBackStack() })
                }
                composable<FetchRoute> { entry ->
                    val r = entry.toRoute<FetchRoute>()
                    FetchScreen(r.folderId, r.path, onBack = { nav.popBackStack() })
                }
                composable<LinksRoute> { LinksScreen(bottomBar = { if (!wide) BottomBar(nav) }, onBack = { nav.popBackStack() }) }
                composable<TrashRoute> { TrashScreen(bottomBar = { if (!wide) BottomBar(nav) }, onBack = { nav.popBackStack() }) }
                composable<ImageRoute> { entry ->
                    val image = entry.toRoute<ImageRoute>()
                    ImageViewer(image.name, image.previewUrl, onBack = { nav.popBackStack() })
                }
            }
            composable<TransfersRoute> { TransfersScreen(bottomBar = { if (!wide) BottomBar(nav) }) }
            navigation<SettingsRoute>(startDestination = SettingsHomeRoute) {
                composable<SettingsHomeRoute> {
                    SettingsScreen(bottomBar = { if (!wide) BottomBar(nav) }, onOpenBackup = { nav.navigate(BackupRoute) })
                }
                composable<BackupRoute> {
                    BackupScreen(onBack = { nav.popBackStack() }, extra = { BatteryRow { nav.navigate(BatteryRoute) } })
                }
                composable<BatteryRoute> { BatteryScreen(onBack = { nav.popBackStack() }) }
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            SideRail(nav)
            // The rail already keeps clear of the start-side system bar / cutout; don't pad the screens for it again.
            Box(Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))) { host() }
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
    // With large system fonts the label grows and Material 3 leaves only 4dp above the selected
    // indicator, so it touches the bar's edge; give it room.
    val roomForLargeText = if (LocalDensity.current.fontScale > 1.3f) 8.dp else 0.dp
    NavigationBar(windowInsets = NavigationBarDefaults.windowInsets.add(WindowInsets(top = roomForLargeText))) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = entry?.destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true,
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
                selected = entry?.destination?.hierarchy?.any { it.hasRoute(tab.route::class) } == true,
                onClick = { nav.openTab(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}
