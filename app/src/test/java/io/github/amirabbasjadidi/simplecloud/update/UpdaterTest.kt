package io.github.amirabbasjadidi.simplecloud.update

import io.github.amirabbasjadidi.simplecloud.api.AppRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterTest {
    private fun release(code: Long, min: Long? = null, notes: Map<String, String> = emptyMap()) =
        AppRelease("v$code", code, 1, "x", "/app/android.apk", notes, min)

    @Test fun offeredOnlyWhenNewer() {
        assertNull(Updater.offered(10200, null))
        assertNull(Updater.offered(10200, release(10200)))
        assertNull(Updater.offered(10200, release(10100))) // the admin went back to an older APK
        assertEquals(10300L, Updater.offered(10200, release(10300))?.versionCode)
    }

    @Test fun requiredBelowTheMinimumWhenTheServerMeetsIt() {
        assertNull(Updater.required(10200, release(10300))) // no minimum
        assertNull(Updater.required(10200, release(10300, min = 10200))) // at the minimum
        assertEquals(10300L, Updater.required(10100, release(10300, min = 10200))?.versionCode)
        assertNull(Updater.required(10100, release(10150, min = 10200))) // the server's APK is below its own minimum
        assertNull(Updater.required(10100, release(10100, min = 10200))) // nothing newer to install
    }

    @Test fun notesInTheUiLanguageElseTheOther() {
        assertEquals("فارسی", Updater.notes(release(1, notes = mapOf("fa" to "فارسی", "en" to "English")), "fa"))
        assertEquals("English", Updater.notes(release(1, notes = mapOf("fa" to " ", "en" to "English\n")), "fa"))
        assertEquals("", Updater.notes(release(1, notes = mapOf("fa" to "", "en" to "")), "en"))
    }
}
