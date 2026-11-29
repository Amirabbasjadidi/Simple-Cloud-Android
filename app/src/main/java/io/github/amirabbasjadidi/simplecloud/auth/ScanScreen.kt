package io.github.amirabbasjadidi.simplecloud.auth

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import zxingcpp.BarcodeReader
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

// A camera screen is dark whatever the theme; text sits on a solid scrim so it stays readable over
// any picture (white on 70 % black over pure white is 8.6:1).
private val Scrim = Color.Black.copy(alpha = 0.7f)

/**
 * Full-screen QR scanner: CameraX preview, every frame decoded by zxing-cpp. ZXing's Java decoder
 * could not read the website's QR code from a monitor (uneven module sizes after the browser scales
 * the image), zxing-cpp and phone camera apps can. Calls [onResult] once with the QR text.
 */
@Composable
fun ScanScreen(onResult: (String) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var denied by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        denied = !it
    }
    LaunchedEffect(Unit) { if (!granted) request.launch(Manifest.permission.CAMERA) }
    LifecycleResumeEffect(Unit) { // back from the app's system settings
        granted = hasCamera()
        onPauseOrDispose {}
    }
    LightStatusBarIcons()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraPreview(onResult)
            Viewfinder()
        } else if (denied) {
            CameraDenied(Modifier.align(Alignment.Center))
        }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            IconButton(onClick = onClose, modifier = Modifier.padding(Dimens.space2).size(Dimens.tap).background(Scrim, RoundedCornerShape(50))) {
                Icon(painterResource(R.drawable.ic_x), stringResource(R.string.close), tint = Color.White)
            }
            if (granted) {
                Text(
                    stringResource(R.string.scan_prompt),
                    Modifier.align(Alignment.BottomCenter).padding(Dimens.space4)
                        .background(Scrim, RoundedCornerShape(Dimens.radius))
                        .padding(horizontal = Dimens.space4, vertical = Dimens.space3),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CameraPreview(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnResult by rememberUpdatedState(onResult)
    val controller = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS) // the preview is always on
            // Enough pixels for a QR code across the room, small enough to decode every frame.
            imageAnalysisResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                .build()
        }
    }
    DisposableEffect(lifecycleOwner) {
        val reader = BarcodeReader(BarcodeReader.Options(
            formats = setOf(BarcodeReader.Format.QR_CODE),
            tryHarder = true,
            tryDownscale = true, // a big, slightly uneven code reads better scaled down
        ))
        val executor = Executors.newSingleThreadExecutor()
        val found = AtomicBoolean(false)
        controller.setImageAnalysisAnalyzer(executor) { image ->
            val text = image.use { runCatching { reader.read(it) }.getOrNull()?.firstNotNullOfOrNull { r -> r.text } }
            if (text != null && found.compareAndSet(false, true)) {
                ContextCompat.getMainExecutor(context).execute { latestOnResult(text) }
            }
        }
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.unbind()
            controller.clearImageAnalysisAnalyzer()
            executor.shutdown()
        }
    }
    AndroidView(
        factory = { PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER } },
        modifier = Modifier.fillMaxSize(),
    )
}

/** A square frame in the middle: where to hold the code (decoding uses the whole picture anyway). */
@Composable
private fun Viewfinder() {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(minOf(maxWidth, maxHeight) * 0.65f).border(3.dp, Color.White, RoundedCornerShape(Dimens.radiusLg)))
    }
}

@Composable
private fun CameraDenied(modifier: Modifier) {
    val activity = LocalActivity.current
    Column(
        modifier.widthIn(max = 480.dp).fillMaxWidth().padding(Dimens.space5),
        verticalArrangement = Arrangement.spacedBy(Dimens.space4),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.camera_needed), color = Color.White, style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center)
        AppButton(
            primary = true,
            onClick = {
                activity?.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
            },
        ) { Text(stringResource(R.string.open_app_settings)) }
    }
}

/** White status-bar icons over the camera in the light theme too; restored when the scanner closes. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    val activity = LocalActivity.current ?: return
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(activity.window, view)
        val before = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = false
        onDispose { bars.isAppearanceLightStatusBars = before }
    }
}
