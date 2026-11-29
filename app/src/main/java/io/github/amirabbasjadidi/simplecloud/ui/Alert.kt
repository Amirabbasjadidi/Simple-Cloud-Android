package io.github.amirabbasjadidi.simplecloud.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

/** The web's `.alert-error`: danger-soft box with an icon. Announced by TalkBack when it appears. */
@Composable
fun ErrorAlert(text: String, modifier: Modifier = Modifier) {
    val colors = SimpleCloudTheme.colors
    Alert(text, R.drawable.ic_alert, colors.dangerSoft, colors.onDangerSoft, modifier)
}

/** The web's `.alert-info`: primary-soft box, for explanations that are not errors. */
@Composable
fun InfoAlert(text: String, modifier: Modifier = Modifier) {
    val colors = SimpleCloudTheme.colors
    Alert(text, R.drawable.ic_info, colors.primarySoft, colors.onPrimarySoft, modifier)
}

@Composable
private fun Alert(text: String, icon: Int, background: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .background(background, RoundedCornerShape(Dimens.radius))
            .padding(horizontal = Dimens.space4, vertical = Dimens.space3)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(Dimens.space3),
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = content)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = content)
    }
}
