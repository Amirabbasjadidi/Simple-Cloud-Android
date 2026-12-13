package io.github.amirabbasjadidi.simplecloud.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.WhiteSystemBarIcons
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import okhttp3.HttpUrl.Companion.toHttpUrl

internal val Scrim = Color.Black.copy(alpha = 0.7f) // also the play badge on video tiles

/**
 * Full-screen image (the file's preview_url, with the device token): pinch to zoom, drag to pan,
 * double tap to zoom in/out. Dark in both themes like any photo viewer.
 */
@Composable
fun ImageViewer(name: String, previewUrl: String, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    WhiteSystemBarIcons()
    val context = LocalContext.current
    val request = remember(previewUrl) { serverImage(context, previewUrl) } ?: return
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = request,
            contentDescription = name,
            contentScale = ContentScale.Fit,
            onLoading = { loading = true },
            onSuccess = { loading = false },
            onError = { loading = false; failed = true },
            modifier = Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        offset = Offset.Zero
                    })
                }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        )
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        if (failed) {
            Text(stringResource(R.string.preview_failed), Modifier.align(Alignment.Center), color = Color.White,
                style = MaterialTheme.typography.bodyLarge)
        }
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(Dimens.space2)
                .background(Scrim, RoundedCornerShape(Dimens.radiusLg)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White) }
            Text(name, Modifier.weight(1f).padding(end = Dimens.space4), color = Color.White,
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A Coil request for an image on the paired server ([path] like `/files/18/preview`), with the token; null when not paired. */
fun serverImage(context: android.content.Context, path: String): ImageRequest? {
    val session = Account.session.value ?: return null
    return ImageRequest.Builder(context)
        .data(session.server.toHttpUrl().resolve(path).toString())
        .httpHeaders(NetworkHeaders.Builder().set("Authorization", "Bearer ${session.token}").build())
        .build()
}
