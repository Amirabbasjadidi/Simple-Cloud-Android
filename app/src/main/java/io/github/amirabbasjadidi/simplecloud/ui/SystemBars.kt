package io.github.amirabbasjadidi.simplecloud.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** White system-bar icons over a dark full-screen view (camera, image), in the light theme too; restored on leave. */
@Composable
fun WhiteSystemBarIcons() {
    val view = LocalView.current
    val activity = LocalActivity.current ?: return
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}
