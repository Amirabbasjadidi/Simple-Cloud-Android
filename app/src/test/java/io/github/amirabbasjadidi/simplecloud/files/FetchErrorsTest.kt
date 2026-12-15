package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.files.FetchErrors.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The server's English fetch errors (docs/api.md §7) → the app's strings. */
class FetchErrorsTest {
    @Test fun exactMessages() {
        assertEquals(Match(R.string.fetch_err_host), FetchErrors.match("Could not resolve host"))
        assertEquals(Match(R.string.fetch_err_not_public), FetchErrors.match("The file isn't public, or the link is wrong."))
        assertEquals(Match(R.string.fetch_err_mega_no_key),
            FetchErrors.match("Mega: the link has no key (the part after #). Copy the full link."))
        assertEquals(Match(R.string.fetch_err_quota), FetchErrors.match("Not enough storage space: this would exceed your quota."))
    }

    @Test fun prefixesKeepTheRestAsIs() {
        assertEquals(Match(R.string.fetch_err_http, "404"), FetchErrors.match("HTTP 404"))
        assertEquals(Match(R.string.fetch_err_connection, "timed out"), FetchErrors.match("Connection failed: timed out"))
        assertEquals(Match(R.string.fetch_err_download, "connection reset"), FetchErrors.match("Download failed: connection reset"))
        assertEquals(Match(R.string.fetch_err_tls, "certificate verify failed"), FetchErrors.match("TLS error: certificate verify failed"))
        assertEquals(Match(R.string.fetch_err_mega, "-9"), FetchErrors.match("Mega error -9."))
    }

    @Test fun unknownIsShownUnchanged() {
        assertNull(FetchErrors.match("Something new went wrong"))
        assertNull(FetchErrors.match("HTTP ")) // a prefix with nothing after it
        assertNull(FetchErrors.match("could not resolve host")) // exact means exact
    }

    @Test fun megaKeyStays() {
        assertEquals(listOf("https://mega.nz/file/AbC123#k3y-Part_xyz", "https://example.com/a.zip"),
            splitUrls("  https://mega.nz/file/AbC123#k3y-Part_xyz\nhttps://example.com/a.zip, "))
    }
}
