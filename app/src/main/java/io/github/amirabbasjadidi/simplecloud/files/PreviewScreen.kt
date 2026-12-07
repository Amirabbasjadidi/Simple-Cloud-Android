package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.upload.DownloadWorker
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.Closeable
import java.io.File

private const val TEXT_LIMIT = 256 * 1024 // the web's preview.js

/** One PDF open for preview; pages are drawn one at a time (PdfRenderer is not thread-safe). */
class PdfDoc(file: File) : Closeable {
    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(fd)
    private val lock = Mutex()
    private var closed = false
    val pageCount = renderer.pageCount
    /** Page 1's height / width: the placeholder size of every page until it is drawn (like the web). */
    val firstRatio: Float = renderer.openPage(0).use { it.height.toFloat() / it.width }

    suspend fun render(index: Int, width: Int): Bitmap? = lock.withLock {
        if (closed) return null
        withContext(Dispatchers.IO) {
            renderer.openPage(index).use { page ->
                createBitmap(width, width * page.height / page.width).also {
                    it.eraseColor(AndroidColor.WHITE) // PDFs assume white paper
                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    override fun close() = runBlocking { // waits for a page being drawn
        lock.withLock { closed = true; renderer.close(); fd.close() }
    }
}

@OptIn(UnstableApi::class)
class PreviewModel(app: Application, val file: FileItem) : AndroidViewModel(app) {
    var text by mutableStateOf<String?>(null)
        private set
    var pdf by mutableStateOf<PdfDoc?>(null)
        private set
    /** Downloading the PDF before it can be shown: 0..1. */
    var loading by mutableStateOf<Float?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var event by mutableStateOf<FolderModel.Event?>(null)
    private val transfers = Transfers(app, viewModelScope) { event = FolderModel.Event.Message(it) }
    val transfer get() = transfers.transfer

    /** Video and audio stream from preview_url with Range, sending the token; nothing plays until the user taps play. */
    val player: ExoPlayer? = if (file.previewKind == "video" || file.previewKind == "audio") {
        Account.session.value?.let { session ->
            val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(mapOf("Authorization" to "Bearer ${session.token}"))
            ExoPlayer.Builder(app).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
                addListener(object : Player.Listener {
                    override fun onPlayerError(e: PlaybackException) {
                        error = app.getString(R.string.preview_failed)
                    }
                })
                setMediaItem(MediaItem.fromUri(session.server.toHttpUrl().resolve(file.previewUrl).toString()))
                prepare()
            }
        }
    } else null

    init {
        when (file.previewKind) {
            "text" -> viewModelScope.launch { loadText() }
            "pdf" -> viewModelScope.launch { loadPdf() }
        }
    }

    /** The first 256 KB, like the web; the rest needs a download. */
    private suspend fun loadText() {
        text = try {
            withContext(Dispatchers.IO) {
                Account.call(getApplication()) { it.download(file.previewUrl) }.use { response ->
                    val input = response.body.byteStream()
                    val bytes = ByteArray(TEXT_LIMIT)
                    var n = 0
                    while (n < TEXT_LIMIT) { val r = input.read(bytes, n, TEXT_LIMIT - n); if (r < 0) break; n += r }
                    String(bytes, 0, n, Charsets.UTF_8) // a character cut at the limit shows as �, like the web
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = getApplication<Application>().getString(R.string.preview_failed) + ": " +
                errorText(getApplication(), e, R.string.preview_failed)
            null
        }
    }

    /** Downloaded to the same cache copy "open" uses, then drawn on the phone (no other app needed). */
    private suspend fun loadPdf() {
        loading = 0f
        try {
            val local = Downloads.toCache(getApplication(), file) { loading = it }
            pdf = withContext(Dispatchers.IO) { PdfDoc(local) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = getApplication<Application>().getString(R.string.preview_failed) + ": " +
                errorText(getApplication(), e, R.string.preview_failed)
        } finally {
            loading = null
        }
    }

    fun open() = runTransfer { progress ->
        event = FolderModel.Event.Open(file, Downloads.toCache(getApplication(), file, progress))
    }

    /** In the background (Transfers), like saving from the list. */
    fun save(uri: Uri) = viewModelScope.launch {
        DownloadWorker.add(getApplication(), file.downloadUrl, file.name, file.size, uri)
        event = FolderModel.Event.Message(getApplication<Application>().getString(R.string.download_queued))
    }

    fun play() = viewModelScope.launch { event = playEvent(getApplication(), file) }

    fun cancelTransfer() = transfers.cancel()

    private fun runTransfer(work: suspend ((Float) -> Unit) -> Unit) = transfers.run(file.name, work = work)

    override fun onCleared() {
        player?.release()
        pdf?.close()
    }
}

/**
 * The web's preview dialog as a screen: video and audio (Media3, streamed), PDF (drawn on the phone),
 * text (first 256 KB). The top bar offers the download (save a copy) and opening it in another app.
 */
@OptIn(UnstableApi::class)
@Composable
fun PreviewScreen(file: FileItem, onBack: () -> Unit) {
    val context = LocalContext.current
    val model: PreviewModel = viewModel(key = "preview-${file.id}") { PreviewModel(context.applicationContext as Application, file) }
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var noPlayer by remember { mutableStateOf(false) }
    val saveLauncher = rememberLauncherForActivityResult(object : ActivityResultContracts.CreateDocument("*/*") {
        override fun createIntent(context: Context, input: String) = super.createIntent(context, input).setType(file.mimeType)
    }) { uri -> if (uri != null) model.save(uri) }
    val noApp = stringResource(R.string.no_app_for_file)
    LaunchedEffect(model.event) {
        when (val e = model.event) {
            is FolderModel.Event.Open -> if (!openWithOtherApp(context, e.file, e.local)) snackbar.showSnackbar(noApp)
            is FolderModel.Event.Play -> if (!playInOtherApp(context, e.file, e.url)) noPlayer = true
            is FolderModel.Event.Message -> snackbar.showSnackbar(e.text)
            else -> {}
        }
        model.event = null
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { model.player?.pause() } // no sound from a hidden app

    TabScreen(
        title = file.name,
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.close_preview)) } },
        actions = {
            IconButton(onClick = { saveLauncher.launch(file.name) }) { Icon(painterResource(R.drawable.ic_download), stringResource(R.string.download)) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_actions)) }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    if (file.streamable) DropdownMenuItem(
                        text = { Text(stringResource(R.string.play_in_other_app)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_play), null) },
                        onClick = { menu = false; model.play() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.open_with)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_share), null) },
                        onClick = { menu = false; model.open() },
                    )
                }
            }
        },
        snackbarHost = snackbar,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            model.error?.let { ErrorAlert(it, Modifier.padding(Dimens.space4)) }
            when (file.previewKind) {
                "video", "audio" -> model.player?.let { Media(it, video = file.previewKind == "video", file) }
                "pdf" -> {
                    model.loading?.let { p ->
                        Column(Modifier.fillMaxWidth().padding(Dimens.space4), verticalArrangement = Arrangement.spacedBy(Dimens.space2)) {
                            LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                            Text(stringResource(R.string.loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    model.pdf?.let { Pages(it, file.name) }
                }
                else -> TextPreview(model.text, truncated = file.size > TEXT_LIMIT, failed = model.error != null)
            }
        }
    }
    model.transfer?.let { TransferDialog(it, model::cancelTransfer) }
    if (noPlayer) NoPlayerDialog { noPlayer = false }
}

/** Media3's PlayerView: its own accessible controls. Video fills the width on black; audio keeps the controls shown. */
@OptIn(UnstableApi::class)
@Composable
private fun Media(player: ExoPlayer, video: Boolean, file: FileItem) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (!video) {
            Box(Modifier.size(160.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(Dimens.radiusLg)),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_audio), null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                if (file.thumb == "ready" || file.thumb == "missing") { // the server reads embedded covers; none = icon stays
                    val context = LocalContext.current
                    remember(file.thumbUrl) { serverImage(context, file.thumbUrl) }?.let {
                        AsyncImage(it, null, Modifier.matchParentSize().clip(RoundedCornerShape(Dimens.radiusLg)), contentScale = ContentScale.Crop)
                    }
                }
            }
        }
        AndroidView(
            factory = { PlayerView(it).apply {
                // Media controls and the timeline are not mirrored in RTL (Material's bidirectionality rules).
                layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
                this.player = player
                if (!video) { controllerShowTimeoutMs = 0; controllerHideOnTouch = false; showController() }
            } },
            modifier = (if (video) Modifier.fillMaxSize().background(Color.Black) else Modifier.fillMaxWidth().padding(Dimens.space4).height(240.dp).clip(RoundedCornerShape(Dimens.radiusLg))),
        )
    }
}

/** Every page as an image, drawn as it scrolls near (like the web's pdf.js frame); always left-to-right. */
@Composable
private fun Pages(doc: PdfDoc, name: String) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val width = with(LocalDensity.current) { (maxWidth - Dimens.space3 * 2).roundToPx() }
        LazyColumn(
            Modifier.fillMaxSize().semantics { contentDescription = name },
            contentPadding = PaddingValues(Dimens.space3),
            verticalArrangement = Arrangement.spacedBy(Dimens.space3),
        ) {
            items(doc.pageCount) { i ->
                val label = stringResource(R.string.page_of, i + 1, doc.pageCount)
                val bitmap by produceState<Bitmap?>(null, doc, i, width) { value = doc.render(i, width) }
                Box(Modifier.fillMaxWidth().aspectRatio(1 / doc.firstRatio).background(Color.White)
                    .semantics { contentDescription = label }) {
                    bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

/** The web's `pre.preview-text`: small monospace text on surface2, each line in its own direction. */
@Composable
private fun TextPreview(text: String?, truncated: Boolean, failed: Boolean) {
    if (text == null) {
        if (!failed) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val lines = remember(text) { text.lines() }
    LazyColumn(
        Modifier.fillMaxSize().padding(Dimens.space4).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(Dimens.radius)),
        contentPadding = PaddingValues(Dimens.space4),
    ) {
        items(lines) { line ->
            Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Content))
        }
        if (truncated) item {
            Text(stringResource(R.string.text_truncated), Modifier.padding(top = Dimens.space4).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}
