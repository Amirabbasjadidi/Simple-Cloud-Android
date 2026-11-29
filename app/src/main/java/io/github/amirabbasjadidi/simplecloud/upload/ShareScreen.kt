package io.github.amirabbasjadidi.simplecloud.upload

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.edit
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.Folder
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator

/** The files another app shared with us (ACTION_SEND / ACTION_SEND_MULTIPLE), or empty for a text-only share. */
fun sharedUris(intent: Intent): List<Uri> = when (intent.action) {
    Intent.ACTION_SEND -> listOfNotNull(
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM),
    )
    Intent.ACTION_SEND_MULTIPLE -> (
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        ).orEmpty()
    else -> emptyList()
}

/** A folder choice: null id = "My files"; [path] like the web's trash "folder" text ("A / B"). */
private data class Destination(val id: Long?, val path: String)

/**
 * "Share → Simple Cloud": pick the destination folder (the last one used is preselected), then the
 * shared files are copied into the app (the share's read permission ends with this screen) and queued.
 * [onDone] returns to the app that shared them.
 */
@Composable
fun ShareScreen(uris: List<Uri>, onDone: () -> Unit) {
    BackHandler(onBack = onDone)
    val context = LocalContext.current
    val resources = LocalResources.current
    val prefs = remember { context.getSharedPreferences("settings", 0) }
    val root = stringResource(R.string.my_files)
    val loadFailed = stringResource(R.string.load_failed)
    var folders by remember { mutableStateOf<List<Destination>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var chosen by rememberSaveable { mutableLongStateOf(prefs.getLong("share_folder", -1L)) } // -1 = root
    var copying by remember { mutableStateOf(false) }
    var copied by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val names = remember(uris) { uris.map { displayName(context, it) } }

    LaunchedEffect(Unit) {
        try {
            val all = withContext(Dispatchers.IO) { Account.call(context) { it.folders() } }
            folders = listOf(Destination(null, root)) + paths(all)
        } catch (e: Exception) {
            folders = listOf(Destination(null, root)) // the root always works
            error = loadFailed
        }
    }

    TabScreen(
        title = stringResource(R.string.share_title),
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_x), stringResource(R.string.cancel)) } },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (uris.isEmpty()) {
                ErrorAlert(stringResource(R.string.only_files), Modifier.padding(Dimens.space4))
                return@Column
            }
            Text(
                pluralStringResource(R.plurals.shared_files, uris.size, uris.size) + ": " + names.take(3).joinToString("، ") +
                    if (names.size > 3) "…" else "",
                Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space3),
                style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            error?.let { ErrorAlert(it, Modifier.padding(horizontal = Dimens.space4)) }
            Text(stringResource(R.string.choose_folder), Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2),
                style = MaterialTheme.typography.titleMedium)
            HorizontalDivider()
            val list = folders
            if (list == null) {
                CircularProgressIndicator(Modifier.padding(Dimens.space5).align(Alignment.CenterHorizontally))
            } else {
                LazyColumn(Modifier.weight(1f).selectableGroup(), contentPadding = PaddingValues(vertical = Dimens.space2)) {
                    items(list, key = { it.id ?: -1L }) { d ->
                        val selected = (d.id ?: -1L) == chosen
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = Dimens.tap)
                                .selectable(selected, enabled = !copying, role = Role.RadioButton) { chosen = d.id ?: -1L }
                                .padding(horizontal = Dimens.space4),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(d.path, Modifier.padding(start = Dimens.space3), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            HorizontalDivider()
            Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
                if (copying) LinearProgressIndicator(progress = { copied }, modifier = Modifier.fillMaxWidth())
                AppButton(
                    primary = true,
                    enabled = !copying && list != null,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val destination = list!!.first { (it.id ?: -1L) == chosen }
                        prefs.edit { putLong("share_folder", chosen) }
                        copying = true
                        scope.launch {
                            var added = 0
                            uris.forEachIndexed { i, uri ->
                                if (UploadQueue.addCopy(context, uri, destination.id, destination.id?.let { destination.path })) added++
                                copied = (i + 1f) / uris.size
                            }
                            Toast.makeText(context, resources.getQuantityString(R.plurals.files_queued, added, added), Toast.LENGTH_LONG).show()
                            onDone()
                        }
                    },
                ) { Text(stringResource(if (copying) R.string.preparing else R.string.upload)) }
            }
        }
    }
}

/** Every folder as "A / B / C", sorted the way people read names in the UI language. */
private fun paths(folders: List<Folder>): List<Destination> {
    val byId = folders.associateBy { it.id }
    fun path(f: Folder): String = generateSequence(f) { it.parentId?.let(byId::get) }.toList().reversed().joinToString(" / ") { it.name }
    val collator = Collator.getInstance()
    return folders.map { Destination(it.id, path(it)) }.sortedWith(compareBy(collator) { it.path })
}

private fun displayName(context: android.content.Context, uri: Uri): String = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment ?: "?"
