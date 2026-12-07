package io.github.amirabbasjadidi.simplecloud.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
