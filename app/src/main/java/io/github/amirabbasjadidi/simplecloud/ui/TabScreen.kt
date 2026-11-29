package io.github.amirabbasjadidi.simplecloud.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.auth.Account
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens

/**
 * A top-level tab: title bar, optional bottom bar, content padded clear of both and of the system bars.
 * While the server says the account is disabled, a notice sits under the title on every tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabScreen(
    title: String,
    bottomBar: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val disabled by Account.disabled.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = navigationIcon,
                    actions = actions,
                )
                if (disabled) {
                    ErrorAlert(stringResource(R.string.account_disabled),
                        Modifier.padding(horizontal = Dimens.space4).padding(bottom = Dimens.space2))
                }
            }
        },
        bottomBar = bottomBar,
        snackbarHost = { snackbarHost?.let { SnackbarHost(it) } },
        content = content,
    )
}

/** Centered icon + message, like the web's empty listing. The icon is decorative: the text says it all. */
@Composable
fun EmptyState(@DrawableRes icon: Int, text: String, padding: PaddingValues, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(Dimens.space4),
        verticalArrangement = Arrangement.spacedBy(Dimens.space3, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
        action?.invoke() // the web's empty states offer the next step (e.g. "Upload files")
    }
}
