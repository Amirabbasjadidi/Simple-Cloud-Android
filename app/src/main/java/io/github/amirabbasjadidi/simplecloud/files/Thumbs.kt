package io.github.amirabbasjadidi.simplecloud.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Thumbnails for PDFs (page 1) and videos (a frame near the start), drawn on the phone once and stored
 * on the server (PUT /files/<id>/thumb), like the web's static/thumbs.js. A file that can't be drawn
 * gets an empty upload ("none"), so nobody tries again; a network failure just leaves it for next time.
 */
object Thumbs {
    private const val WIDTH = 320
    private const val MAX_PDF = 50L * 1024 * 1024 // bigger PDFs: not worth downloading whole for a thumbnail
    private const val MAX_BYTES = 300 * 1024 // the server's limit

    /** Files the listing says still need one. */
    fun needed(file: FileItem) = file.thumb == "missing" && (file.previewKind == "pdf" || file.previewKind == "video")

    /** Draws and stores [file]'s thumbnail; returns the new `thumb` value, or null when it should be tried later. */
    suspend fun make(context: Context, file: FileItem): String? = withContext(Dispatchers.IO) {
        if (file.previewKind == "pdf" && file.size > MAX_PDF) return@withContext null
        // Only the download can mean "offline, try next time"; PdfRenderer also throws IOException for a broken PDF.
        val local = if (file.previewKind == "pdf") {
            try {
                Downloads.toCache(context, file) {} // the same copy "open" reuses
            } catch (e: IOException) {
                return@withContext null
            }
        } else null
        val jpeg = try {
            val bitmap = if (local != null) pdfPage(local) else videoFrame(file)
            jpeg(bitmap).also { bitmap.recycle() }
        } catch (e: Exception) {
            ByteArray(0) // broken PDF, unsupported codec…: recorded as "no thumbnail", like the web
        }
        try {
            Account.call(context) { it.putThumb(file.id, jpeg) }
        } catch (e: IOException) {
            null
        }
    }

    private fun pdfPage(local: File): Bitmap {
        ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(0).use { page ->
                    val bitmap = createBitmap(WIDTH, WIDTH * page.height / page.width)
                    bitmap.eraseColor(Color.WHITE) // PDFs assume white paper
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bitmap
                }
            }
        }
    }

    /** Reads only what it needs over HTTP (Range), with the token, like the web's <video preload="metadata">. */
    private fun videoFrame(file: FileItem): Bitmap {
        val session = Account.session.value ?: throw IOException("not paired")
        val url = session.server.toHttpUrl().resolve(file.previewUrl).toString()
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(url, mapOf("Authorization" to "Bearer ${session.token}"))
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val atMs = minOf(1000, durationMs / 10) // the web: min(1 s, duration / 10)
            val frame = retriever.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IllegalStateException("no frame")
            return frame.scale(WIDTH, maxOf(1, WIDTH * frame.height / frame.width))
                .also { if (it !== frame) frame.recycle() }
        } catch (e: RuntimeException) {
            // MediaMetadataRetriever reports network and codec problems alike; treat as "can't draw".
            throw IllegalStateException(e)
        } finally {
            retriever.release()
        }
    }

    /** JPEG at the web's quality (0.75), lowered if it would pass the server's 300 KB limit. */
    private fun jpeg(bitmap: Bitmap): ByteArray {
        var quality = 75
        while (true) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= MAX_BYTES || quality <= 30) return out.toByteArray()
            quality -= 15
        }
    }
}
