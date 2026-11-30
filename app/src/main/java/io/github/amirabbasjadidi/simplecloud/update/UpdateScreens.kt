package io.github.amirabbasjadidi.simplecloud.update

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.AppRelease
import io.github.amirabbasjadidi.simplecloud.files.TransferDialog
import io.github.amirabbasjadidi.simplecloud.files.Transfers
import io.github.amirabbasjadidi.simplecloud.files.errorText
import io.github.amirabbasjadidi.simplecloud.files.sizeText
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class UpdateModel(private val app: Application) : AndroidViewModel(app) {
    var checking by mutableStateOf(false)
        private set
    /** A successful check happened while this screen was open (so "no APK on the server" is known, not assumed). */
    var checked by mutableStateOf(false)
        private set
    /** Why the last check or install failed: shown under the button. */
    var message by mutableStateOf<String?>(null)
    /** Android doesn't let us install yet: explain, then open its setting. */
    var askPermission by mutableStateOf(false)
    private var waitingFor: AppRelease? = null // install as soon as the permission comes back on
    private val transfers = Transfers(app, viewModelScope) { message = it }
    val transfer get() = transfers.transfer

    fun check() {
        if (checking) return
        viewModelScope.launch {
            checking = true
            message = null
            try {
                Updater.check(app)
                checked = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = errorText(app, e, R.string.network_error)
            } finally {
                checking = false
            }
        }
    }

    fun install(r: AppRelease) {
        message = null
        if (!app.packageManager.canRequestPackageInstalls()) {
            waitingFor = r
            askPermission = true
            return
        }
        transfers.run("simplecloud-${r.versionName}.apk") { progress ->
            try {
                Updater.install(app, Updater.download(app, r, progress))
            } catch (e: Updater.Rejected) {
                message = app.getString(e.text)
            }
        }
    }

    /** Back from Android's "install unknown apps" page: carry on if it was allowed. */
    fun resumed() {
        val r = waitingFor ?: return
        if (askPermission || !app.packageManager.canRequestPackageInstalls()) return
        waitingFor = null
        install(r)
    }

    fun cancel() = transfers.cancel()
}

/** Settings → «به‌روزرسانی»: the installed version, and what the server offers. */
@Composable
fun UpdateSection(heading: @Composable (String) -> Unit, value: @Composable (String, String) -> Unit) {
    val model: UpdateModel = viewModel()
    val context = LocalContext.current
    val release by Updater.release.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.check() }
    heading(stringResource(R.string.update))
    value(stringResource(R.string.installed_version), Updater.installedName(context))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2),
        verticalArrangement = Arrangement.spacedBy(Dimens.space2),
    ) {
        val offered = Updater.offered(Updater.installedCode(context), release)
        if (offered != null) {
            Offer(model, offered)
        } else {
            val status = when {
                model.checking -> R.string.update_checking
                !model.checked -> null
                release == null -> R.string.update_no_apk
                else -> R.string.update_none
            }
            status?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium) }
            model.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = model::check, enabled = !model.checking, modifier = Modifier.heightIn(min = Dimens.tap)) {
                Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(20.dp))
                Text(stringResource(R.string.update_check), Modifier.padding(start = Dimens.space2))
            }
        }
    }
    Dialogs(model)
}

/** Shown instead of the app while it is older than the server's minimum. */
@Composable
fun UpdateRequiredScreen(r: AppRelease) {
    val model: UpdateModel = viewModel()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Like the pairing screen: at most 480dp wide, centred (landscape, tablets).
        Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(Dimens.space5),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Dimens.space4),
            ) {
                Icon(painterResource(R.drawable.ic_cloud), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.update_required_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(stringResource(R.string.update_required_text, r.versionName), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) { Offer(model, r, title = false) }
            }
        }
    }
    Dialogs(model)
}

/** Version and size, the release notes, «دانلود و نصب», and why the last try failed. */
@Composable
private fun Offer(model: UpdateModel, r: AppRelease, title: Boolean = true) {
    val context = LocalContext.current
    if (title) Text(stringResource(R.string.update_available, r.versionName, sizeText(r.size)), style = MaterialTheme.typography.bodyLarge)
    else Text(sizeText(r.size), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    val notes = Updater.notes(r, AppSettings.language(context))
    if (notes.isNotEmpty()) {
        Text(stringResource(R.string.release_notes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Notes may be in the other language: their own direction.
        Text(notes, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
    }
    Button(
        onClick = { model.install(r) }, enabled = model.transfer == null,
        modifier = Modifier.fillMaxWidth().heightIn(min = Dimens.tap), shape = RoundedCornerShape(Dimens.radius),
    ) {
        Icon(painterResource(R.drawable.ic_download), null, Modifier.size(20.dp))
        Text(stringResource(R.string.update_install), Modifier.padding(start = Dimens.space2))
    }
    model.message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
}

/** The download progress (cancel keeps what came, for next time) and the install-permission explanation. */
@Composable
private fun Dialogs(model: UpdateModel) {
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        model.resumed()
        onPauseOrDispose {}
    }
    model.transfer?.let { TransferDialog(it, model::cancel) }
    if (model.askPermission) {
        AlertDialog(
            onDismissRequest = { model.askPermission = false },
            shape = RoundedCornerShape(Dimens.radiusLg),
            title = { Text(stringResource(R.string.update_permission_title)) },
            text = { Text(stringResource(R.string.update_permission_text)) },
            confirmButton = {
                TextButton(onClick = {
                    model.askPermission = false
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                }) { Text(stringResource(R.string.nav_settings)) }
            },
            dismissButton = { TextButton(onClick = { model.askPermission = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
