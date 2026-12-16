package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.files.formatDate
import io.github.amirabbasjadidi.simplecloud.files.formatEpoch
import io.github.amirabbasjadidi.simplecloud.files.sizeText
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.InfoAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class SystemModel(app: Application) : AdminModel(app) {
    var stats by mutableStateOf<SystemStats?>(null)
        private set
    var run by mutableStateOf<BackupRun?>(null)
        private set
    private var poller: Job? = null

    fun load() = request { api ->
        val s = io { api.system() }
        stats = s
        run = s.backupRun
        if (s.backupRun?.running == true) poll(api)
    }

    fun backUpNow() = request(onError = { e, _ ->
        // 409 "already running" carries that run: follow it instead of only failing.
        val busyRun = (e as? ApiException)?.data?.get("run")?.let { runCatching { ApiClient.json.decodeFromJsonElement<BackupRun>(it) }.getOrNull() }
        if (busyRun != null) { run = busyRun; Account.session.value?.api()?.let(::poll) }
        false
    }) { api ->
        run = io { api.startBackup() }
        poll(api)
    }

    /** Every second while the backup runs (every 3 s after a failed check); then says how it ended and reloads. */
    private fun poll(api: ApiClient) {
        poller?.cancel()
        poller = viewModelScope.launch {
            while (true) {
                val r = runCatching { io { api.backupRun() } }
                if (r.isFailure) { delay(3000); continue }
                run = r.getOrNull()
                if (run?.running != true) break
                delay(1000)
            }
            val done = run
            message = if (done?.status == "done") t("Database backup finished.") else "${t("Backup failed")}: ${t(done?.error.orEmpty())}"
            load()
        }
    }
}

@Composable
fun SystemScreen(bottomBar: @Composable () -> Unit) {
    val model: SystemModel = viewModel()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { model.load() }
    MessageEffect(model, host)
    TabScreen(t("System and storage"), bottomBar, snackbarHost = host, actions = {
        IconButton(onClick = model::load, enabled = !model.busy) { Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.try_again)) }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val s = model.stats ?: return@Column
            Column(Modifier.padding(horizontal = Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                (s.warnings + s.backups.warnings).forEach { w ->
                    val code = w.str("code")
                    val text = warningText(w)
                    if (code in setOf("over_allocated", "backup_not_writable", "low_disk")) ErrorAlert(text) else InfoAlert(text)
                }
            }
            DiskSection(s.disk)
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            SectionTitle(t("Quota allocation"))
            LabeledValue(t("Sum of all quotas"), sizeText(s.allocation.quotaTotal), error = s.allocation.overAvailable)
            LabeledValue(t("Disk capacity"), sizeText(s.allocation.capacity))
            LabeledValue(t("Free space plus cloud data"), sizeText(s.allocation.available))
            LabeledValue(t("Users with unlimited quota"), s.allocation.unlimitedUsers.joinToString(listSeparator()).ifEmpty { t("None") })
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            SectionTitle(t("Storage by user"))
            s.users.sortedByDescending { it.used }.forEach { u ->
                Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics(mergeDescendants = true) {}) {
                    Text(u.username + if (u.disabled) " · ${t("Disabled")}" else "", style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Content))
                    Text("${t("Used")}: ${sizeText(u.used)} · ${num(u.fileCount)} ${t("files")}", style = MaterialTheme.typography.bodyMedium)
                    Text("${t("Quota")}: ${u.quota?.let { sizeText(it) } ?: t("Unlimited")} · ${t("% of quota")}: ${pct(u.pctQuota)}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${t("% of disk")}: ${pct(u.pctDisk)} · ${t("Share of cloud data")}: ${pct(u.pctCloud)}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            SectionTitle(t("Largest files"))
            if (s.largest.isEmpty()) Text(t("No files yet."), Modifier.padding(horizontal = Dimens.space4))
            s.largest.forEach { f ->
                Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space1).semantics(mergeDescendants = true) {}) {
                    Text(f.name, style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
                    Text("${sizeText(f.size)} · ${f.owner} · ${formatDate(f.createdAt)}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            BackupSection(s.backups, model)
            Text("${t("Updated")} ${formatEpoch(s.generatedAt)} · ${t("Figures are refreshed at most once a minute.")}",
                Modifier.padding(Dimens.space4), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The web's stacked bar: Simple Cloud files, other data, free; then the same as text. */
@Composable
private fun DiskSection(d: Disk) {
    SectionTitle(t("Disk"))
    val cloud = MaterialTheme.colorScheme.primary
    val other = MaterialTheme.colorScheme.tertiary
    val free = MaterialTheme.colorScheme.surfaceVariant
    val description = "${t("Disk usage")}: ${t("Simple Cloud files")} ${sizeText(d.cloud)}, ${t("Other data on this disk")} ${sizeText(d.other)}, ${t("Free")} ${sizeText(d.free)}"
    Row(
        Modifier.padding(horizontal = Dimens.space4).fillMaxWidth().height(16.dp).clip(RoundedCornerShape(Dimens.radius))
            .semantics { contentDescription = description },
    ) {
        listOf(d.cloud to cloud, d.other to other, d.free to free).forEach { (bytes, color) ->
            if (d.total > 0 && bytes > 0) Box(Modifier.weight(bytes.toFloat() / d.total).fillMaxHeight().background(color))
        }
    }
    Legend(cloud, t("Simple Cloud files"), sizeText(d.cloud))
    Legend(other, t("Other data on this disk"), sizeText(d.other))
    Legend(free, t("Free"), "${sizeText(d.free)} (${pct(d.freePct)})")
    Text(t("{used} of {total} used", "used" to sizeText(d.used), "total" to sizeText(d.total)),
        Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space1), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Legend(color: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space1), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.size(Dimens.space2))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BackupSection(b: Backups, model: SystemModel) {
    SectionTitle(t("Database backups"))
    LabeledValue(t("Last backup"), b.last?.let { "${formatEpoch(it)} (${t("{age} hours ago", "age" to num(b.ageHours ?: 0.0, 1))})" } ?: t("Never"))
    LabeledValue(t("Nightly timer"), when (b.timer) {
        null -> t("Unknown (not a systemd install)")
        true -> t("On (daily at 03:00)")
        false -> t("Off")
    })
    LabeledValue(t("Folder"), b.folder, ltr = true)
    LabeledValue(t("Retention"), t("Keeps the newest {n}", "n" to num(b.keep)) + " · " + t("{n} database backups", "n" to num(b.count)))
    b.archives.forEach { a ->
        Text("${a.name} · ${formatEpoch(a.mtime)} · ${sizeText(a.size)}", Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space1),
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val run = model.run
    val running = run?.running == true
    Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
        AppButton(onClick = model::backUpNow, primary = true, enabled = b.writable && !running && !model.busy, modifier = Modifier.fillMaxWidth()) {
            Text(t("Back up now"))
        }
        if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
        run?.let { r ->
            val text = when (r.status) {
                "running" -> t("Backing up…")
                "done" -> "${t("Last manual backup finished")}: ${r.path?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()} · ${r.finishedAt?.let { formatEpoch(it) }.orEmpty()}"
                else -> "${t("Backup failed")}: ${t(r.error.orEmpty())}"
            }
            Text(text, style = MaterialTheme.typography.bodyMedium,
                color = if (r.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
private fun JsonObject.dbl(key: String) = (get(key) as? JsonPrimitive)?.doubleOrNull ?: 0.0

@Composable
private fun listSeparator() = if (LocalLanguageIsPersian()) "، " else ", "

@Composable
private fun LocalLanguageIsPersian() = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "fa"

/** The web's WARNINGS: each code worded with its numbers. Unknown codes show as they are. */
@Composable
private fun warningText(w: JsonObject): String = when (w.str("code")) {
    "over_allocated" -> t("{allocated} is allocated in quotas, but only {available} is available (free space plus current cloud data). If users fill their quotas, the disk will run out.",
        "allocated" to sizeText(w.dbl("allocated").toLong()), "available" to sizeText(w.dbl("available").toLong()))
    "unlimited_users" -> t("Users with an unlimited quota can fill the whole disk: {users}.",
        "users" to (w["users"]?.jsonArray?.joinToString(listSeparator()) { it.jsonPrimitive.content } ?: ""))
    "low_disk" -> t("Only {free} ({pct}) is free on the upload disk (warning below {threshold}%).",
        "free" to sizeText(w.dbl("free").toLong()), "pct" to pct(w.dbl("free_pct")), "threshold" to num(w.dbl("threshold")))
    "backup_missing" -> t("No database backup was found in the backup folder.")
    "backup_old" -> t("The newest database backup is {age} hours old (more than {limit} hours).",
        "age" to num(w.dbl("age_hours"), 1), "limit" to num(w.dbl("limit")))
    "backup_not_writable" -> t("The backup folder {folder} is not writable by the Simple Cloud service. Re-run the installer or fix the folder's permissions.",
        "folder" to w.str("folder").orEmpty())
    "backup_timer_off" -> t("The nightly database backup timer is off.")
    else -> w.str("code").orEmpty()
}
