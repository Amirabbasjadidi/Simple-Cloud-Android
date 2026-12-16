package io.github.amirabbasjadidi.simplecloud.auth

import android.app.Application
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.intl.LocaleList
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.BuildConfig
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.api.ServerText
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class Field { Server, Code, Other }
internal data class Problem(val field: Field, val text: String)

/** Survives rotation and theme changes, so a pairing request in flight is never cancelled (the code is single-use). */
internal class PairModel(app: Application) : AndroidViewModel(app) {
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<Problem?>(null)

    fun submit(server: String, code: String) {
        if (busy) return
        busy = true
        problem = null
        viewModelScope.launch {
            problem = pair(getApplication(), server, code) // on success the session switches the app to the main screens
            busy = false
        }
    }
}

/** Pairing (docs/api.md §1): scan the website's QR code, or type the server address and code. No password. */
@Composable
fun PairScreen() {
    val model: PairModel = viewModel()
    var server by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    val busy = model.busy
    val problem = model.problem
    val signedOut by Account.signedOutByServer.collectAsStateWithLifecycle()

    fun submit() = model.submit(server, code)

    var scanning by rememberSaveable { mutableStateOf(false) }
    val notPairingQr = stringResource(R.string.error_not_pairing_qr)
    val otherAppsQr = stringResource(wrongAppText())
    if (scanning) {
        ScanScreen(
            onResult = { text ->
                scanning = false
                val link = Pairing.parseLink(text)
                if (link == null) {
                    model.problem = Problem(Field.Other, notPairingQr)
                } else if (link.admin != BuildConfig.ADMIN) { // the other app's QR: don't spend a request on it
                    model.problem = Problem(Field.Other, otherAppsQr)
                } else {
                    server = link.server
                    code = link.code
                    submit()
                }
            },
            onClose = { scanning = false },
        )
        return
    }

    Scaffold { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space5),
                verticalArrangement = Arrangement.spacedBy(Dimens.space4),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_cloud), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.weight(1f))
                    LanguageSwitch()
                }
                Text(stringResource(R.string.pair_title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.pair_intro), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (signedOut) ErrorAlert(stringResource(R.string.device_signed_out))

                AppButton(
                    primary = true,
                    onClick = { scanning = true },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painterResource(R.drawable.ic_qr), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(Dimens.space2))
                    Text(stringResource(R.string.scan_qr))
                }

                Text(stringResource(R.string.pair_manual), Modifier.padding(top = Dimens.space2),
                    style = MaterialTheme.typography.bodyLarge)
                AddressField(
                    value = server,
                    onChange = { server = it; if (problem?.field == Field.Server) model.problem = null },
                    label = stringResource(R.string.server),
                    placeholder = "http://cloud.lan",
                    error = problem?.takeIf { it.field == Field.Server }?.text,
                    enabled = !busy,
                    keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                )
                AddressField(
                    value = code,
                    onChange = { code = it; if (problem?.field == Field.Code) model.problem = null },
                    label = stringResource(R.string.code),
                    placeholder = "ABCDE-FGHJK",
                    error = problem?.takeIf { it.field == Field.Code }?.text,
                    enabled = !busy,
                    keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go),
                    onGo = ::submit,
                )
                problem?.takeIf { it.field == Field.Other }?.let { ErrorAlert(it.text) }
                AppButton(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                        Spacer(Modifier.width(Dimens.space2))
                        Text(stringResource(R.string.connecting))
                    } else {
                        Text(stringResource(R.string.connect))
                    }
                }
            }
        }
    }
}

/**
 * The website's language link (base.html): a ghost button with the language icon and the other
 * language named in itself, so it can be found whatever the current language.
 */
@Composable
private fun LanguageSwitch() {
    val activity = LocalActivity.current ?: return
    val persian = AppSettings.language(activity) == AppSettings.PERSIAN
    val (other, tag) = if (persian) "English" to AppSettings.ENGLISH else "فارسی" to AppSettings.PERSIAN
    TextButton(
        onClick = { AppSettings.setLanguage(activity, tag) },
        modifier = Modifier.heightIn(min = Dimens.tap),
        shape = RoundedCornerShape(Dimens.radius),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Icon(painterResource(R.drawable.ic_language), null, Modifier.size(20.dp))
        Spacer(Modifier.width(Dimens.space2))
        Text(other, style = MaterialTheme.typography.labelLarge.copy(localeList = LocaleList(tag)))
    }
}

/** A labelled single-line field for Latin text (address, code): typed left-to-right even in the Persian UI. */
@Composable
private fun AddressField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    error: String?,
    enabled: Boolean,
    keyboard: KeyboardOptions,
    onGo: () -> Unit = {},
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        shape = RoundedCornerShape(Dimens.radius), // the web's inputs (app.css)
        label = { Text(label) },
        placeholder = { Text(placeholder, style = TextStyle(textDirection = TextDirection.Ltr)) },
        supportingText = error?.let { { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) } },
        isError = error != null,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr),
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions(onGo = { onGo() }),
    )
}

/** Checks the address, pairs, and saves the session. Returns what went wrong, or null when paired. */
private suspend fun pair(context: Context, serverInput: String, codeInput: String): Problem? = withContext(Dispatchers.IO) {
    val url = Pairing.serverUrl(serverInput)
        ?: return@withContext Problem(Field.Server, context.getString(R.string.error_server_address))
    val code = Pairing.normalizeCode(codeInput)
    if (code.length != Pairing.CODE_LENGTH) return@withContext Problem(Field.Code, context.getString(R.string.error_code_length))

    val api = ApiClient(url)
    try {
        val version = api.version()
        if (version.name != "Simple Cloud") return@withContext Problem(Field.Server, context.getString(R.string.error_not_simple_cloud))
        if (version.api != 1) return@withContext Problem(Field.Server, context.getString(R.string.error_api_version))
    } catch (_: IOException) {
        return@withContext Problem(Field.Server, context.getString(R.string.error_unreachable))
    } catch (_: Exception) { // an error page or something that isn't Simple Cloud's JSON
        return@withContext Problem(Field.Server, context.getString(R.string.error_not_simple_cloud))
    }

    try {
        val appVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        val pairing = api.pair(code, Build.MODEL, appVersion, admin = BuildConfig.ADMIN)
        Account.save(context, Session(url.toString(), pairing.token, pairing.user.username))
        null
    } catch (e: ApiException) {
        if (e.wrongApp) return@withContext Problem(Field.Other, context.getString(wrongAppText()))
        val text = ServerText.translate(url, e.message.orEmpty(), AppSettings.language(context))
        Problem(if (e.status == 400) Field.Code else Field.Other, text)
    } catch (_: IOException) {
        Problem(Field.Other, context.getString(R.string.network_error))
    }
}

/** A code made for the other app (normal vs admin): it stays valid there, so say where it belongs. */
private fun wrongAppText() = if (BuildConfig.ADMIN) R.string.error_code_for_user_app else R.string.error_code_for_admin_app
