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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens

/** A top-level tab: title bar, optional bottom bar, content padded clear of both and of the system bars. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabScreen(title: String, bottomBar: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title, Modifier.semantics { heading() }) }) },
        bottomBar = bottomBar,
        content = content,
    )
}

/** Centered icon + message, like the web's empty listing. The icon is decorative: the text says it all. */
@Composable
fun EmptyState(@DrawableRes icon: Int, text: String, padding: PaddingValues) {
    Column(
        Modifier.fillMaxSize().padding(padding).padding(Dimens.space4),
        verticalArrangement = Arrangement.spacedBy(Dimens.space3, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
    }
}
