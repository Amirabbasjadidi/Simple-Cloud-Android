package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.R

/**
 * A fetch job's `error` is the server's English text (docs/api.md §7); this finds its string resource:
 * an exact message, else a known prefix whose rest ([Match.arg]) goes into the text as is. Null = unknown:
 * the caller shows it unchanged.
 */
object FetchErrors {
    data class Match(val res: Int, val arg: String? = null)

    private val exact = mapOf(
        "Could not resolve host" to R.string.fetch_err_host,
        "Destination address is not allowed" to R.string.fetch_err_destination,
        "Download took too long" to R.string.fetch_err_too_long,
        "File is larger than the allowed maximum" to R.string.fetch_err_too_large,
        "Too many redirects" to R.string.fetch_err_redirects,
        "Invalid URL" to R.string.fetch_err_invalid_url,
        "Invalid port" to R.string.fetch_err_invalid_port,
        "Only http and https URLs are allowed" to R.string.fetch_err_scheme,
        "URLs with credentials are not allowed" to R.string.fetch_err_credentials,
        "Internal error." to R.string.fetch_err_internal,
        "Not enough storage space: this would exceed your quota." to R.string.fetch_err_quota,
        "The file isn't public, or the link is wrong." to R.string.fetch_err_not_public,
        "The folder is empty." to R.string.fetch_err_folder_empty,
        "The folder is too big (more than 5000 files or 20 levels)." to R.string.fetch_err_folder_big,
        "Google Drive: no file id in the link (folders aren't supported)." to R.string.fetch_err_gdrive_no_id,
        "MediaFire sent an unexpected answer." to R.string.fetch_err_mediafire_answer,
        "MediaFire: no download link on the page (deleted, or a folder?)." to R.string.fetch_err_mediafire_no_link,
        "MediaFire: the folder is not available." to R.string.fetch_err_mediafire_folder,
        "MediaFire: unexpected download link." to R.string.fetch_err_mediafire_link,
        "Mega is busy, try again later." to R.string.fetch_err_mega_busy,
        "Mega sent an unexpected answer." to R.string.fetch_err_mega_answer,
        "Mega: access denied." to R.string.fetch_err_mega_denied,
        "Mega: download quota exceeded, try again later." to R.string.fetch_err_mega_quota,
        "Mega: invalid link." to R.string.fetch_err_mega_invalid,
        "Mega: the file is not available." to R.string.fetch_err_mega_file,
        "Mega: the file was not found (deleted?)." to R.string.fetch_err_mega_not_found,
        "Mega: the file was taken down." to R.string.fetch_err_mega_taken_down,
        "Mega: the folder is not available." to R.string.fetch_err_mega_folder,
        "Mega: the key in the link is damaged." to R.string.fetch_err_mega_key_damaged,
        "Mega: the key in the link is wrong." to R.string.fetch_err_mega_key_wrong,
        "Mega: the link has no key (the part after #). Copy the full link." to R.string.fetch_err_mega_no_key,
        "Mega: this is a file inside a folder link; download the whole folder link instead." to R.string.fetch_err_mega_in_folder,
    )

    /** prefix, suffix, resource with %1$s for the part between them. */
    private val prefixes = listOf(
        Triple("HTTP ", "", R.string.fetch_err_http),
        Triple("Connection failed: ", "", R.string.fetch_err_connection),
        Triple("Download failed: ", "", R.string.fetch_err_download),
        Triple("TLS error: ", "", R.string.fetch_err_tls),
        Triple("Mega error ", ".", R.string.fetch_err_mega),
    )

    fun match(error: String): Match? {
        exact[error]?.let { return Match(it) }
        for ((prefix, suffix, res) in prefixes) {
            if (error.startsWith(prefix) && error.endsWith(suffix) && error.length > prefix.length + suffix.length)
                return Match(res, error.substring(prefix.length, error.length - suffix.length))
        }
        return null
    }
}
