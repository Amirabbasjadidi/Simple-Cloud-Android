package io.github.amirabbasjadidi.simplecloud.files

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen

// Placeholder until the file browser PR.
@Composable
fun FilesScreen(bottomBar: @Composable () -> Unit) {
    TabScreen(stringResource(R.string.my_files), bottomBar) { padding ->
        EmptyState(R.drawable.ic_folder, stringResource(R.string.no_files_yet), padding)
    }
}
