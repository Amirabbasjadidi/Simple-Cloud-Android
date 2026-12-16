package io.github.amirabbasjadidi.simplecloud.files

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import io.github.amirabbasjadidi.simplecloud.upload.UploadQueue
import kotlinx.coroutines.launch
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.icu.text.DateFormat
import android.icu.util.ULocale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.pluralStringResource
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.Dp
import io.github.amirabbasjadidi.simplecloud.AppSettings
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.Crumb
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.api.Folder
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme
import java.util.Date

/**
 * One folder of "My files" (null = the root): search across all folders, the website's six sort
 * orders, pull to refresh, folders then files. Tapping a folder opens it, an image opens the viewer,
 * any other file is downloaded and opened with another app; the download button saves a copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderScreen(
    folderId: Long?,
    folderName: String?,
    bottomBar: @Composable () -> Unit,
    onBack: (() -> Unit)?,
    onCrumb: (Crumb?) -> Unit,
    onOpenFolder: (Folder) -> Unit,
    onViewImage: (FileItem) -> Unit,
    onOpenTrash: () -> Unit,
    onPreview: (FileItem) -> Unit,
    onLink: (LinkTarget) -> Unit,
    onOpenLinks: () -> Unit,
    onFetch: (folderPath: String?) -> Unit,
) {
    val context = LocalContext.current
    val model: FolderModel = viewModel(key = "folder-$folderId") { FolderModel(context.applicationContext as Application, folderId) }
    val state = model.state
    val snackbar = remember { SnackbarHostState() }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val grid by AppSettings.gridView(LocalContext.current)
    var moreMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var noPlayer by remember { mutableStateOf(false) }

    // "Save": the picker gets the file's own type and name; [saveTo] runs once the user picked where.
    var saveMime by remember { mutableStateOf("application/octet-stream") }
    var saveTo by remember { mutableStateOf<((Uri) -> Unit)?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(object : ActivityResultContracts.CreateDocument("*/*") {
        override fun createIntent(context: Context, input: String) = super.createIntent(context, input).setType(saveMime)
    }) { uri -> if (uri != null) saveTo?.invoke(uri); saveTo = null }
    val saveFile = { file: FileItem -> saveMime = file.mimeType; saveTo = { model.save(file, it) }; saveLauncher.launch(file.name) }
    // The server names a ZIP "<folder>.zip" for one folder, else "Simple Cloud.zip" (zips.py).
    val saveZip = { files: List<Long>, folders: List<Long>, name: String ->
        saveMime = "application/zip"; saveTo = { model.saveZip(files, folders, name, it) }; saveLauncher.launch(name)
    }
    val listing = state.listing
    val selFiles = listing?.files.orEmpty().filter { "f${it.id}" in model.selected }
    val selFolders = listing?.folders.orEmpty().filter { "d${it.id}" in model.selected }
    val selecting = model.selected.isNotEmpty()
    BackHandler(selecting) { model.clearSelection() }

    // Upload: pick files (persistent read access), then the destination folder (this one preselected, like
    // the web's upload page opened from a folder); ask once for notifications (13+) so the progress notification shows.
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) dialog = Dialog.UploadTo(uris)
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { picker.launch(arrayOf("*/*")) }
    val pickFiles = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else picker.launch(arrayOf("*/*"))
    }

    val noApp = stringResource(R.string.no_app_for_file)
    val undo = stringResource(R.string.undo)
    LaunchedEffect(model.event) {
        when (val e = model.event) {
            is FolderModel.Event.Open -> if (!openWithOtherApp(context, e.file, e.local)) snackbar.showSnackbar(noApp)
            is FolderModel.Event.Play -> if (!playInOtherApp(context, e.file, e.url)) noPlayer = true
            is FolderModel.Event.Message -> snackbar.showSnackbar(e.text)
            // The web's toast with "Undo" (8 s); Long here, and it stays while TalkBack reads it.
            is FolderModel.Event.Trashed -> {
                val result = snackbar.showSnackbar(e.text, undo, duration = SnackbarDuration.Long)
                if (result == SnackbarResult.ActionPerformed) model.restore(e.files)
            }
            null -> {}
        }
        model.event = null
    }

    TabScreen(
        title = if (selecting) pluralStringResource(R.plurals.selected_count, model.selected.size, model.selected.size)
            else folderName ?: stringResource(R.string.my_files),
        bottomBar = bottomBar,
        navigationIcon = {
            if (selecting) IconButton(onClick = model::clearSelection) { Icon(painterResource(R.drawable.ic_x), stringResource(R.string.clear_selection)) }
            else if (onBack != null) IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
        },
        actions = if (selecting) ({
            // The web's selection bar: download (one file as itself, else one ZIP), move, delete.
            IconButton(onClick = {
                if (selFiles.size == 1 && selFolders.isEmpty()) saveFile(selFiles.single())
                else saveZip(selFiles.map { it.id }, selFolders.map { it.id },
                    if (selFiles.isEmpty() && selFolders.size == 1) selFolders.single().name + ".zip" else "Simple Cloud.zip")
            }) { Icon(painterResource(R.drawable.ic_download), stringResource(R.string.download)) }
            IconButton(onClick = {
                dialog = Dialog.Move(selFolders.map { Target(it.id, it.name, true, it.parentId) } +
                    selFiles.map { Target(it.id, it.name, false, it.folderId) })
            }) { Icon(painterResource(R.drawable.ic_move), stringResource(R.string.move)) }
            IconButton(onClick = {
                if (selFolders.isEmpty()) model.deleteItems(selFiles, emptyList()) else dialog = Dialog.DeleteSelected(selFiles, selFolders.map { it.id })
            }) { Icon(painterResource(R.drawable.ic_trash), stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error) }
        }) else ({
            IconButton(onClick = pickFiles) { Icon(painterResource(R.drawable.ic_upload), stringResource(R.string.upload)) }
            IconButton(onClick = { searching = !searching; if (!searching) model.search("") }) {
                Icon(painterResource(if (searching) R.drawable.ic_x else R.drawable.ic_search),
                    stringResource(if (searching) R.string.close else R.string.search))
            }
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(painterResource(R.drawable.ic_sort), stringResource(R.string.sort_and_view)) }
                DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                    Sort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.label)) },
                            leadingIcon = { RadioButton(selected = option == model.sort, onClick = null) },
                            onClick = { sortMenu = false; model.sortBy(option) },
                        )
                    }
                    HorizontalDivider()
                    listOf(true to R.string.view_grid, false to R.string.view_list).forEach { (on, label) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(label)) },
                            leadingIcon = { RadioButton(selected = grid == on, onClick = null) },
                            onClick = { sortMenu = false; AppSettings.setGridView(context, on) },
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { moreMenu = true }) { Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_actions)) }
                DropdownMenu(moreMenu, onDismissRequest = { moreMenu = false }) {
                    MenuItem(R.string.new_folder, R.drawable.ic_folder_plus) { moreMenu = false; dialog = Dialog.NewFolder }
                    // The web's toolbar "Upload link" (this folder) and its Shares page.
                    val here = folderName ?: stringResource(R.string.my_files)
                    MenuItem(R.string.upload_link, R.drawable.ic_upload) { moreMenu = false; onLink(LinkTarget(true, folderId, true, here)) }
                    MenuItem(R.string.shared_links, R.drawable.ic_link) { moreMenu = false; onOpenLinks() }
                    MenuItem(R.string.fetch_menu, R.drawable.ic_globe_down) {
                        moreMenu = false
                        onFetch(state.listing?.breadcrumbs?.takeIf { it.isNotEmpty() }?.joinToString(" / ") { it.name })
                    }
                    MenuItem(R.string.trash, R.drawable.ic_trash) { moreMenu = false; onOpenTrash() }
                }
            }
        }),
        snackbarHost = snackbar,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (searching) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() } // opening search brings up the keyboard
                OutlinedTextField(
                    value = model.query,
                    onValueChange = model::search,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2).focusRequester(focus),
                    label = { Text(stringResource(R.string.search)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                    singleLine = true,
                    shape = RoundedCornerShape(Dimens.radius),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    // Names can be Persian or Latin: each query is laid out in its own direction.
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                )
            } else {
                state.listing?.breadcrumbs?.takeIf { it.isNotEmpty() }?.let { Breadcrumbs(it, onCrumb) }
            }
            Content(model, onOpenFolder, onOpen = { file ->
                    // The web's SC.preview: images in the viewer, video/audio/PDF/text in the preview, others download and open.
                    when {
                        file.viewable -> onViewImage(file)
                        file.previewKind in PREVIEW_KINDS -> onPreview(file)
                        else -> model.open(file)
                    }
                }, onSave = saveFile,
                onZip = { folder -> saveZip(emptyList(), listOf(folder.id), folder.name + ".zip") },
                onUpload = pickFiles, onDialog = { dialog = it }, onLink = onLink)
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        Dialog.NewFolder -> NameDialog(
            title = stringResource(R.string.new_folder), label = stringResource(R.string.folder_name),
            confirm = stringResource(R.string.create), onDismiss = close,
        ) { name -> model.change(R.string.folder_created) { it.createFolder(name, if (model.query.isBlank()) folderId else null) } }
        is Dialog.Rename -> {
            val t = d.target
            NameDialog(
                title = stringResource(if (t.isFolder) R.string.rename_folder else R.string.rename_file),
                label = stringResource(R.string.new_name), confirm = stringResource(R.string.rename),
                initial = t.name, selectExtension = t.isFolder, onDismiss = close,
            ) { name ->
                if (t.isFolder) model.change(R.string.folder_renamed) { it.renameFolder(t.id, name) }
                else model.change(R.string.file_renamed) { it.renameFile(t.id, name) }
            }
        }
        is Dialog.Move -> MoveDialog(d.targets, onDismiss = close) { to ->
            model.change(R.string.moved) { api -> d.targets.forEach { if (it.isFolder) api.moveFolder(it.id, to) else api.moveFile(it.id, to) } }
        }
        is Dialog.UploadTo -> FolderPickerDialog(
            title = stringResource(R.string.upload_files), confirm = stringResource(R.string.upload),
            initial = folderId, onDismiss = close,
        ) { to ->
            val n = UploadQueue.addPicked(context, d.uris, to.id, to.id?.let { to.path })
            scope.launch { snackbar.showSnackbar(resources.getQuantityString(R.plurals.files_queued, n, n)) }
            null
        }
        is Dialog.DeleteSelected -> ConfirmDialog(
            title = stringResource(R.string.delete_selected_title), text = stringResource(R.string.delete_selected_text),
            confirm = stringResource(R.string.delete), onDismiss = close,
        ) { model.deleteItems(d.files, d.folders); null }
        is Dialog.DeleteFolder -> ConfirmDialog(
            title = stringResource(R.string.delete_folder_title), text = stringResource(R.string.delete_folder_text, d.target.name),
            confirm = stringResource(R.string.delete), onDismiss = close,
        ) { model.change(R.string.folder_deleted) { it.deleteFolder(d.target.id) } }
        null -> {}
    }

    model.transfer?.let { TransferDialog(it, model::cancelTransfer) }
    if (noPlayer) NoPlayerDialog { noPlayer = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Content(
    model: FolderModel,
    onOpenFolder: (Folder) -> Unit,
    onOpen: (FileItem) -> Unit,
    onSave: (FileItem) -> Unit,
    onZip: (Folder) -> Unit,
    onUpload: () -> Unit,
    onDialog: (Dialog) -> Unit,
    onLink: (LinkTarget) -> Unit,
) {
    val state = model.state
    val selecting = model.selected.isNotEmpty()
    val listing = state.listing
    when {
        listing == null && state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val loading = stringResource(R.string.loading)
            CircularProgressIndicator(Modifier.semantics { contentDescription = loading })
        }
        listing == null -> Column(
            Modifier.fillMaxSize().padding(Dimens.space4),
            verticalArrangement = Arrangement.spacedBy(Dimens.space4, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_alert), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.load_failed) + "\n" + state.error.orEmpty(), textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            AppButton(onClick = { model.load() }) {
                Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(20.dp))
                Text(stringResource(R.string.try_again), Modifier.padding(start = Dimens.space2))
            }
        }
        else -> PullToRefreshBox(isRefreshing = state.loading, onRefresh = { model.load() }, modifier = Modifier.fillMaxSize()) {
            if (listing.folders.isEmpty() && listing.files.isEmpty()) {
                val search = model.query.isNotBlank()
                // In a scrollable column so pull-to-refresh still works on an empty folder.
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        EmptyState(if (search) R.drawable.ic_search else R.drawable.ic_folder,
                            stringResource(if (search) R.string.no_results else R.string.folder_empty),
                            PaddingValues(top = Dimens.space7),
                            action = if (search) null else ({
                                AppButton(onClick = onUpload) {
                                    Icon(painterResource(R.drawable.ic_upload), null, Modifier.size(20.dp))
                                    Text(stringResource(R.string.upload_files), Modifier.padding(start = Dimens.space2))
                                }
                            }))
                    }
                }
            } else {
                val grid by AppSettings.gridView(LocalContext.current)
                // The web's .items: tiles of at least 150dp (two columns on a phone), or one row per item.
                LazyVerticalGrid(
                    if (grid) GridCells.Adaptive(150.dp) else GridCells.Fixed(1), Modifier.fillMaxSize(),
                    contentPadding = if (grid) PaddingValues(Dimens.space4) else PaddingValues(bottom = Dimens.space4),
                    horizontalArrangement = Arrangement.spacedBy(if (grid) Dimens.space3 else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(if (grid) Dimens.space3 else 0.dp),
                ) {
                    state.error?.let { item(span = { GridItemSpan(maxLineSpan) }) { ErrorAlert(it, Modifier.padding(if (grid) 0.dp else Dimens.space4)) } }
                    items(listing.folders, key = { "d${it.id}" }) { folder ->
                        val t = Target(folder.id, folder.name, isFolder = true, parent = folder.parentId)
                        val key = "d${folder.id}"
                        FolderRow(folder, grid, onOpenFolder, selected = if (selecting) key in model.selected else null, onSelect = { model.toggle(key) }) {
                            MenuItem(R.string.select, R.drawable.ic_check) { it(); model.toggle(key) }
                            MenuItem(R.string.download_zip, R.drawable.ic_archive) { it(); onZip(folder) }
                            MenuItem(R.string.share, R.drawable.ic_link) { it(); onLink(LinkTarget(false, folder.id, true, folder.name)) }
                            MenuItem(R.string.upload_link, R.drawable.ic_upload) { it(); onLink(LinkTarget(true, folder.id, true, folder.name)) }
                            MenuItem(R.string.rename, R.drawable.ic_edit) { it(); onDialog(Dialog.Rename(t)) }
                            MenuItem(R.string.move, R.drawable.ic_move) { it(); onDialog(Dialog.Move(listOf(t))) }
                            MenuItem(R.string.delete, R.drawable.ic_trash, danger = true) { it(); onDialog(Dialog.DeleteFolder(t)) }
                        }
                    }
                    items(listing.files, key = { "f${it.id}" }) { file ->
                        val t = Target(file.id, file.name, isFolder = false, parent = file.folderId)
                        val key = "f${file.id}"
                        FileRow(file, grid, onOpen = { onOpen(file) }, onSave = { onSave(file) },
                            selected = if (selecting) key in model.selected else null, onSelect = { model.toggle(key) }) {
                            MenuItem(R.string.select, R.drawable.ic_check) { it(); model.toggle(key) }
                            if (file.streamable) MenuItem(R.string.play_in_other_app, R.drawable.ic_play) { it(); model.play(file) }
                            MenuItem(R.string.share, R.drawable.ic_link) { it(); onLink(LinkTarget(false, file.id, false, file.name)) }
                            MenuItem(R.string.rename, R.drawable.ic_edit) { it(); onDialog(Dialog.Rename(t)) }
                            MenuItem(R.string.move, R.drawable.ic_move) { it(); onDialog(Dialog.Move(listOf(t))) }
                            MenuItem(R.string.delete, R.drawable.ic_trash, danger = true) { it(); model.trash(file) }
                        }
                    }
                }
            }
        }
    }
}

/** The web's breadcrumbs ("My files / Photos / 2026"), scrollable; each crumb is a 48dp button. */
@Composable
private fun Breadcrumbs(crumbs: List<Crumb>, onCrumb: (Crumb?) -> Unit) {
    val all = listOf<Crumb?>(null) + crumbs
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(all.size) { i ->
            val crumb = all[i]
            val last = i == all.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { onCrumb(crumb) }, enabled = !last, modifier = Modifier.heightIn(min = Dimens.tap)) {
                    Text(crumb?.name ?: stringResource(R.string.my_files), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (last) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private val PREVIEW_KINDS = setOf("video", "audio", "pdf", "text")

/** What the screen asks with a dialog. */
sealed interface Dialog {
    data object NewFolder : Dialog
    data class Rename(val target: Target) : Dialog
    data class Move(val targets: List<Target>) : Dialog
    data class UploadTo(val uris: List<Uri>) : Dialog // files picked for upload, waiting for their folder
    data class DeleteSelected(val files: List<FileItem>, val folders: List<Long>) : Dialog // asked only when folders are in it
    data class DeleteFolder(val target: Target) : Dialog // files go to the trash without asking; folders ask
}

/** One entry of a menu, with the web's icon; [danger] entries use the danger colour like `.menu-item.danger`. */
@Composable
private fun MenuItem(label: Int, icon: Int, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(stringResource(label), color = color) },
        leadingIcon = { Icon(painterResource(icon), null, tint = color) },
        onClick = onClick,
    )
}

/** The web's per-row "More actions" menu. Each entry gets a function that closes the menu. */
@Composable
private fun RowMenu(name: String, entries: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        val label = stringResource(R.string.more_actions) + ": " + name
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = label }) {
            Icon(painterResource(R.drawable.ic_more), null)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) { entries { open = false } }
    }
}

@Composable
private fun FolderRow(
    folder: Folder,
    grid: Boolean,
    onOpen: (Folder) -> Unit,
    selected: Boolean?,
    onSelect: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    Item(
        grid,
        icon = R.drawable.ic_folder,
        iconTint = SimpleCloudTheme.colors.accent, // the web's folder colour
        name = folder.name,
        details = stringResource(R.string.folder) + " · " + formatDate(folder.createdAt),
        onClick = { onOpen(folder) },
        selected = selected,
        onSelect = onSelect,
        trailing = { RowMenu(folder.name, menu) },
    )
}

@Composable
private fun FileRow(
    file: FileItem,
    grid: Boolean,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    selected: Boolean?,
    onSelect: () -> Unit,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    val by = when {
        file.uploadedBy != null -> " · " + stringResource(R.string.uploaded_by, file.uploadedBy)
        file.viaLink -> " · " + stringResource(R.string.via_link)
        else -> ""
    }
    Item(
        grid,
        thumbnail = file.thumbnail,
        video = file.isVideo,
        icon = (if (file.isVideo) Kind.VIDEO else Kind.of(file.mimeType)).icon,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        name = file.name,
        details = sizeText(file.size) + " · " + formatDate(file.createdAt) + by,
        onClick = onOpen,
        selected = selected,
        onSelect = onSelect,
        trailing = {
            val label = stringResource(R.string.download) + ": " + file.name
            IconButton(onClick = onSave, modifier = Modifier.semantics { contentDescription = label }) {
                Icon(painterResource(R.drawable.ic_download), null)
            }
            RowMenu(file.name, menu)
        },
    )
}

/** A tile in the grid view, else a list row: same content, same actions. */
@Composable
private fun Item(
    grid: Boolean,
    thumbnail: String? = null,
    video: Boolean = false,
    icon: Int,
    iconTint: androidx.compose.ui.graphics.Color,
    name: String,
    details: String,
    onClick: () -> Unit,
    selected: Boolean?,
    onSelect: () -> Unit,
    trailing: @Composable () -> Unit = {},
) = if (grid) ItemTile(thumbnail, video, icon, iconTint, name, details, onClick, selected, onSelect, trailing)
    else ItemRow(thumbnail, icon, iconTint, name, details, onClick, selected, onSelect, trailing)

/** Tap opens, long press selects; while selecting a tap toggles (a checkbox for TalkBack). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.itemAction(selected: Boolean?, onClick: () -> Unit, onSelect: () -> Unit): Modifier =
    this then if (selected == null) {
        // TalkBack: "double-tap to open", like the web's aria-label "Open <name>"; long press is offered as "Select".
        Modifier.combinedClickable(onClickLabel = stringResource(R.string.open), onClick = onClick,
            onLongClickLabel = stringResource(R.string.select), onLongClick = onSelect)
    } else {
        Modifier.toggleable(selected, role = Role.Checkbox) { onSelect() }
    }

/**
 * The thumbnail drawn over the kind icon, cropped to fill; if it fails to load nothing is drawn and the icon
 * shows, like the web's onerror. A loaded video picture gets a small play badge ([video]).
 */
@Composable
private fun Thumb(thumbnail: String?, icon: Int, iconTint: androidx.compose.ui.graphics.Color, iconSize: Dp, modifier: Modifier, video: Boolean = false) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(Dimens.radius)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(iconSize), tint = iconTint)
        if (thumbnail != null) {
            val context = LocalContext.current
            var loaded by remember(thumbnail) { mutableStateOf(false) }
            remember(thumbnail) { serverImage(context, thumbnail) }?.let {
                AsyncImage(it, null, Modifier.matchParentSize().clip(RoundedCornerShape(Dimens.radius)),
                    contentScale = ContentScale.Crop, onSuccess = { loaded = true })
            }
            if (video && loaded) {
                Box(Modifier.size(36.dp).background(Scrim, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(18.dp), tint = androidx.compose.ui.graphics.Color.White)
                }
            }
        }
    }
}

/** Details under the name: fgMuted on the dark selection tint is 4.49:1, just under AA, so selected items use fg. */
@Composable
private fun detailsColor(selected: Boolean?) =
    if (selected == true) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

/**
 * A grid tile like the web's `.item` card: a 120dp picture, the name on one line, the details, then the
 * actions at the end (a checkbox instead while selecting); selected tiles get the web's `.is-selected`.
 */
@Composable
private fun ItemTile(
    thumbnail: String?,
    video: Boolean,
    icon: Int,
    iconTint: androidx.compose.ui.graphics.Color,
    name: String,
    details: String,
    onClick: () -> Unit,
    selected: Boolean?,
    onSelect: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(Dimens.radiusLg)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected == true) SimpleCloudTheme.colors.primarySoft else MaterialTheme.colorScheme.surface)
            .border(1.dp, if (selected == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .itemAction(selected, onClick, onSelect)
            .padding(Dimens.space2),
    ) {
        Thumb(thumbnail, icon, iconTint, 40.dp, Modifier.fillMaxWidth().height(120.dp), video)
        Text(name, Modifier.padding(top = Dimens.space2), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(details, style = MaterialTheme.typography.bodySmall, color = detailsColor(selected), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (selected == null) trailing() else Checkbox(selected, onCheckedChange = null, Modifier.size(Dimens.tap))
        }
    }
}

/**
 * A list row like the web's `.item`: 40dp icon tile, name (two lines at most), details, optional action.
 * Long press selects it. While selecting ([selected] not null) a tap toggles it and a checkbox replaces
 * the actions; selected rows get the web's `.is-selected` tint.
 */
@Composable
private fun ItemRow(
    thumbnail: String? = null,
    icon: Int,
    iconTint: androidx.compose.ui.graphics.Color,
    name: String,
    details: String,
    onClick: () -> Unit,
    selected: Boolean?,
    onSelect: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(if (selected == true) SimpleCloudTheme.colors.primarySoft else androidx.compose.ui.graphics.Color.Transparent)
            .itemAction(selected, onClick, onSelect)
            .padding(start = Dimens.space4, end = Dimens.space2, top = Dimens.space2, bottom = Dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.space3),
    ) {
        Thumb(thumbnail, icon, iconTint, 24.dp, Modifier.size(40.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Size and date matter: two lines so large text still shows them.
            Text(details, style = MaterialTheme.typography.bodySmall, color = detailsColor(selected), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (selected == null) trailing() else Checkbox(selected, onCheckedChange = null, Modifier.size(Dimens.tap))
    }
}

@Composable
internal fun sizeText(bytes: Long): String {
    val units = listOf(R.string.unit_b, R.string.unit_kb, R.string.unit_mb, R.string.unit_gb, R.string.unit_tb).map { stringResource(it) }
    return formatBytes(bytes, units, LocalConfiguration.current.locales[0])
}

/** The web shows toLocaleString(): in Persian that is the Persian calendar with Persian digits (ICU's default for fa). */
@Composable
internal fun formatDate(createdAt: String): String =
    parseUtc(createdAt)?.let { dateFormat().format(Date.from(it)) } ?: createdAt

/** A Unix-seconds time (expires_at…) the same way. */
@Composable
internal fun formatEpoch(seconds: Double): String = dateFormat().format(Date((seconds * 1000).toLong()))

@Composable
private fun dateFormat(): DateFormat {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        // Browsers use the Persian calendar for "fa"; Android's ICU needs it asked for explicitly.
        val uLocale = if (locale.language == "fa") ULocale("fa_IR@calendar=persian") else ULocale.forLocale(locale)
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, uLocale)
    }
}
