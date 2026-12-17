package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import android.content.ClipData
import androidx.activity.compose.LocalActivity
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.files.sizeText
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.RadioRow
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToLong

/** The users list and its changes; one per activity, shared by the list and a user's screen. */
class UsersModel(app: Application) : AdminModel(app) {
    var users by mutableStateOf<List<AdminUser>?>(null)
        private set
    var driveAvailable by mutableStateOf(false)
        private set
    /** reset_password's answer, shown once: (username, temporary password). */
    var temporaryPassword by mutableStateOf<Pair<String, String>?>(null)

    fun load() = request { api ->
        users = io { api.users() }
        driveAvailable = runCatching { io { api.serverSettings() } }.getOrNull()?.driveAvailable == true
    }

    fun patch(user: AdminUser, change: JsonObject, ok: String?) = request { api ->
        val r = io { api.updateUser(user.id, change) }
        val password = r.temporaryPassword
        if (password != null) temporaryPassword = user.username to password else if (ok != null) message = ok
        users = io { api.users() }
    }

    fun create(username: String, password: String, isAdmin: Boolean, quotaMb: Long?, mustChange: Boolean, onDone: () -> Unit) = request { api ->
        io { api.createUser(username, password, isAdmin, quotaMb, mustChange) }
        message = if (mustChange) t("User created. They must change the password at first login.") else getApplication<Application>().getString(R.string.admin_user_created)
        onDone()
        users = io { api.users() }
    }

    /** [onError] keeps the dialog open with the server's reason. */
    fun delete(user: AdminUser, body: JsonObject, onDone: () -> Unit, onError: (String) -> Unit) =
        request(onError = { _, text -> onError(text); true }) { api ->
            val r = io { api.deleteUser(user.id, body) }
            message = if (r.overQuota && r.receiver != null) t("{name} is now over their quota.", "name" to iso(r.receiver))
            else t("User deleted.")
            onDone()
            users = io { api.users() }
        }
}

@Composable
private fun usersModel(): UsersModel = viewModel(LocalActivity.current as ComponentActivity)

@Composable
fun UsersScreen(bottomBar: @Composable () -> Unit, onOpen: (Long) -> Unit) {
    val model = usersModel()
    val host = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { model.load() }
    MessageEffect(model, host)
    TabScreen(t("Users"), bottomBar, snackbarHost = host, actions = {
        IconButton(onClick = model::load, enabled = !model.busy) { Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.try_again)) }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            item {
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                AppButton(onClick = { creating = true }, primary = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2)) { Text(t("Create user")) }
                SearchField(query, { query = it }, Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space1))
            }
            items(matching(model.users.orEmpty(), query), key = { it.id }) { u ->
                UserRow(u) { onOpen(u.id) }
                HorizontalDivider()
            }
        }
    }
    if (creating) CreateUserDialog(model, onDismiss = { creating = false })
    TemporaryPasswordDialog(model)
}

/** Users whose name contains [query], case ignored (the web's delete-dialog search). */
fun matching(users: List<AdminUser>, query: String): List<AdminUser> =
    query.trim().lowercase().let { q -> if (q.isEmpty()) users else users.filter { q in it.username.lowercase() } }

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(t("Search users")) },
    leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), shape = RoundedCornerShape(Dimens.radius),
)

@Composable
private fun UserRow(u: AdminUser, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap).clickable(onClickLabel = stringResource(R.string.open), onClick = onClick)
            .padding(horizontal = Dimens.space4, vertical = Dimens.space3),
        verticalArrangement = Arrangement.spacedBy(Dimens.space1),
    ) {
        Text(u.username + if (u.isSelf) " (${t("you")})" else "", style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
        Text(listOf(if (u.isAdmin) t("Admin") else t("User"), status(u), usage(u)).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (overQuota(u)) Text(t("Over quota"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
    }
}

private fun status(u: AdminUser) = when {
    u.disabled -> t("Disabled")
    u.mustChangePassword -> t("Must change password")
    else -> t("Active")
}

private fun overQuota(u: AdminUser) = u.quotaBytes != null && u.quotaBytes > 0 && u.usedBytes > u.quotaBytes

@Composable
private fun usage(u: AdminUser) = "${sizeText(u.usedBytes)} · ${num(u.fileCount)} ${t("files")}"

/** One user: what the web's row shows and every action it offers. */
@Composable
fun UserScreen(id: Long, onBack: () -> Unit) {
    val model = usersModel()
    val host = remember { SnackbarHostState() }
    MessageEffect(model, host)
    val u = model.users?.firstOrNull { it.id == id }
    var ask by remember { mutableStateOf<String?>(null) } // which confirmation is open
    var deleting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (model.users == null) model.load() } // back here after the app was closed
    LaunchedEffect(u == null, model.users) { if (u == null && model.users != null) onBack() } // deleted (or gone)
    SubScreen(u?.username ?: "", onBack, host) { padding ->
        if (u == null) return@SubScreen
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LabeledValue(t("Role"), if (u.isAdmin) t("Admin") else t("User"))
            LabeledValue(t("Status"), status(u), error = u.disabled)
            LabeledValue(t("Usage"), usage(u) + if (overQuota(u)) " · " + t("Over quota") else "", error = overQuota(u))
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            QuotaEditor(u, model)
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            SwitchRow(t("URL download limit") + ": " + t("No limit"), u.fetchUnlimited, !model.busy) {
                model.patch(u, buildJsonObject { put("fetch_unlimited", it) }, t("URL download limit updated."))
            }
            if (model.driveAvailable) {
                SwitchRow(t("Network drive"), u.driveEnabled, !model.busy,
                    note = if (u.driveEnabled && !u.drivePasswordSet) t("no drive password yet") else null) {
                    model.patch(u, buildJsonObject { put("drive_enabled", it) }, if (it) t("Network drive turned on.") else t("Network drive turned off."))
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            Column(Modifier.padding(horizontal = Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                val enabled = !model.busy
                AppButton(onClick = {
                    model.patch(u, buildJsonObject { put("disabled", !u.disabled) }, if (u.disabled) t("User enabled.") else t("User disabled."))
                }, enabled = enabled && !u.isSelf, modifier = Modifier.fillMaxWidth()) { Text(if (u.disabled) t("Enable") else t("Disable")) }
                AppButton(onClick = { model.patch(u, buildJsonObject { put("is_admin", !u.isAdmin) }, t("Role updated.")) },
                    enabled = enabled && !u.isSelf, modifier = Modifier.fillMaxWidth()) { Text(if (u.isAdmin) t("Remove admin") else t("Make admin")) }
                AppButton(onClick = { ask = "password" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(t("Reset password")) }
                if (u.totpEnabled) {
                    AppButton(onClick = { ask = "2fa" }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(t("Reset 2FA")) }
                }
                TextButton(onClick = { deleting = true }, enabled = enabled && !u.isSelf, modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.tap),
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(t("Delete user")) }
            }
        }
        when (ask) {
            "password" -> Confirm("${t("Reset the password of")} ${iso(u.username)}?", t("Reset"),
                onConfirm = { model.patch(u, buildJsonObject { put("reset_password", true) }, null) }, onDismiss = { ask = null })
            "2fa" -> Confirm("${t("Turn off two-factor authentication for")} ${iso(u.username)}?", t("Turn off"),
                onConfirm = { model.patch(u, buildJsonObject { put("reset_2fa", true) }, t("Two-factor authentication turned off.")) },
                onDismiss = { ask = null })
        }
        if (deleting) DeleteUserDialog(model, u, onDismiss = { deleting = false })
    }
    TemporaryPasswordDialog(model)
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, enabled: Boolean, note: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = Dimens.space4, vertical = Dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** The quota as a number and MB / GB (1 GB = 1024 MB, as the web counts); empty = unlimited. */
@Composable
private fun QuotaEditor(u: AdminUser, model: UsersModel) {
    val mb = u.quotaBytes?.takeIf { it > 0 }?.let { it / 1048576.0 }
    val startGb = mb == null || mb >= 1024
    var value by rememberSaveable(u.quotaBytes) {
        mutableStateOf(if (mb == null) "" else if (startGb) trim(mb / 1024) else mb.roundToLong().toString())
    }
    var gb by rememberSaveable(u.quotaBytes) { mutableStateOf(startGb) }
    SectionTitle(t("Quota"))
    QuotaFields(value, { value = it }, gb, { gb = it }, enabled = !model.busy)
    AppButton(
        onClick = { model.patch(u, buildJsonObject { put("quota_mb", toMb(value, gb)) }, t("Quota updated.")) },
        enabled = !model.busy && (value.isBlank() || parseNumber(value) != null),
        modifier = Modifier.padding(horizontal = Dimens.space4),
    ) { Text(t("Save")) }
}

@Composable
private fun QuotaFields(value: String, onValue: (String) -> Unit, gb: Boolean, onGb: (Boolean) -> Unit, enabled: Boolean) {
    Column(Modifier.padding(horizontal = Dimens.space4)) {
        OutlinedTextField(
            value, onValue, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
            label = { Text(t("Quota (empty = unlimited)")) }, placeholder = { Text("∞") },
            isError = value.isNotBlank() && parseNumber(value) == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(Dimens.radius),
        )
        Row(Modifier.selectableGroup()) {
            Column(Modifier.weight(1f)) { RadioRow(t("MB"), !gb) { onGb(false) } }
            Column(Modifier.weight(1f)) { RadioRow(t("GB"), gb) { onGb(true) } }
        }
    }
}

private fun trim(v: Double) = if (v == Math.floor(v)) v.toLong().toString() else "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

/** Persian / Arabic digits and decimal separators count; null when it isn't a non-negative number. */
fun parseNumber(text: String): Double? = text.trim()
    .map { if (it.isDigit()) Character.forDigit(Character.digit(it, 10), 10) else if (it == '٫' || it == ',') '.' else it }
    .joinToString("").toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }

/** The API takes MB; empty = unlimited (null). */
fun toMb(text: String, gb: Boolean): Long? =
    if (text.isBlank()) null else parseNumber(text)?.let { (it * if (gb) 1024 else 1).roundToLong() }

@Composable
private fun CreateUserDialog(model: UsersModel, onDismiss: () -> Unit) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var quota by rememberSaveable { mutableStateOf("") }
    var gb by rememberSaveable { mutableStateOf(true) }
    var admin by rememberSaveable { mutableStateOf(false) }
    var mustChange by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(t("Create user")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                LatinField(username, { username = it }, t("Username"))
                PasswordField(password, { password = it })
                QuotaFields(quota, { quota = it }, gb, { gb = it }, enabled = true)
                CheckRow(t("Admin"), admin) { admin = it }
                CheckRow(t("Must change the password at first sign-in"), mustChange) { mustChange = it }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !model.busy && username.isNotBlank() && password.isNotEmpty() && (quota.isBlank() || parseNumber(quota) != null),
                onClick = { model.create(username.trim(), password, admin, toMb(quota, gb), mustChange, onDone = onDismiss) },
            ) { Text(t("Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun LatinField(value: String, onChange: (String) -> Unit, label: String) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false), shape = RoundedCornerShape(Dimens.radius),
)

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(t("Password")) },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { show = !show }) { Icon(painterResource(R.drawable.ic_eye), t(if (show) "Hide password" else "Show password")) }
        },
        shape = RoundedCornerShape(Dimens.radius),
    )
}

@Composable
private fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(text, Modifier.padding(start = Dimens.space3))
    }
}

/** Delete a user: their files go to another user (an existing one, or a new one made here) or are deleted. */
@Composable
private fun DeleteUserDialog(model: UsersModel, u: AdminUser, onDismiss: () -> Unit) {
    val others = model.users.orEmpty().filter { it.id != u.id }.sortedBy { it.username.lowercase() }
    var transfer by rememberSaveable { mutableStateOf(true) }
    var to by rememberSaveable { mutableStateOf(others.firstOrNull()?.username) } // null = a new user
    var newName by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var mustChange by rememberSaveable { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val hasFiles = u.fileCount > 0
    val size = sizeText(u.usedBytes)
    val count = num(u.fileCount)
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(t("Delete user")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                Text((if (hasFiles) t("{name} has {count} files ({size}).", "name" to iso(u.username), "count" to count, "size" to size)
                else t("{name} has no files. Only the account is deleted.", "name" to iso(u.username))) + " " + t("This cannot be undone."))
                if (hasFiles) {
                    Text(t("What happens to their files?"), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.selectableGroup()) {
                        RadioRow(t("Transfer the files to:"), transfer) { transfer = true }
                        if (transfer) {
                            Column(Modifier.padding(start = Dimens.space5).selectableGroup()) {
                                if (others.size > 8) SearchField(query, { query = it }) // the web shows it from 9 users
                                matching(others, query).forEach { o ->
                                    RadioRow(o.username + (if (o.isAdmin) " · ${t("Admin")}" else "") + (if (o.disabled) " · ${t("Disabled")}" else ""), to == o.username) { to = o.username }
                                }
                                RadioRow(t("+ New user…"), to == null) { to = null }
                                if (to == null) {
                                    LatinField(newName, { newName = it }, t("Username"))
                                    PasswordField(newPassword, { newPassword = it })
                                    CheckRow(t("Must change the password at first sign-in"), mustChange) { mustChange = it }
                                }
                            }
                        }
                        RadioRow(t("Delete the files permanently"), !transfer) { transfer = false }
                    }
                    // Quota preview, as the web: the transfer is allowed, but say so before confirming.
                    // shortcut: a new receiver gets the server's default quota, which the API does not give; no preview for it.
                    val receiver = others.firstOrNull { it.username == to }
                    val quota = receiver?.quotaBytes?.takeIf { it > 0 }
                    val after = (receiver?.usedBytes ?: 0) + u.usedBytes
                    if (transfer && receiver != null && quota != null && after > quota) {
                        Text(t("{name} would use {after} of a {quota} quota. The transfer is allowed, but they will be over their quota.",
                            "name" to iso(receiver.username), "after" to sizeText(after), "quota" to sizeText(quota)),
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !model.busy,
                colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                onClick = {
                    val target = to
                    val body = when {
                        !hasFiles -> JsonObject(emptyMap())
                        !transfer -> buildJsonObject { put("files", "delete") }
                        target != null -> buildJsonObject { put("files", "transfer"); put("to", target) }
                        newName.isBlank() -> { error = t("Enter a username for the new user."); return@TextButton }
                        else -> buildJsonObject {
                            put("files", "transfer")
                            put("new_user", buildJsonObject {
                                put("username", newName.trim()); put("password", newPassword); put("must_change_password", mustChange)
                            })
                        }
                    }
                    error = null
                    model.delete(u, body, onDone = onDismiss, onError = { error = it })
                },
            ) { Text(t("Delete")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** reset_password's temporary password: shown once, selectable and copyable. */
@Composable
private fun TemporaryPasswordDialog(model: UsersModel) {
    val (name, password) = model.temporaryPassword ?: return
    val clipboard = LocalClipboard.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {}, // only "Done" closes it: the password is never shown again
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(t("Password reset")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                Text("${t("Temporary password for")} ${iso(name)}:")
                SelectionContainer {
                    Text(password, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
                }
                Text(stringResource(R.string.admin_password_once), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("password", password))); copied = true }
                }) { Text(stringResource(if (copied) R.string.admin_copied else R.string.admin_copy)) }
            }
        },
        confirmButton = { TextButton(onClick = { model.temporaryPassword = null }) { Text(t("Done")) } },
    )
}
