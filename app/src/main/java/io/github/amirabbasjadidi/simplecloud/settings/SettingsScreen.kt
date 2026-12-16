package io.github.amirabbasjadidi.simplecloud.settings

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import io.github.amirabbasjadidi.simplecloud.api.Usage
import io.github.amirabbasjadidi.simplecloud.files.sizeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import io.github.amirabbasjadidi.simplecloud.backup.BackupSettings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDirection
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.update.UpdateSection
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * This app's settings. The admin app passes no [onOpenBackup] (no backup, no storage figures: its token
 * can't read them) and puts its own rows in [extra] instead.
 */
@Composable
fun SettingsScreen(bottomBar: @Composable () -> Unit, onOpenBackup: (() -> Unit)? = null, extra: @Composable () -> Unit = {}) {
    val activity = LocalActivity.current ?: return
    val language = AppSettings.language(activity)
    val theme = AppSettings.theme(activity)
    val session by Account.session.collectAsStateWithLifecycle()
    var confirmSignOut by rememberSaveable { mutableStateOf(false) } // survives rotation / theme change
    var signingOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    TabScreen(stringResource(R.string.nav_settings), bottomBar) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            session?.let { s ->
                Value(stringResource(R.string.server), s.server.removeSuffix("/"), ltr = true)
                Value(stringResource(R.string.username), s.username, ltr = true)
                if (onOpenBackup != null) StorageUsage()
                TextButton(
                    onClick = { confirmSignOut = true },
                    modifier = Modifier.padding(horizontal = Dimens.space2).heightIn(min = Dimens.tap),
                    shape = RoundedCornerShape(Dimens.radius),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.disconnect)) }
                HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            }
            // Automatic backup: its own screen.
            if (onOpenBackup != null) {
                LinkRow(R.drawable.ic_cloud, stringResource(R.string.backup),
                    stringResource(if (BackupSettings.enabled(activity)) R.string.backup_on else R.string.backup_off), onOpenBackup)
                HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            }
            extra()
            if (session != null) {
                UpdateSection(heading = { Heading(it) }, value = { label, v -> Value(label, v, ltr = true) })
                HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            }
            Heading(stringResource(R.string.appearance))
            Column(Modifier.selectableGroup()) {
                ChoiceRow(stringResource(R.string.theme_system), theme == AppSettings.Theme.SYSTEM) { AppSettings.setTheme(activity, AppSettings.Theme.SYSTEM) }
                ChoiceRow(stringResource(R.string.theme_dark), theme == AppSettings.Theme.DARK) { AppSettings.setTheme(activity, AppSettings.Theme.DARK) }
                ChoiceRow(stringResource(R.string.theme_light), theme == AppSettings.Theme.LIGHT) { AppSettings.setTheme(activity, AppSettings.Theme.LIGHT) }
            }
            HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            Heading(stringResource(R.string.language))
            Column(Modifier.selectableGroup()) {
                // Each language is named in itself (as on the web), so it's readable whatever the current UI language.
                ChoiceRow("فارسی", language == AppSettings.PERSIAN, "fa") { AppSettings.setLanguage(activity, AppSettings.PERSIAN) }
                ChoiceRow("English", language == AppSettings.ENGLISH, "en") { AppSettings.setLanguage(activity, AppSettings.ENGLISH) }
            }
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { if (!signingOut) confirmSignOut = false },
            shape = RoundedCornerShape(Dimens.radiusLg), // the web's .dialog
            title = { Text(stringResource(R.string.disconnect_title)) },
            text = { Text(stringResource(R.string.disconnect_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        signingOut = true
                        // On success the session is gone and the app shows the pairing screen.
                        scope.launch { Account.signOut(activity.applicationContext); signingOut = false; confirmSignOut = false }
                    },
                    enabled = !signingOut,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    if (signingOut) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
                        Spacer(Modifier.width(Dimens.space2))
                    }
                    Text(stringResource(R.string.disconnect))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }, enabled = !signingOut) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** A row that opens another screen: icon, title, one line of status, chevron. */
@Composable
fun LinkRow(icon: Int, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap)
            .clickable(onClickLabel = stringResource(R.string.open), onClick = onClick)
            .padding(horizontal = Dimens.space4, vertical = Dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = Dimens.space3)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Heading(text: String) = Text(
    text,
    Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

/** A read-only setting: label above value, read as one item. Server and username are typed left-to-right. */
@Composable
private fun Value(label: String, value: String, ltr: Boolean = false) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics(mergeDescendants = true) {},
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge.let { if (ltr) it.copy(textDirection = TextDirection.Ltr) else it })
    }
}

/** One option of a radio group; the whole 48dp row is the control. [language] tags text written in another language. */
@Composable
private fun ChoiceRow(text: String, selected: Boolean, language: String? = null, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.tap)
            .selectable(selected, role = Role.RadioButton, onClick = { if (!selected) onSelect() })
            .padding(horizontal = Dimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text,
            Modifier.padding(start = Dimens.space3),
            style = MaterialTheme.typography.bodyLarge.let {
                if (language == null) it else it.copy(localeList = LocaleList(language), textDirection = TextDirection.Content)
            },
        )
    }
}

/**
 * The web's sidebar usage box: a bar when there is a quota (danger from 90 %), then «x از y
 * استفاده‌شده (n٪)» or «x استفاده‌شده · بدون سهمیه». Used counts unfinished uploads too, like the web.
 * Informational: nothing is shown if it can't be loaded.
 */
@Composable
private fun StorageUsage() {
    val context = LocalContext.current
    val usage by produceState<Usage?>(null) {
        value = runCatching { withContext(Dispatchers.IO) { Account.call(context) { it.usage() } } }.getOrNull()
    }
    val u = usage ?: return
    val used = u.used + u.reserved
    val locale = LocalConfiguration.current.locales[0]
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(Dimens.space1)) {
        Text(stringResource(R.string.storage_used), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val quota = u.quota
        if (quota != null && quota > 0) {
            val fraction = (used.toFloat() / quota).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                color = if (fraction >= 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            val percent = NumberFormat.getPercentInstance(locale).format(Math.round(fraction * 100) / 100.0)
            Text(stringResource(R.string.usage_of, sizeText(used), sizeText(quota), percent), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(R.string.usage_no_quota, sizeText(used)), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
