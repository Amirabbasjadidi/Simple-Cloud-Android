package io.github.amirabbasjadidi.simplecloud.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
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
import io.github.amirabbasjadidi.simplecloud.AppLanguage
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.auth.Account
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(bottomBar: @Composable () -> Unit) {
    val activity = LocalActivity.current ?: return
    val current = AppLanguage.get(activity)
    val session by Account.session.collectAsStateWithLifecycle()
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) } // survives rotation / theme change
    TabScreen(stringResource(R.string.nav_settings), bottomBar) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
            session?.let { s ->
                Value(stringResource(R.string.server), s.server.removeSuffix("/"), ltr = true)
                Value(stringResource(R.string.username), s.username, ltr = true)
                TextButton(
                    onClick = { confirmDisconnect = true },
                    modifier = Modifier.padding(horizontal = Dimens.space2).heightIn(min = Dimens.tap),
                    shape = RoundedCornerShape(Dimens.radius),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.disconnect)) }
                HorizontalDivider(Modifier.padding(vertical = Dimens.space2))
            }
            Text(
                stringResource(R.string.language),
                Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Column(Modifier.selectableGroup()) {
                // Each language is named in itself (as on the web), so it's readable whatever the current UI language.
                LanguageRow("فارسی", "fa", AppLanguage.PERSIAN == current) { AppLanguage.set(activity, AppLanguage.PERSIAN) }
                LanguageRow("English", "en", AppLanguage.ENGLISH == current) { AppLanguage.set(activity, AppLanguage.ENGLISH) }
            }
        }
    }
    if (confirmDisconnect) {
        AlertDialog(
            onDismissRequest = { confirmDisconnect = false },
            shape = RoundedCornerShape(Dimens.radiusLg), // the web's .dialog
            title = { Text(stringResource(R.string.disconnect_title)) },
            text = { Text(stringResource(R.string.disconnect_text)) },
            confirmButton = {
                TextButton(
                    onClick = { confirmDisconnect = false; Account.clear(activity) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.disconnect)) }
            },
            dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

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

@Composable
private fun LanguageRow(name: String, tag: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.tap)
            .selectable(selected, role = Role.RadioButton, onClick = { if (!selected) onSelect() })
            .padding(horizontal = Dimens.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null) // the whole row is the control
        Text(
            name,
            Modifier.padding(start = Dimens.space3),
            style = MaterialTheme.typography.bodyLarge.copy(localeList = LocaleList(tag), textDirection = TextDirection.Content),
        )
    }
}
