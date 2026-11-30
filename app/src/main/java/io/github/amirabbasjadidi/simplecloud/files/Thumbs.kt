@file:Suppress("ExifInterface") // the platform ExifInterface is fine from API 25 (minSdk 26): no extra library

package io.github.amirabbasjadidi.simplecloud.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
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
import kotlin.math.roundToInt

/**
 * Thumbnails for images (a ~320 px copy), PDFs (page 1) and videos (a frame near the start), drawn on the phone once and stored
 * on the server (PUT /files/<id>/thumb), like the web's static/thumbs.js. A file that can't be drawn
 * gets an empty upload ("none"), so nobody tries again; a network failure just leaves it for next time.
 */
object Thumbs {
    private const val WIDTH = 320
    private const val MAX_DOWNLOAD = 50L * 1024 * 1024 // bigger images/PDFs: not worth downloading whole for a thumbnail
    private const val MAX_BYTES = 300 * 1024 // the server's limit

    /** Files the listing says still need one. */
    fun needed(file: FileItem) = file.thumb == "missing" && file.previewKind in setOf("image", "pdf", "video")

    /** Draws and stores [file]'s thumbnail; returns the new `thumb` value, or null when it should be tried later. */
    suspend fun make(context: Context, file: FileItem): String? = withContext(Dispatchers.IO) {
        val kind = file.previewKind
        if (kind != "video" && file.size > MAX_DOWNLOAD) return@withContext null
        // Only the download can mean "offline, try next time"; PdfRenderer also throws IOException for a broken PDF.
        val local = try {
            when (kind) {
                "pdf" -> Downloads.toCache(context, file) {} // the same copy "open" reuses
                // shortcut: downloads the image once more (the tile's copy is in Coil's cache); fine as it happens once per image.
                "image" -> File.createTempFile("thumb", null, context.cacheDir).also { tmp ->
                    try {
                        tmp.outputStream().use { Downloads.copy(context, file.previewUrl, file.size, it) {} }
                    } catch (e: Exception) {
                        tmp.delete()
                        throw e
                    }
                }
                else -> null
            }
        } catch (e: IOException) {
            return@withContext null
        }
        try {
            val jpeg = try {
                val bitmap = when (kind) {
                    "pdf" -> pdfPage(local!!)
                    "image" -> imageCopy(local!!)
                    else -> videoFrame(file)
                }
                bitmap?.let { jpeg(it).also { _ -> it.recycle() } } ?: ByteArray(0)
            } catch (e: Exception) {
                ByteArray(0) // broken PDF, undecodable image, unsupported codec…: recorded as "no thumbnail", like the web
            }
            Account.call(context) { it.putThumb(file.id, jpeg) }
        } catch (e: IOException) {
            null
        } finally {
            if (kind == "image") local?.delete()
        }
    }

    /**
     * The web's imageThumb: the short side becomes [WIDTH] (a long panorama is capped at 4×), on white
     * (JPEG has no transparency), turned upright like a browser shows it. Null when the image is
     * already that small: it is its own thumbnail.
     */
    internal fun imageCopy(local: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(local.path, bounds)
        val (w, h) = bounds.outWidth to bounds.outHeight
        if (w <= 0 || h <= 0) throw IllegalStateException("cannot decode")
        val scale = minOf(WIDTH.toDouble() / minOf(w, h), 4.0 * WIDTH / maxOf(w, h))
        if (scale >= 1) return null
        var sample = 1 // decode at the smallest power-of-2 reduction still at least the target size
        while (sample * 2 * scale <= 1) sample *= 2
        val decoded = BitmapFactory.decodeFile(local.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalStateException("cannot decode")
        val out = createBitmap(maxOf(1, (w * scale).roundToInt()), maxOf(1, (h * scale).roundToInt()))
        out.eraseColor(Color.WHITE)
        Canvas(out).drawBitmap(decoded, null, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        decoded.recycle()
        val degrees = when (ExifInterface(local.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return out // shortcut: mirrored EXIF orientations (rare outside selfies) stay unmirrored
        }
        return Bitmap.createBitmap(out, 0, 0, out.width, out.height, Matrix().apply { postRotate(degrees) }, true)
            .also { if (it !== out) out.recycle() }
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
