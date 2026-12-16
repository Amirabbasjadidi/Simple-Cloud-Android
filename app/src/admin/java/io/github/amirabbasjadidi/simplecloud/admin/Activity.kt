package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.files.formatEpoch
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** Readable names of the events: the web's LABELS (static/activity.js), translated through the catalog. New ones show their raw name. */
val EVENT_LABELS = mapOf(
    "login_ok" to "Signed in", "login_failed" to "Sign-in failed", "login_locked" to "Sign-in locked", "logout" to "Signed out",
    "password_changed" to "Password changed", "password_change_failed" to "Password change failed",
    "totp_enabled" to "Two-factor turned on", "totp_disabled" to "Two-factor turned off", "totp_disable_failed" to "Two-factor change failed",
    "upload" to "Uploaded", "link_upload" to "Uploaded via link", "fetch_ok" to "Fetched from URL", "fetch_failed" to "Fetch failed",
    "fetch_cancelled" to "Fetch cancelled", "file_update" to "Renamed or moved", "delete" to "Moved to trash",
    "items_delete" to "Moved items to trash", "folder_create" to "Folder created", "folder_update" to "Folder renamed or moved",
    "folder_delete" to "Folder deleted", "trash_restore" to "Restored from trash", "trash_delete" to "Deleted forever",
    "trash_empty" to "Trash emptied", "zip_download" to "Downloaded ZIP",
    "share_create" to "Share link created", "share_revoke" to "Share link revoked", "share_download" to "Share link used",
    "share_password_failed" to "Share link: wrong password", "upload_link_create" to "Upload link created",
    "upload_link_revoke" to "Upload link revoked", "upload_link_password_failed" to "Upload link: wrong password",
    "admin_create_user" to "Admin: user created", "admin_update_user" to "Admin: user changed", "admin_delete_user" to "Admin: user deleted",
    "stream_link" to "Link to play in another app",
    "admin_update_settings" to "Admin: settings changed", "admin_backup_start" to "Admin: backup started",
    "admin_app_upload" to "Admin: Android app uploaded", "admin_app_update" to "Admin: Android app details changed",
    "cli_adduser" to "Server: user created", "cli_deleteuser" to "Server: user deleted", "cli_setadmin" to "Server: admin role changed",
    "cli_changepassword" to "Server: password changed", "cli_changeusername" to "Server: username changed", "cli_backup" to "Server: backup",
    "cli_disable2fa" to "Server: two-factor turned off",
    "device_pairing_start" to "Device pairing started", "device_pair" to "Device added", "device_pair_failed" to "Device pairing failed",
    "device_admin_pairing_start" to "Admin app pairing started", "device_admin_pairing_failed" to "Admin app pairing failed",
    "device_revoke" to "Device signed out", "device_signout" to "Device signed itself out",
    "drive_password_set" to "Network drive: password set", "drive_password_failed" to "Network drive: wrong password",
    "drive_upload" to "Network drive: uploaded", "drive_update" to "Network drive: file saved", "drive_file_update" to "Network drive: renamed or moved",
    "drive_delete" to "Network drive: moved to trash", "drive_folder_create" to "Network drive: folder created",
    "drive_folder_update" to "Network drive: folder renamed or moved", "drive_folder_delete" to "Network drive: folder deleted",
)

fun eventLabel(event: String) = EVENT_LABELS[event]?.let { t(it) } ?: event

/** The web's details(): the file/folder name first, then the rest as key=value (empty, null and false left out). */
fun eventDetails(e: Event): String {
    val parts = mutableListOf<String>()
    (e.details["name"] as? JsonPrimitive)?.contentOrNull?.let { parts += it }
    for ((k, v) in e.details) {
        if (k == "name" || v is JsonNull) continue
        val p = v as? JsonPrimitive
        if (p != null && (p.contentOrNull == "" || p.booleanOrNull == false)) continue
        parts += "$k=${p?.contentOrNull ?: v.toString()}"
    }
    return parts.joinToString(" · ")
}

class ActivityModel(app: Application) : AdminModel(app) {
    var events by mutableStateOf<List<Event>?>(null)
        private set
    var next by mutableStateOf<Long?>(null)
        private set
    var users by mutableStateOf(emptyList<String>())
        private set
    var types by mutableStateOf(emptyList<String>())
        private set
    var user by mutableStateOf<String?>(null)
    var event by mutableStateOf<String?>(null)
    var query by mutableStateOf("")

    fun load(more: Boolean = false) = request { api ->
        val page = io { api.events(user, event, query, if (more) next else null) }
        events = if (more) events.orEmpty() + page.events else page.events
        next = page.next
        page.users?.let { users = it }
        page.eventTypes?.let { types = it }
    }
}

@Composable
fun ActivityScreen(bottomBar: @Composable () -> Unit) {
    val model: ActivityModel = viewModel()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { if (model.events == null) model.load() }
    MessageEffect(model, host)
    TabScreen(t("Activity log"), bottomBar, snackbarHost = host) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                Column(Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                        Filter(t("All users"), model.user, model.users, { it }, Modifier.weight(1f)) { model.user = it; model.load() }
                        Filter(t("All actions"), model.event, model.types, ::eventLabel, Modifier.weight(1f)) { model.event = it; model.load() }
                    }
                    OutlinedTextField(
                        model.query, { model.query = it }, Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text(t("File name, IP…")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { model.load() }),
                        shape = RoundedCornerShape(Dimens.radius),
                    )
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            val list = model.events
            if (list != null && list.isEmpty()) {
                item { Box(Modifier.fillMaxWidth().padding(Dimens.space5)) { EmptyState(R.drawable.ic_list, t("No activity matches these filters."), androidx.compose.foundation.layout.PaddingValues()) } }
            }
            items(list.orEmpty(), key = { it.id }) { e ->
                EventRow(e)
                HorizontalDivider()
            }
            if (model.next != null) {
                item {
                    AppButton(onClick = { model.load(more = true) }, enabled = !model.busy,
                        modifier = Modifier.fillMaxWidth().padding(Dimens.space4)) { Text(t("Load more")) }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: Event) {
    val danger = Regex("failed|locked").containsMatchIn(e.event)
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2)) {
        Text(eventLabel(e.event), style = MaterialTheme.typography.titleSmall,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        Text(listOfNotNull(formatEpoch(e.ts), e.user ?: "—").joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val details = eventDetails(e)
        if (details.isNotEmpty()) {
            Text(details, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        e.ip?.takeIf { it.isNotEmpty() }?.let {
            Text("${t("IP")}: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A filter menu: [all] (no filter) and each value. */
@Composable
private fun Filter(all: String, selected: String?, values: List<String>, label: (String) -> String, modifier: Modifier, onSelect: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        AppButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(selected?.let(label) ?: all, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(all) }, onClick = { open = false; onSelect(null) })
            values.forEach { v -> DropdownMenuItem(text = { Text(label(v)) }, onClick = { open = false; onSelect(v) }) }
        }
    }
}
