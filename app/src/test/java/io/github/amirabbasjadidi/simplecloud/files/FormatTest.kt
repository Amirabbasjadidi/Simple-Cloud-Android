package io.github.amirabbasjadidi.simplecloud.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import org.junit.Test
import java.util.Locale

class FormatTest {
    private val en = listOf("B", "KB", "MB", "GB", "TB")

    @Test fun bytesLikeTheWeb() { // static/app.js formatBytes
        assertEquals("0 B", formatBytes(0, en, Locale.ENGLISH))
        assertEquals("1,023 B", formatBytes(1023, en, Locale.ENGLISH))
        assertEquals("1 KB", formatBytes(1024, en, Locale.ENGLISH))
        assertEquals("2.2 MB", formatBytes(2345678, en, Locale.ENGLISH)) // one decimal under 10
        assertEquals("20 GB", formatBytes(21474836480, en, Locale.ENGLISH)) // none from 10 up
        assertEquals("1,024 TB", formatBytes(1L shl 50, en, Locale.ENGLISH)) // TB is the last unit
    }

    @Test fun persianDigits() {
        val fa = listOf("بایت", "کیلوبایت", "مگابایت", "گیگابایت", "ترابایت")
        assertEquals("۲٫۲ مگابایت", formatBytes(2345678, fa, Locale.forLanguageTag("fa")))
    }

    @Test fun kindsLikeTheWeb() { // static/files.js kind()
        assertEquals(Kind.IMAGE, Kind.of("image/jpeg"))
        assertEquals(Kind.VIDEO, Kind.of("video/mp4"))
        assertEquals(Kind.AUDIO, Kind.of("audio/mpeg"))
        assertEquals(Kind.PDF, Kind.of("application/pdf"))
        assertEquals(Kind.ARCHIVE, Kind.of("application/zip"))
        assertEquals(Kind.ARCHIVE, Kind.of("application/x-7z-compressed"))
        assertEquals(Kind.TEXT, Kind.of("text/plain"))
        assertEquals(Kind.TEXT, Kind.of("application/json"))
        assertEquals(Kind.FILE, Kind.of("application/octet-stream"))
    }

    @Test fun createdAtIsUtc() {
        assertEquals(1764321120L, parseUtc("2025-11-28 09:12:00")?.epochSecond)
        assertNull(parseUtc("…"))
    }

    @Test fun playTypeForThePlayerChooser() {
        assertEquals("audio/*", playMime("audio/mpeg"))
        assertEquals("video/*", playMime("video/x-matroska"))
        assertEquals("video/*", playMime("application/octet-stream")) // an MKV the server knows by its extension
    }

    private fun file(name: String, mime: String, kind: String?, thumb: String?, streamable: Boolean = false) =
        FileItem(7, name, 1000, mime, "2026-12-14 10:00:00", previewKind = kind, downloadUrl = "/files/7/download",
            previewUrl = "/files/7/preview", thumb = thumb, thumbUrl = "/files/7/thumb", streamable = streamable)

    @Test fun thumbnailFromThumbNotPreviewKind() { // docs/api.md §2 `thumb`
        // An MKV: no preview, the server only knows it by extension; it still gets the server's frame.
        val mkv = file("a.mkv", "application/octet-stream", null, "missing", streamable = true)
        assertEquals("/files/7/thumb", mkv.thumbnail)
        assertEquals(true, mkv.isVideo)
        assertEquals("/files/7/thumb", file("a.mkv", "video/x-matroska", null, "ready", streamable = true).thumbnail)
        assertNull(file("a.mkv", "video/x-matroska", null, "none", streamable = true).thumbnail)
        assertEquals("/files/7/thumb", file("a.mp4", "video/mp4", "video", "missing", streamable = true).thumbnail)
        // Audio: the cover, read by the server on the first GET.
        val mp3 = file("a.mp3", "audio/mpeg", "audio", "missing", streamable = true)
        assertEquals("/files/7/thumb", mp3.thumbnail)
        assertEquals(false, mp3.isVideo)
        // Image: the picture itself until the phone has drawn and stored its thumbnail.
        assertEquals("/files/7/preview", file("a.jpg", "image/jpeg", "image", "missing").thumbnail)
        assertEquals("/files/7/thumb", file("a.jpg", "image/jpeg", "image", "ready").thumbnail)
        // PDF: only once the phone has stored page 1.
        assertNull(file("a.pdf", "application/pdf", "pdf", "missing").thumbnail)
        assertEquals("/files/7/thumb", file("a.pdf", "application/pdf", "pdf", "ready").thumbnail)
        assertNull(file("a.zip", "application/zip", null, null).thumbnail)
    }
}
