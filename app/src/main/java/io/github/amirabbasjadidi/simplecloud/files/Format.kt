package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The web's file kinds (static/files.js kind()), each with its icon from the shared set. */
enum class Kind(val icon: Int) {
    IMAGE(R.drawable.ic_image), VIDEO(R.drawable.ic_video), AUDIO(R.drawable.ic_audio), PDF(R.drawable.ic_pdf),
    ARCHIVE(R.drawable.ic_archive), TEXT(R.drawable.ic_text), FILE(R.drawable.ic_file);

    companion object {
        private val ARCHIVE_MIME = Regex("zip|rar|7z|tar|gzip|bzip")

        fun of(mime: String): Kind = when {
            mime.startsWith("image/") -> IMAGE
            mime.startsWith("video/") -> VIDEO
            mime.startsWith("audio/") -> AUDIO
            mime == "application/pdf" -> PDF
            ARCHIVE_MIME.containsMatchIn(mime) -> ARCHIVE
            mime.startsWith("text/") || mime == "application/json" -> TEXT
            else -> FILE
        }
    }
}

/** Opens in the app's viewer (the rest goes to another app). SVG is excluded, like the web's thumbnails. */
val FileItem.viewable get() = Kind.of(mimeType) == Kind.IMAGE && mimeType != "image/svg+xml" && previewKind == "image"

/**
 * The web's formatBytes(): 1024 steps, one decimal under 10 (except bytes), digits in the UI language
 * (Persian digits in the Persian UI). [units] = the unit names, B…TB, already translated.
 */
fun formatBytes(n: Long, units: List<String>, locale: Locale): String {
    var value = n.toDouble()
    var i = 0
    while (value >= 1024 && i < units.size - 1) {
        value /= 1024
        i++
    }
    val number = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = if (i > 0 && value < 10) 1 else 0
    }.format(value)
    return "$number ${units[i]}"
}

/** created_at is UTC text "YYYY-MM-DD HH:MM:SS" (docs/api.md); null when it can't be read. */
fun parseUtc(text: String): java.time.Instant? = runCatching {
    LocalDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).toInstant(ZoneOffset.UTC)
}.getOrNull()
