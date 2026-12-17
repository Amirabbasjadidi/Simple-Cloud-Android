package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.api.AppRelease
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.files.formatEpoch
import io.github.amirabbasjadidi.simplecloud.files.sizeText
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.InfoAlert
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

/** An older APK than the current one: asked before it is sent again with force. */
data class Downgrade(val current: String, val uploaded: String, val retry: () -> Unit)

class AppsModel(private val app: Application) : AdminModel(app) {
    /** The normal app on the server; null = none uploaded. */
    var android by mutableStateOf<AppRelease?>(null)
        private set
    var admin by mutableStateOf<AppRelease?>(null)
        private set
    var loaded by mutableStateOf(false)
        private set
    var downgrade by mutableStateOf<Downgrade?>(null)
    /** What the long request is doing (downloading from GitHub, uploading). */
    var working by mutableStateOf<String?>(null)
        private set
    /** 0..1 while an upload is being sent (its size known); null otherwise. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var notesFa by mutableStateOf("")
    var notesEn by mutableStateOf("")
    var minVersion by mutableStateOf("")

    fun load() = request { api ->
        // The normal app's info is public: the admin token may not call it (docs/api.md §9).
        val server = Account.session.value?.server ?: return@request
        showAndroid(io { ApiClient(server.toHttpUrl()).appRelease() })
        admin = io { api.appRelease(admin = true) }
        loaded = true
    }

    private fun showAndroid(r: AppRelease?) {
        android = r
        notesFa = r?.notes?.get("fa").orEmpty()
        notesEn = r?.notes?.get("en").orEmpty()
        minVersion = r?.minVersionCode?.let(::versionText).orEmpty()
    }

    /** Sends with force=false; a 409 downgrade asks, and yes sends again with force. */
    private fun install(adminApp: Boolean, doing: String, attempt: (ApiClient, Boolean) -> ApkInstalled) {
        fun go(force: Boolean) {
            request(onError = { e, _ ->
                val data = (e as? ApiException)?.data
                if ((data?.get("downgrade") as? JsonPrimitive)?.contentOrNull == "true") {
                    downgrade = Downgrade(data.str("current"), data.str("uploaded")) { go(true) }
                    true
                } else false
            }) { _ ->
                working = doing
                try {
                    // The server may take minutes to fetch a release from GitHub: a client that waits that long.
                    val s = Account.session.value ?: return@request
                    val r = io { attempt(ApiClient(s.server.toHttpUrl(), s.token, SLOW), force) }
                    if (adminApp) admin = r.app else showAndroid(r.app)
                    message = when {
                        r.unchanged -> t("Version {version} is already the current one.", "version" to r.app.versionName)
                        adminApp -> t("Admin app {version} downloaded.", "version" to r.app.versionName)
                        else -> t("Android app {version} uploaded.", "version" to r.app.versionName)
                    }
                } finally {
                    working = null
                    progress = null
                }
            }
        }
        go(false)
    }

    fun fromGithub(adminApp: Boolean) = install(adminApp, t("Downloading the latest release from GitHub…")) { api, force ->
        api.apkFromGithub(adminApp, force)
    }

    /** Streams the picked file to the server (no copy on the phone). */
    fun upload(uri: Uri) {
        val resolver = app.contentResolver
        val (name, size) = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) (c.getString(0) ?: "app.apk") to (if (c.isNull(1)) -1L else c.getLong(1)) else null
        } ?: ("app.apk" to -1L)
        val body = object : RequestBody() {
            override fun contentType(): MediaType = APK_TYPE
            override fun contentLength() = size
            override fun writeTo(sink: BufferedSink) {
                var sent = 0L
                if (size > 0) progress = 0f
                (resolver.openInputStream(uri) ?: throw java.io.IOException("cannot open")).source().use { src ->
                    val buffer = okio.Buffer()
                    while (true) {
                        val n = src.read(buffer, 65536)
                        if (n < 0) break
                        sink.write(buffer, n)
                        sent += n
                        if (size > 0) {
                            val p = (sent.toFloat() / size).coerceAtMost(1f)
                            if (p - (progress ?: 0f) >= 0.01f || p == 1f) progress = p // at most ~100 updates
                        }
                    }
                }
            }
        }
        install(adminApp = false, doing = t("Upload")) { api, force -> api.uploadApk(body, name, force) }
    }

    fun saveInfo() = request { api ->
        val r = io { api.saveApkInfo(notesFa, notesEn, digits(minVersion).ifEmpty { null }) }
        showAndroid(r.app)
        message = t("Settings saved.")
    }
}

private val SLOW = okhttp3.OkHttpClient.Builder()
    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(10, java.util.concurrent.TimeUnit.MINUTES)
    .writeTimeout(10, java.util.concurrent.TimeUnit.MINUTES)
    .build()

private fun kotlinx.serialization.json.JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

/** The web admin page's two app cards: the normal app (upload, GitHub, notes, minimum) and this admin app. */
@Composable
fun AppsScreen(onBack: () -> Unit) {
    val model: AppsModel = viewModel()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { model.load() }
    MessageEffect(model, host)
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::upload) }
    SubScreen(stringResource(R.string.admin_apps), onBack, host) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            if (model.busy && model.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.working?.let { doing ->
                val p = model.progress
                // Sent but not answered yet: the server is checking the APK.
                Text(if (p == null) doing else "$doing · ${pct(p * 100.0)}", Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2),
                    style = MaterialTheme.typography.bodyMedium)
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.space4))
            }
            if (!model.loaded) return@Column
            SectionTitle(t("Android app"))
            Text(t("Phones on your network install and update the app from this server, without the internet. Upload the signed APK by hand, or let the server download the latest GitHub release."),
                Modifier.padding(horizontal = Dimens.space4), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val a = model.android
            if (a == null) Text(t("No APK uploaded yet."), Modifier.padding(Dimens.space4)) else ApkInfo(a, sha = true)
            Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                AppButton(onClick = { pick.launch(arrayOf(APK_TYPE.toString(), "application/octet-stream")) }, enabled = !model.busy,
                    modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.admin_choose_apk)) }
                AppButton(onClick = { model.fromGithub(adminApp = false) }, primary = true, enabled = !model.busy,
                    modifier = Modifier.fillMaxWidth()) { Text(t("Get the latest from GitHub")) }
            }
            if (a != null) {
                Column(Modifier.padding(horizontal = Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                    TextArea(model.notesFa, { model.notesFa = it }, t("Release notes (Persian)"))
                    TextArea(model.notesEn, { model.notesEn = it }, t("Release notes (English)"))
                    OutlinedTextField(model.minVersion, { model.minVersion = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(t("Minimum supported version")) }, placeholder = { Text("1.0.1") },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr), shape = RoundedCornerShape(Dimens.radius))
                    Text(t("For example 1.0.1. Older apps must update before they can be used. Empty = no minimum."),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AppButton(onClick = model::saveInfo, enabled = !model.busy) { Text(t("Save")) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space4))
            SectionTitle(t("Admin app"))
            val admin = model.admin
            if (admin == null) Text(t("Not downloaded yet."), Modifier.padding(Dimens.space4)) else ApkInfo(admin, sha = false)
            Column(Modifier.padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                AppButton(onClick = { model.fromGithub(adminApp = true) }, primary = true, enabled = !model.busy,
                    modifier = Modifier.fillMaxWidth()) { Text(t("Get the latest from GitHub")) }
                InfoAlert(stringResource(R.string.admin_this_app_update))
            }
        }
    }
    model.downgrade?.let { d ->
        Confirm(
            t("Version {uploaded} is older than the current version {current}. Phones that already have the newer version will not be offered it. Replace the current APK anyway?",
                "uploaded" to d.uploaded, "current" to d.current),
            t("Replace"), onConfirm = d.retry, onDismiss = { model.downgrade = null }, title = t("Older version"), danger = true,
        )
    }
}

@Composable
private fun ApkInfo(a: AppRelease, sha: Boolean) {
    LabeledValue(t("Version"), "${a.versionName} (${a.versionCode})", ltr = true)
    LabeledValue(t("Size"), sizeText(a.size))
    if (sha) LabeledValue("SHA-256", a.sha256, ltr = true)
    a.uploadedAt?.let { LabeledValue(t("Uploaded"), formatEpoch(it)) }
}

@Composable
private fun TextArea(value: String, onChange: (String) -> Unit, label: String) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), minLines = 2, label = { Text(label) },
    textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content), shape = RoundedCornerShape(Dimens.radius),
)
