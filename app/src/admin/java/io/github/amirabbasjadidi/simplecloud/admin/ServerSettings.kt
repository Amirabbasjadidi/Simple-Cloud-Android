package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.RadioRow
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class ServerSettingsModel(app: Application) : AdminModel(app) {
    var settings by mutableStateOf<ServerSettings?>(null)
        private set
    // The form, as typed (empty = no limit).
    var limitMb by mutableStateOf("")
    var timeoutMinutes by mutableStateOf("")
    var streamHours by mutableStateOf("")

    fun load() = request { api ->
        val s = io { api.serverSettings() }
        settings = s
        limitMb = s.fetchLimitMb?.toString().orEmpty()
        timeoutMinutes = s.fetchTimeoutMinutes?.toString().orEmpty()
        streamHours = s.streamHours.toString()
    }

    /** The server checks the numbers and answers with the reason when one is wrong. */
    fun save(change: JsonObject) = request { api ->
        io { api.saveServerSettings(change) }
        message = t("Settings saved.")
        settings = io { api.serverSettings() }
    }
}

/** The web admin page's settings: URL download limits, play-link lifetime, network drive default. */
@Composable
fun ServerSettingsScreen(onBack: () -> Unit) {
    val model: ServerSettingsModel = viewModel()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { if (model.settings == null) model.load() }
    MessageEffect(model, host)
    SubScreen(stringResource(R.string.admin_server_settings), onBack, host) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val s = model.settings ?: return@Column
            SectionTitle(t("URL download limit"))
            Form {
                NumberField(model.limitMb, { model.limitMb = it }, t("Size limit per download (MB)"), t("No limit"))
                NumberField(model.timeoutMinutes, { model.timeoutMinutes = it }, t("Time limit per download (minutes)"), t("No limit"))
                Hint(t("Empty = no limit (for size, only each user's free space counts). Users ticked “No limit” in the list above are exempt from both limits."))
                AppButton(onClick = {
                    model.save(buildJsonObject {
                        put("fetch_limit_mb", digits(model.limitMb).ifEmpty { null })
                        put("fetch_timeout_minutes", digits(model.timeoutMinutes).ifEmpty { null })
                    })
                }, primary = true, enabled = !model.busy) { Text(t("Save")) }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            SectionTitle(t("Play in another app"))
            Form {
                NumberField(model.streamHours, { model.streamHours = it }, t("Link lifetime (hours)"), null)
                Hint(t("How long a link for VLC, MX Player or another app keeps working: 1 to 720 hours (30 days). Shortening it also cuts links already handed out."))
                AppButton(onClick = { model.save(buildJsonObject { put("stream_hours", digits(model.streamHours)) }) },
                    primary = true, enabled = !model.busy) { Text(t("Save")) }
            }
            if (s.driveAvailable) {
                HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
                SectionTitle(t("Who gets the network drive"))
                Form {
                    Hint(t("Users map their space as a Windows network drive, signing in with a drive password they set on their Settings page."))
                    Column(Modifier.selectableGroup()) {
                        listOf("all" to t("Everyone, unless I turn it off for them"), "manual" to t("Only users I turn it on for")).forEach { (value, label) ->
                            RadioRow(label, s.driveDefault == value) {
                                if (s.driveDefault != value && !model.busy) model.save(buildJsonObject { put("drive_default", value) })
                            }
                        }
                    }
                    Hint(t("Turn it on or off for one user in the “Network drive” column above; that choice wins over this default."))
                }
            }
        }
    }
}

@Composable
private fun Form(content: @Composable () -> Unit) =
    Column(Modifier.padding(horizontal = Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) { content() }

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, placeholder: String?) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
    placeholder = placeholder?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(Dimens.radius),
)

/** Persian / Arabic digits as Latin ones, so the server reads the number; anything else stays for it to refuse. */
fun digits(text: String): String = text.trim().map { if (it.isDigit()) Character.forDigit(Character.digit(it, 10), 10) else it }.joinToString("")
