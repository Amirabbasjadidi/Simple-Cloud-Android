package io.github.amirabbasjadidi.simplecloud.files

import android.app.Application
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.Trash
import io.github.amirabbasjadidi.simplecloud.api.TrashItem
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.roundToInt

class TrashModel(app: Application) : AndroidViewModel(app) {
    var trash by mutableStateOf<Trash?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** A one-off snackbar text; the screen clears it once shown. */
    var message by mutableStateOf<String?>(null)

    init { load() }

    fun load() {
        viewModelScope.launch {
            loading = true
            error = act { trash = it.trash() }
            loading = false
        }
    }

    /** Runs [block] on the server; returns the error text or null. Folders reload too (a restore adds a file back). */
    suspend fun act(block: (ApiClient) -> Unit): String? = try {
        withContext(Dispatchers.IO) { Account.call(getApplication(), block) }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        errorText(getApplication(), e, R.string.load_failed)
    }

    fun restore(item: TrashItem) {
        viewModelScope.launch {
            var name = item.name
            message = act { name = it.restore(item.id).name } ?: getApplication<Application>().getString(R.string.restored_named, name)
            FolderModel.changed.tryEmit(Unit)
            load()
        }
    }
}

private const val DAY = 86400.0

/** The web's Trash page: what is there, where it came from, how long it stays; restore, delete forever, empty. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(bottomBar: @Composable () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val model: TrashModel = viewModel { TrashModel(context.applicationContext as Application) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var confirmDelete by remember { mutableStateOf<TrashItem?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }

    LaunchedEffect(model.message) {
        model.message?.let { snackbar.showSnackbar(it) }
        model.message = null
    }

    TabScreen(
        title = stringResource(R.string.trash),
        bottomBar = bottomBar,
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
        snackbarHost = snackbar,
    ) { padding ->
        val trash = model.trash
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                trash == null && model.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                trash == null -> Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
                    ErrorAlert(model.error.orEmpty())
                    AppButton(onClick = model::load) { Text(stringResource(R.string.try_again)) }
                }
                else -> PullToRefreshBox(isRefreshing = model.loading, onRefresh = model::load, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Dimens.space4)) {
                        model.error?.let { item { ErrorAlert(it, Modifier.padding(Dimens.space4)) } }
                        if (trash.files.isEmpty()) {
                            item {
                                EmptyState(R.drawable.ic_trash, stringResource(R.string.trash_empty), PaddingValues(top = Dimens.space7)) {
                                    AppButton(onClick = onBack) {
                                        Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(20.dp))
                                        Text(stringResource(R.string.go_to_files), Modifier.padding(start = Dimens.space2))
                                    }
                                }
                            }
                        } else {
                            item { Header(trash) { confirmEmpty = true } }
                            items(trash.files, key = { it.id }) { item ->
                                TrashRow(item, onRestore = { model.restore(item) }, onDelete = { confirmDelete = item })
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { item ->
        val done = stringResource(R.string.deleted_forever)
        ConfirmDialog(
            title = stringResource(R.string.delete_forever_title), text = stringResource(R.string.delete_forever_text, item.name),
            confirm = stringResource(R.string.delete_forever), onDismiss = { confirmDelete = null },
        ) {
            model.act { it.deleteForever(item.id) }.also { if (it == null) { model.message = done; model.load() } }
        }
    }
    if (confirmEmpty) {
        ConfirmDialog(
            title = stringResource(R.string.empty_trash_title), text = stringResource(R.string.empty_trash_text),
            confirm = stringResource(R.string.empty_trash), onDismiss = { confirmEmpty = false },
        ) {
            var n = 0
            model.act { n = it.emptyTrash() }.also { if (it == null) { model.message = resources.getQuantityString(R.plurals.emptied, n, n); model.load() } }
        }
    }
}

/** The intro (TRASH_DAYS; an older server: from a file's purge_at − deleted_at), the total, and "Empty trash". */
@Composable
private fun Header(trash: Trash, onEmpty: () -> Unit) {
    Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
        val keepDays = trash.days ?: trash.files.first().let { ((it.purgeAt - it.deletedAt) / DAY).roundToInt() }
        Text(pluralStringResource(R.plurals.trash_intro, keepDays, keepDays), style = MaterialTheme.typography.bodyMedium)
        Text(pluralStringResource(R.plurals.trash_total, trash.files.size, trash.files.size, sizeText(trash.totalSize)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onEmpty, modifier = Modifier.heightIn(min = Dimens.tap)) { // the web's .btn-danger-ghost
            Icon(painterResource(R.drawable.ic_trash), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.empty_trash), Modifier.padding(start = Dimens.space2), color = MaterialTheme.colorScheme.error)
        }
    }
}

/** The web's trash row: name, then size · from · days left, then "Restore" and "Delete forever". */
@Composable
private fun TrashRow(item: TrashItem, onRestore: () -> Unit, onDelete: () -> Unit) {
    val days = ceil((item.purgeAt - System.currentTimeMillis() / 1000.0) / DAY).toInt().coerceAtLeast(0)
    val meta = listOf(
        sizeText(item.size),
        stringResource(R.string.trash_from, item.folder.ifEmpty { stringResource(R.string.my_files) }),
        pluralStringResource(R.plurals.trash_days_left, days, days),
    ).joinToString(" · ")
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space3)) {
        Text(item.name, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = Dimens.space2), horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
            val restore = stringResource(R.string.restore) + ": " + item.name // the web's aria-label
            AppButton(onClick = onRestore, modifier = Modifier.semantics { contentDescription = restore }) {
                Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(20.dp))
                Text(stringResource(R.string.restore), Modifier.padding(start = Dimens.space2))
            }
            val delete = stringResource(R.string.delete_forever) + ": " + item.name
            TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = Dimens.tap).semantics { contentDescription = delete }) {
                Text(stringResource(R.string.delete_forever), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
