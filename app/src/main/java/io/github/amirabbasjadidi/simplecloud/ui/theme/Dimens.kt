package io.github.amirabbasjadidi.simplecloud.ui.theme

import androidx.compose.ui.unit.dp

/** Spacing and radii from app.css (`--space-*`, `--radius-*`); 1 CSS px = 1 dp. */
object Dimens {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 24.dp
    val space6 = 32.dp
    val space7 = 48.dp

    val radiusSm = 6.dp
    val radius = 8.dp
    val radiusLg = 12.dp

    /** Minimum touch target. The web uses 44px (`--tap`); Android's minimum is 48dp (design/android.md). */
    val tap = 48.dp
}
