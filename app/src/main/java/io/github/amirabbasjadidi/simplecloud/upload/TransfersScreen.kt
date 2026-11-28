package io.github.amirabbasjadidi.simplecloud.upload

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen

// Placeholder until the uploads PR.
@Composable
fun TransfersScreen(bottomBar: @Composable () -> Unit) {
    TabScreen(stringResource(R.string.nav_transfers), bottomBar) { padding ->
        EmptyState(R.drawable.ic_upload, stringResource(R.string.no_transfers), padding)
    }
}
