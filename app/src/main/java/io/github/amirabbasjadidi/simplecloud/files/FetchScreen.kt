package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.upload.DownloadWorker
import android.app.Application
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.text.BidiFormatter
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.FetchJob
import io.github.amirabbasjadidi.simplecloud.api.ServerText
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

class FetchModel(app: Application) : AndroidViewModel(app) {
    var jobs by mutableStateOf<List<FetchJob>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** A one-off snackbar text; the screen clears it once shown. */
    var message by mutableStateOf<String?>(null)
    private var poll: Job? = null

    init { refresh() }

    /** Like fetch.js: every second while a job is queued or running, every 5 s after an error, then stops. */
    fun refresh() {
        poll?.cancel()
        poll = viewModelScope.launch {
            while (true) {
                error = act { api ->
                    val list = api.fetchJobs()
                    // Job errors are the server's English messages: shown in the UI language, like the web's T(j.error):
                    // the app's own strings first (FetchErrors), else the server's catalog, else as is.
                    val server = Account.session.value?.server?.toHttpUrl()
                    val lang = AppSettings.language(getApplication())
                    val app = getApplication<Application>()
                    // A job that just finished added a file: the open folders reload, like after an upload.
                    val wasActive = jobs.orEmpty().filter { it.active }.map { it.id }
                    if (list.any { it.id in wasActive && !it.active }) FolderModel.changed.tryEmit(Unit)
                    jobs = list.map { j ->
                        val e = j.error ?: return@map j
                        val m = FetchErrors.match(e)
                        j.copy(error = when {
                            m != null -> if (m.arg == null) app.getString(m.res) else app.getString(m.res, m.arg)
                            server != null -> ServerText.translate(server, e, lang)
                            else -> e
                        })
                    }
                }
                if (error == null && jobs.orEmpty().none { it.active }) break
                delay(if (error == null) 1000 else 5000)
            }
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

    fun remove(job: FetchJob) {
        viewModelScope.launch { act { it.deleteFetch(job.id) }?.let { message = it }; refresh() }
    }

    /** In the background (Transfers), like saving from the list. */
    fun save(job: FetchJob, uri: android.net.Uri) = viewModelScope.launch {
        DownloadWorker.add(getApplication(), "/files/${job.fileId}/download", job.name.orEmpty(), job.totalBytes ?: 0, uri)
        message = getApplication<Application>().getString(R.string.download_queued)
    }

}

/**
 * The web's «دریافت فایل از نشانی اینترنتی» page: URLs (one per line) into a folder, then the
 * server's jobs with progress, cancel / remove, and download once done.
 */
@Composable
fun FetchScreen(folderId: Long?, folderPath: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val model: FetchModel = viewModel { FetchModel(context.applicationContext as Application) }
    val snackbar = remember { SnackbarHostState() }
    var urls by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(folderId) } // the web preselects the folder it was opened from
    var targetPath by rememberSaveable { mutableStateOf(folderPath) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf<FetchJob?>(null) }
    val enterUrl = stringResource(R.string.enter_url)
    val started = stringResource(R.string.download_started)
    val saveLauncher = rememberLauncherForActivityResult(object : ActivityResultContracts.CreateDocument("*/*") {
        override fun createIntent(context: Context, input: String) = super.createIntent(context, input).setType("application/octet-stream")
    }) { uri -> saving?.let { if (uri != null) model.save(it, uri) }; saving = null }

    LaunchedEffect(model.message) {
        model.message?.let { snackbar.showSnackbar(it) }
        model.message = null
    }

    TabScreen(
        title = stringResource(R.string.fetch_title),
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
        snackbarHost = snackbar,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(),
            contentPadding = PaddingValues(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
            item {
                OutlinedTextField(
                    value = urls, onValueChange = { urls = it; formError = null },
                    label = { Text(stringResource(R.string.fetch_urls)) },
                    placeholder = { Text("https://example.com/file.zip", style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)) },
                    supportingText = { Text(formError ?: stringResource(R.string.fetch_hint)) },
                    isError = formError != null,
                    minLines = 4,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(Dimens.radius), modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), // the web's dir="ltr"
                )
            }
            item {
                Text(stringResource(R.string.fetch_hosts_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                // «ذخیره در»: the chosen folder; tapping it opens the same folder list as move.
                val label = stringResource(R.string.save_to)
                val path = targetPath ?: stringResource(R.string.my_files)
                AppButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label: $path" }) {
                    Icon(painterResource(R.drawable.ic_folder), null, Modifier.size(20.dp), tint = SimpleCloudTheme.colors.accent)
                    Text("$label: $path", Modifier.padding(start = Dimens.space2).weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item {
                AppButton(primary = true, enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                    val list = splitUrls(urls)
                    if (list.isEmpty()) { formError = enterUrl; return@AppButton }
                    busy = true
                    model.viewModelScope.launch {
                        formError = model.act { it.startFetch(list, target) }
                        busy = false
                        if (formError == null) { urls = ""; model.message = started; model.refresh() }
                    }
                }) {
                    Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.start_download), Modifier.padding(start = Dimens.space2))
                }
            }
            item { Text(stringResource(R.string.fetch_jobs), Modifier.padding(top = Dimens.space3).semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            model.error?.let { item { ErrorAlert(it) } }
            val jobs = model.jobs
            when {
                jobs == null -> item { Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                jobs.isEmpty() -> item { Text(stringResource(R.string.no_fetches), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else -> items(jobs, key = { it.id }) { job ->
                    JobRow(job, onSave = { saving = job; saveLauncher.launch(job.name.orEmpty()) }, onRemove = { model.remove(job) })
                }
            }
        }
    }
    if (picking) FolderPickerDialog(
        title = stringResource(R.string.save_to), confirm = stringResource(R.string.ok), initial = target, onDismiss = { picking = false },
    ) { d -> target = d.id; targetPath = d.id?.let { d.path }; null }
}

/**
 * The URLs typed or pasted, one per line (or space / comma separated), like fetch.js. Sent exactly as
 * written: a Mega link's "#key" must stay, the server needs it to decrypt.
 */
internal fun splitUrls(text: String): List<String> = text.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }

/** The web's `.queue-item`: URL (left-to-right), Download when done, Cancel / Remove, progress, status line. */
@Composable
private fun JobRow(job: FetchJob, onSave: () -> Unit, onRemove: () -> Unit) {
    val status = stringResource(when (job.status) {
        "queued" -> R.string.state_waiting
        "running" -> R.string.fetch_running
        "done" -> R.string.fetch_done
        "failed" -> R.string.fetch_failed
        else -> R.string.fetch_cancelled
    })
    val detail = buildList {
        add(status)
        if (job.status == "running") add(sizeText(job.doneBytes) + (job.totalBytes?.let { " / " + sizeText(it) } ?: ""))
        if (job.status == "done") job.name?.let { add(BidiFormatter.getInstance().unicodeWrap(it)) } // a Latin name inside the Persian line
        if (job.status == "failed") job.error?.let { add(it) }
    }.joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        Text(job.url, style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr), maxLines = 2, overflow = TextOverflow.Ellipsis)
        val progress = when {
            job.status == "done" -> 1f
            job.totalBytes != null && job.totalBytes > 0 -> (job.doneBytes.toFloat() / job.totalBytes).coerceIn(0f, 1f)
            else -> null
        }
        val colors = SimpleCloudTheme.colors
        val barColor = when (job.status) { "done" -> colors.success; "failed" -> colors.danger; else -> MaterialTheme.colorScheme.primary }
        val label = stringResource(R.string.progress) + ": " + job.url
        Row(Modifier.padding(vertical = Dimens.space2).semantics { contentDescription = label }) {
            if (progress == null && job.status == "running") LinearProgressIndicator(Modifier.fillMaxWidth(), color = barColor)
            else LinearProgressIndicator(progress = { progress ?: 0f }, modifier = Modifier.fillMaxWidth(), color = barColor)
        }
        Text(detail, style = MaterialTheme.typography.bodySmall,
            color = if (job.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = Dimens.space2), horizontalArrangement = Arrangement.spacedBy(Dimens.space2), verticalAlignment = Alignment.CenterVertically) {
            if (job.status == "done" && job.fileId != null) {
                AppButton(onClick = onSave) {
                    Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.download), Modifier.padding(start = Dimens.space2))
                }
            }
            val action = stringResource(if (job.active) R.string.cancel else R.string.remove)
            AppButton(onClick = onRemove, modifier = Modifier.heightIn(min = Dimens.tap).semantics { contentDescription = "$action: ${job.url}" }) {
                Text(action)
            }
        }
        HorizontalDivider(Modifier.padding(top = Dimens.space3))
    }
}
