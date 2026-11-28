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

@Composable
fun SettingsScreen(bottomBar: @Composable () -> Unit) {
    val activity = LocalActivity.current ?: return
    val current = AppLanguage.get(activity)
    TabScreen(stringResource(R.string.nav_settings), bottomBar) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = Dimens.space2)) {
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
