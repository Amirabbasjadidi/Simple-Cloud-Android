package io.github.amirabbasjadidi.simplecloud.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

/**
 * The web's buttons (app.css `.btn`): 8dp corners instead of Material's pill, at least 48dp tall.
 * [primary] = `.btn-primary` (primary fill); otherwise `.btn` (surface, fg text, borderStrong outline).
 */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Dimens.radius)
    val m = modifier.heightIn(min = Dimens.tap)
    if (primary) {
        Button(onClick, m, enabled, shape = shape, content = content)
    } else {
        val colors = SimpleCloudTheme.colors
        OutlinedButton(
            onClick, m, enabled, shape = shape,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surface, contentColor = colors.fg),
            border = BorderStroke(1.dp, colors.borderStrong),
            content = content,
        )
    }
}
