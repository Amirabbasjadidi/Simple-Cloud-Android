package io.github.amirabbasjadidi.simplecloud.backup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.icu.text.DateFormat
import android.icu.util.ULocale
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.files.Destination
import io.github.amirabbasjadidi.simplecloud.files.folderPaths
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.InfoAlert
import androidx.core.text.BidiFormatter
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.upload.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

/** Media access for the backup: all, only user-selected photos (Android 14+), or none. */
private enum class Access { ALL, PARTIAL, NONE }

private fun access(context: Context): Access {
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_IMAGES) && granted(Manifest.permission.READ_MEDIA_VIDEO) -> Access.ALL
        Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> Access.ALL
        Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.PARTIAL
        else -> Access.NONE
    }
}

private fun mediaPermissions() = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/**
 * Settings → Automatic backup: on/off, which phone folders (each with its destination folder on the
 * server), Wi-Fi only / charging, status and "Back up now". Folders appear once backup is on.
 */
@Composable
fun BackupScreen(onBack: () -> Unit, extra: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(BackupSettings.enabled(context)) }
    var wifiOnly by remember { mutableStateOf(BackupSettings.wifiOnly(context)) }
    var charging by remember { mutableStateOf(BackupSettings.chargingOnly(context)) }
    var mediaAccess by remember { mutableStateOf(access(context)) }
    var phoneFolders by remember { mutableStateOf<Map<String, Int>?>(null) }
    var picking by remember { mutableStateOf<String?>(null) } // phone folder whose destination is being chosen
    var refresh by remember { mutableIntStateOf(0) }
    val sources by db.backup().sources().collectAsState(initial = emptyList())
    val doneCount by db.backup().doneCount().collectAsState(initial = 0)

    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        mediaAccess = access(context)
        if (mediaAccess != Access.NONE) { enabled = true; BackupSettings.setEnabled(context, true) }
        refresh++
    }
    LifecycleResumeEffect(Unit) { mediaAccess = access(context); refresh++; onPauseOrDispose {} }
    LaunchedEffect(enabled, mediaAccess, refresh) {
        phoneFolders = if (enabled && mediaAccess != Access.NONE) {
            withContext(Dispatchers.IO) { runCatching { MediaScanner.folders(context) }.getOrDefault(emptyMap()) }
        } else null
    }

    TabScreen(
        title = stringResource(R.string.backup),
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxWidth()) {
            item {
                SwitchRow(stringResource(R.string.backup), stringResource(R.string.backup_intro), enabled) { on ->
                    if (on && mediaAccess == Access.NONE) request.launch(mediaPermissions())
                    else { enabled = on; BackupSettings.setEnabled(context, on) }
                }
            }
            if (mediaAccess == Access.NONE && !enabled) {
                item { Notice(stringResource(R.string.backup_permission)) { request.launch(mediaPermissions()) } }
            }
            if (mediaAccess == Access.PARTIAL) {
                item { Notice(stringResource(R.string.backup_permission_partial)) { request.launch(mediaPermissions()) } }
            }
            if (enabled) {
                item { HorizontalDivider(Modifier.padding(vertical = Dimens.space2)) }
                item { Heading(stringResource(R.string.phone_folders)) }
                val folders = phoneFolders
                when {
                    folders == null -> item { CircularProgressIndicator(Modifier.padding(Dimens.space4)) }
                    folders.isEmpty() -> item {
                        Text(stringResource(R.string.no_media_folders), Modifier.padding(horizontal = Dimens.space4),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> items(folders.entries.toList(), key = { it.key }) { (path, count) ->
                        val source = sources.find { it.path == path }
                        FolderRow(
                            path, count, source,
                            onToggle = { on ->
                                if (on) picking = path else scope.launch { db.backup().deleteSource(path) }
                            },
                            onChangeDestination = { picking = path },
                        )
                    }
                }
                item { HorizontalDivider(Modifier.padding(vertical = Dimens.space2)) }
                item { Heading(stringResource(R.string.conditions)) }
                item {
                    SwitchRow(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_hint), wifiOnly) {
                        wifiOnly = it; BackupSettings.setWifiOnly(context, it)
                    }
                }
                item { SwitchRow(stringResource(R.string.charging_only), null, charging) { charging = it; BackupSettings.setChargingOnly(context, it) } }
                item { HorizontalDivider(Modifier.padding(vertical = Dimens.space2)) }
                item { Status(doneCount, refresh) { BackupWorker.scanNow(context); refresh++ } }
            }
            item { extra() } // battery guidance (next PR)
        }
    }

    picking?.let { path ->
        DestinationDialog(
            phoneFolder = path,
            current = sources.find { it.path == path },
            onDismiss = { picking = null },
            onChosen = { d ->
                picking = null
                scope.launch {
                    db.backup().saveSource(BackupSource(path, d.id, d.id?.let { d.path }))
                    BackupWorker.scanNow(context)
                }
            },
        )
    }
}

@Composable
private fun Heading(text: String) = Text(
    text, Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

/** A whole-row switch (48dp+), with an optional explanation under the title. */
@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap).toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = Dimens.space4, vertical = Dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.space3),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Why access is needed, with the button that asks (the reason comes before the system prompt). */
@Composable
private fun Notice(text: String, onAllow: () -> Unit) {
    Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
        InfoAlert(text)
        AppButton(onClick = onAllow, primary = true) { Text(stringResource(R.string.backup_permission_allow)) }
    }
}

/** A phone folder: checkbox, its path (Latin, left-to-right) and count; when chosen, where it goes. */
@Composable
private fun FolderRow(path: String, count: Int, source: BackupSource?, onToggle: (Boolean) -> Unit, onChangeDestination: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dimens.tap).toggleable(source != null, role = Role.Checkbox, onValueChange = onToggle)
                .padding(horizontal = Dimens.space4, vertical = Dimens.space1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = source != null, onCheckedChange = null)
            Column(Modifier.weight(1f).padding(start = Dimens.space3)) {
                Text(path.trimEnd('/'), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.media_count, count, count), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (source != null) {
            TextButton(
                onClick = onChangeDestination,
                modifier = Modifier.padding(start = 56.dp).heightIn(min = Dimens.tap),
                shape = RoundedCornerShape(Dimens.radius),
            ) {
                Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(18.dp))
                Text(stringResource(R.string.backup_to, source.folderPath ?: stringResource(R.string.my_files)),
                    Modifier.padding(start = Dimens.space2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Status(doneCount: Int, refresh: Int, onBackUpNow: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val last = remember(refresh, doneCount) { BackupSettings.lastScan(context) } // re-read when files arrive
    val format = remember(locale) {
        val uLocale = if (locale.language == "fa") ULocale("fa_IR@calendar=persian") else ULocale.forLocale(locale)
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, uLocale)
    }
    Column(Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
        Text(stringResource(R.string.last_backup, if (last == 0L) stringResource(R.string.never) else format.format(Date(last))))
        Text(pluralStringResource(R.plurals.backed_up_count, doneCount, doneCount), color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton(onClick = onBackUpNow) {
            Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(20.dp))
            Text(stringResource(R.string.back_up_now), Modifier.padding(start = Dimens.space2))
        }
    }
}

/**
 * Where a phone folder is backed up: an existing server folder, or a new folder named after it
 * ("DCIM/Camera/" -> "Camera"), created on the server when chosen.
 */
@Composable
private fun DestinationDialog(phoneFolder: String, current: BackupSource?, onDismiss: () -> Unit, onChosen: (Destination) -> Unit) {
    val context = LocalContext.current
    val root = stringResource(R.string.my_files)
    val networkError = stringResource(R.string.network_error)
    val newName = phoneFolder.trimEnd('/').substringAfterLast('/').ifBlank { "Backup" }
    var folders by remember { mutableStateOf<List<Destination>?>(null) }
    var chosen by remember { mutableStateOf(if (current == null) NEW else current.folderId) } // null = My files
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        folders = listOf(Destination(null, root)) + (runCatching {
            withContext(Dispatchers.IO) { folderPaths(Account.call(context) { it.folders() }) }
        }.getOrNull() ?: emptyList())
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        // The Latin path is isolated so it stays whole inside Persian quotes.
        title = { Text(stringResource(R.string.choose_destination, BidiFormatter.getInstance().unicodeWrap(phoneFolder.trimEnd('/')))) },
        text = {
            val list = folders
            if (list == null) CircularProgressIndicator() else Column {
                error?.let { ErrorAlert(it, Modifier.padding(bottom = Dimens.space2)) }
                LazyColumn(Modifier.heightIn(max = 360.dp).selectableGroup()) {
                    item { Choice(stringResource(R.string.new_folder_named, newName), chosen == NEW) { chosen = NEW } }
                    items(list, key = { it.id ?: -1L }) { d -> Choice(d.path, chosen == d.id) { chosen = d.id } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = folders != null && !busy, onClick = {
                val pick = chosen
                if (pick != NEW) {
                    onChosen(folders!!.first { it.id == pick })
                    return@TextButton
                }
                busy = true
                scope.launch {
                    try { // create "Camera" at the root, or reuse it if it already exists there
                        val made = withContext(Dispatchers.IO) {
                            try {
                                Account.call(context) { it.createFolder(newName, null) }.let { Destination(it.id, it.name) }
                            } catch (e: ApiException) {
                                if (e.status != 409) throw e
                                folders!!.first { it.path == newName }
                            }
                        }
                        onChosen(made)
                    } catch (e: Exception) {
                        error = networkError
                    } finally {
                        busy = false
                    }
                }
            }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val NEW = -2L // "new folder named after the phone folder"

@Composable
private fun Choice(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, Modifier.padding(start = Dimens.space3), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
