package io.github.amirabbasjadidi.simplecloud.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingTest {
    @Test fun parsesTheWebsitesQrLink() {
        // docs/api.md §1 and devices.create_pairing(): server is url-encoded, code without dash
        assertEquals(
            Pairing.Link("http://cloud.lan", "ABCDEFGHJK"),
            Pairing.parseLink("simplecloud://pair?server=http%3A%2F%2Fcloud.lan&code=ABCDEFGHJK"),
        )
        assertEquals(
            Pairing.Link("http://192.168.1.20:8080", "ABCDEFGHJK"),
            Pairing.parseLink(" simplecloud://pair?code=ABCDEFGHJK&server=http%3A%2F%2F192.168.1.20%3A8080\n"),
        )
    }

    @Test fun parsesTheAdminAppsQrLink() {
        // docs/api.md §9: its own scheme, same rules
        assertEquals(
            Pairing.Link("http://cloud.lan", "ABCDEFGHJK", admin = true),
            Pairing.parseLink("simplecloud-admin://pair?server=http%3A%2F%2Fcloud.lan&code=ABCDEFGHJK"),
        )
        assertEquals(false, Pairing.parseLink("simplecloud://pair?server=x&code=y")!!.admin)
        assertNull(Pairing.parseLink("simplecloud-other://pair?server=x&code=y"))
    }

    @Test fun rejectsOtherQrCodes() {
        assertNull(Pairing.parseLink("https://example.com/?server=x&code=y"))
        assertNull(Pairing.parseLink("simplecloud://share?server=x&code=y"))
        assertNull(Pairing.parseLink("simplecloud://pair?server=http%3A%2F%2Fcloud.lan")) // no code
        assertNull(Pairing.parseLink("WIFI:S:home;T:WPA;P:secret;;"))
        assertNull(Pairing.parseLink("not a uri at all %%"))
    }

    @Test fun normalizesCodeLikeTheServer() {
        // test_code_is_single_use_and_expires: case and dashes don't matter
        assertEquals("ABCDEFGHJK", Pairing.normalizeCode("abcde-fghjk"))
        assertEquals("ABCDEFGHJK", Pairing.normalizeCode(" ABCDE FGHJK "))
        assertEquals("AB23456789", Pairing.normalizeCode("ab-۲۳۴۵۶-٧٨٩")) // Persian / Arabic-Indic digits
        assertEquals("", Pairing.normalizeCode("0O1IL")) // not in the alphabet
    }

    @Test fun serverAddress() {
        assertEquals("http://cloud.lan/", Pairing.serverUrl("cloud.lan").toString())
        assertEquals("http://cloud.lan/", Pairing.serverUrl("  http://cloud.lan/files?x=1#y ").toString())
        assertEquals("http://192.168.1.20:8080/", Pairing.serverUrl("192.168.1.20:8080").toString())
        assertEquals("https://cloud.example.com/", Pairing.serverUrl("https://cloud.example.com").toString())
        assertNull(Pairing.serverUrl(""))
        assertNull(Pairing.serverUrl("ftp://cloud.lan"))
        assertNull(Pairing.serverUrl("http://"))
    }
}
