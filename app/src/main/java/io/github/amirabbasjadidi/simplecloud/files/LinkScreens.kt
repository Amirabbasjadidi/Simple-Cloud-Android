package io.github.amirabbasjadidi.simplecloud.files

import android.app.Application
import android.content.ClipData
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.Share
import io.github.amirabbasjadidi.simplecloud.api.UploadLink
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.InfoAlert
import io.github.amirabbasjadidi.simplecloud.ui.RadioRow
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * What a link screen is about: a share link for a file or folder ([upload] false), or an upload link
 * into a folder ([id] null = My files). [name] is shown under the title like the web's dialog.
 */
@Serializable
data class LinkTarget(val upload: Boolean, val id: Long?, val folder: Boolean, val name: String)

/** Links of one [target], or every link (null: the web's Shares page). */
class LinkModel(app: Application, private val target: LinkTarget?) : AndroidViewModel(app) {
    var shares by mutableStateOf<List<Share>?>(null)
        private set
    var links by mutableStateOf<List<UploadLink>?>(null)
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
            error = act { api ->
                when {
                    target == null -> { shares = api.shares(); links = api.uploadLinks(all = true) }
                    target.upload -> links = api.uploadLinks(target.id)
                    else -> shares = api.shares(target.id, target.folder)
                }
            }
            loading = false
        }
    }

    /** Runs [block] on the server; returns the error text or null. */
    suspend fun act(block: (ApiClient) -> Unit): String? = try {
        withContext(Dispatchers.IO) { Account.call(getApplication(), block) }
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        errorText(getApplication(), e, R.string.network_error)
    }
}

/** The web's expiry choices (hours; null = never). */
private val EXPIRY = listOf(null to R.string.expiry_never, 1 to R.string.expiry_1h, 24 to R.string.expiry_1d,
    168 to R.string.expiry_7d, 720 to R.string.expiry_30d)

/**
 * The web's share dialog / upload-link dialog as a screen: options, «ساخت پیوند» (the new link is
 * copied at once, like the web), then the existing links with copy and revoke.
 */
@Composable
fun LinkFormScreen(target: LinkTarget, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val model: LinkModel = viewModel(key = "links-$target") { LinkModel(context.applicationContext as Application, target) }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var expiry by rememberSaveable { mutableIntStateOf(if (target.upload) 168 else 24) } // the web's preselected option
    var never by rememberSaveable { mutableStateOf(false) }
    var password by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf("") }
    var login by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var revoking by remember { mutableStateOf<Pair<Long, Boolean>?>(null) } // id, is an upload link

    LaunchedEffect(model.message) {
        model.message?.let { snackbar.showSnackbar(it) }
        model.message = null
    }

    TabScreen(
        title = stringResource(if (target.upload) R.string.upload_link else R.string.share),
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.close)) } },
        snackbarHost = snackbar,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(), contentPadding = PaddingValues(Dimens.space4),
            verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
            item {
                Text(target.name, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                target.upload -> item { InfoAlert(stringResource(R.string.upload_link_intro)) }
                target.folder -> item { InfoAlert(stringResource(R.string.share_folder_hint)) }
            }
            item {
                Text(stringResource(R.string.link_expires), style = MaterialTheme.typography.titleSmall)
                Column(Modifier.selectableGroup()) {
                    EXPIRY.forEach { (hours, label) ->
                        val selected = if (hours == null) never else !never && expiry == hours
                        RadioRow(stringResource(label), selected) { if (hours == null) never = true else { never = false; expiry = hours } }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text(stringResource(R.string.password_optional)) },
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(Dimens.radius), modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), // like the web's dir="ltr"
                )
            }
            item {
                OutlinedTextField(
                    value = limit, onValueChange = { v -> limit = v.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(if (target.upload) R.string.file_limit_optional else R.string.download_limit_optional)) },
                    placeholder = { Text(stringResource(R.string.unlimited)) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(Dimens.radius), modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = Dimens.tap).toggleable(login, role = Role.Checkbox) { login = it },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(login, onCheckedChange = null)
                    Column(Modifier.padding(start = Dimens.space3)) {
                        Text(stringResource(R.string.only_signed_in))
                        Text(stringResource(if (target.upload) R.string.link_login_hint else R.string.share_login_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            formError?.let { item { ErrorAlert(it) } }
            item {
                AppButton(primary = true, enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    busy = true
                    scope.launch {
                        var url: String? = null
                        val hours = if (never) null else expiry
                        val max = limit.toIntOrNull()?.takeIf { it > 0 }
                        formError = model.act { api ->
                            url = if (target.upload) api.createUploadLink(target.id, hours, password, max, login).url
                            else api.createShare(target.id!!, target.folder, hours, password, max, login).url
                        }
                        busy = false
                        url?.let { password = ""; copyLink(clipboard, it) { model.message = resources.getString(R.string.link_copied) }; model.load() }
                    }
                }) {
                    Icon(painterResource(R.drawable.ic_link), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.create_link), Modifier.padding(start = Dimens.space2))
                }
            }
            model.error?.let { item { ErrorAlert(it) } }
            existing(model, showNames = false,
                onCopy = { url -> scope.launch { copyLink(clipboard, url) { model.message = resources.getString(R.string.link_copied) } } },
                onRevoke = { id, upload -> revoking = id to upload })
        }
    }
    revoking?.let { (id, upload) -> RevokeDialog(model, id, upload) { revoking = null } }
}

/** The web's Shares page: every download link and upload link, each with copy and revoke. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinksScreen(bottomBar: @Composable () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val model: LinkModel = viewModel(key = "links-all") { LinkModel(context.applicationContext as Application, null) }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var revoking by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    LaunchedEffect(model.message) {
        model.message?.let { snackbar.showSnackbar(it) }
        model.message = null
    }
    TabScreen(
        title = stringResource(R.string.shared_links),
        bottomBar = bottomBar,
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
        snackbarHost = snackbar,
    ) { padding ->
        PullToRefreshBox(isRefreshing = model.loading, onRefresh = model::load, modifier = Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
                model.error?.let { item { ErrorAlert(it) } }
                existing(model, showNames = true,
                    onCopy = { url -> scope.launch { copyLink(clipboard, url) { model.message = resources.getString(R.string.link_copied) } } },
                    onRevoke = { id, upload -> revoking = id to upload })
            }
        }
    }
    revoking?.let { (id, upload) -> RevokeDialog(model, id, upload) { revoking = null } }
}

/** The lists: on a form screen under «پیوندهای موجود»; on the Shares page as two sections with empty texts. */
private fun LazyListScope.existing(model: LinkModel, showNames: Boolean, onCopy: (String) -> Unit, onRevoke: (Long, Boolean) -> Unit) {
    val shares = model.shares
    val links = model.links
    if (!showNames) {
        if (!shares.isNullOrEmpty() || !links.isNullOrEmpty()) item { Heading(R.string.existing_links) }
    }
    if (showNames) item { Heading(R.string.download_links) }
    shares?.let { list ->
        if (showNames && list.isEmpty()) item { Muted(R.string.no_shares) }
        items(list, key = { "s${it.id}" }) { s ->
            LinkRow(if (showNames) s.fileName else null, describe(s), s.expired, s.fileName, { onCopy(s.url) }, { onRevoke(s.id, false) })
        }
    }
    if (showNames) item { Heading(R.string.upload_links) }
    links?.let { list ->
        if (showNames && list.isEmpty()) item { Muted(R.string.no_upload_links) }
        items(list, key = { "u${it.id}" }) { l ->
            val folder = l.folder.ifEmpty { stringResource(R.string.my_files) }
            LinkRow(if (showNames) folder else null, describe(l), l.expired, folder, { onCopy(l.url) }, { onRevoke(l.id, true) })
        }
    }
}

@Composable
private fun Heading(text: Int) {
    Text(stringResource(text), Modifier.padding(top = Dimens.space3).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Muted(text: Int) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The web's `.share-row`: name (on the Shares page), the details line, «کپی پیوند» and «لغو». */
@Composable
private fun LinkRow(title: String?, details: String, expired: Boolean, name: String, onCopy: () -> Unit, onRevoke: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        title?.let { Text(it, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content)) }
        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = Dimens.space2), horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
            val copy = stringResource(R.string.copy_link) + ": " + name // the web's aria-labels
            AppButton(onClick = onCopy, enabled = !expired, modifier = Modifier.semantics { contentDescription = copy }) {
                Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(20.dp))
                Text(stringResource(R.string.copy_link), Modifier.padding(start = Dimens.space2))
            }
            val revoke = stringResource(R.string.revoke) + ": " + name
            TextButton(onClick = onRevoke, modifier = Modifier.heightIn(min = Dimens.tap).semantics { contentDescription = revoke }) {
                Text(stringResource(R.string.revoke), color = MaterialTheme.colorScheme.error)
            }
        }
        HorizontalDivider(Modifier.padding(top = Dimens.space3))
    }
}

/** The web's describe(): folder · expiry · password · signed-in only · downloads. */
@Composable
private fun describe(s: Share): String = listOfNotNull(
    stringResource(R.string.folder).takeIf { s.kind == "folder" },
    expiryText(s.expired, s.expiresAt, neverText = true),
    stringResource(R.string.password).takeIf { s.hasPassword },
    stringResource(R.string.signed_in_only).takeIf { s.loginRequired },
    s.maxDownloads?.let { pluralStringResource(R.plurals.downloads_of, it, s.downloadCount, it) }
        ?: pluralStringResource(R.plurals.downloads, s.downloadCount, s.downloadCount),
).joinToString(" · ")

/** The web's describeLink(): into · expiry · password · signed-in only · files. */
@Composable
private fun describe(l: UploadLink): String = listOfNotNull(
    stringResource(R.string.link_into, l.folder.ifEmpty { stringResource(R.string.my_files) }),
    expiryText(l.expired, l.expiresAt, neverText = false),
    stringResource(R.string.password).takeIf { l.hasPassword },
    stringResource(R.string.signed_in_only).takeIf { l.loginRequired },
    l.maxFiles?.let { pluralStringResource(R.plurals.files_of, it, l.fileCount, it) }
        ?: pluralStringResource(R.plurals.files_count, l.fileCount, l.fileCount),
).joinToString(" · ")

@Composable
private fun expiryText(expired: Boolean, expiresAt: Double?, neverText: Boolean): String? = when {
    expired -> stringResource(R.string.expired)
    expiresAt != null -> stringResource(R.string.expires_at, formatEpoch(expiresAt))
    neverText -> stringResource(R.string.never_expires)
    else -> null
}

@Composable
private fun RevokeDialog(model: LinkModel, id: Long, upload: Boolean, onDismiss: () -> Unit) {
    val done = stringResource(R.string.link_revoked)
    ConfirmDialog(
        title = stringResource(R.string.revoke_title),
        text = stringResource(if (upload) R.string.revoke_upload_text else R.string.revoke_share_text),
        confirm = stringResource(R.string.revoke), onDismiss = onDismiss,
    ) {
        model.act { if (upload) it.revokeUploadLink(id) else it.revokeShare(id) }.also { if (it == null) { model.message = done; model.load() } }
    }
}

/**
 * Copies [url]. Android 13+ shows its own "Copied" confirmation, so [onCopied] (our snackbar) only
 * runs on older versions, as Android's guidance asks.
 */
private suspend fun copyLink(clipboard: Clipboard, url: String, onCopied: () -> Unit) {
    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("link", url)))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) onCopied()
}
