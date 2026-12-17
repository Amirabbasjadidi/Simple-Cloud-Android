package io.github.amirabbasjadidi.simplecloud.admin

import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Requests and answers as in the server's simplecloud/admin.py and tests/test_admin*.py, test_system.py, test_apps.py. */
class AdminApiTest {
    private val server = MockWebServer()
    private lateinit var api: ApiClient

    @Before fun setUp() {
        server.start()
        api = ApiClient(server.url("/"), token = "adm")
    }

    @After fun tearDown() = server.close()

    private fun respond(code: Int, body: String) =
        server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())

    @Test fun usersList() {
        respond(200, """{"users": [{"id": 1, "username": "admin", "is_admin": true, "disabled": false, "quota_bytes": null,
            "used_bytes": 10, "file_count": 2, "totp_enabled": false, "must_change_password": false, "is_self": true,
            "fetch_unlimited": false, "drive_enabled": false, "drive_password_set": false}]}""")
        val u = api.users().single()
        assertEquals("admin", u.username)
        assertNull(u.quotaBytes)
        assertTrue(u.isSelf)
        val req = server.takeRequest()
        assertEquals("/api/admin/users", req.url.encodedPath)
        assertEquals("Bearer adm", req.headers["Authorization"])
    }

    @Test fun resetPasswordReturnsTheTemporaryOne() {
        respond(200, """{"success": true, "temporary_password": "Xy7-abc"}""")
        assertEquals("Xy7-abc", api.updateUser(3, buildJsonObject { put("reset_password", true) }).temporaryPassword)
        val req = server.takeRequest()
        assertEquals("PATCH", req.method)
        assertEquals("/api/admin/users/3", req.url.encodedPath)
        assertEquals("""{"reset_password":true}""", req.body!!.utf8())
    }

    @Test fun refusedChangeCarriesTheReason() {
        respond(400, """{"success": false, "error": "Cannot remove the last admin."}""")
        try {
            api.updateUser(1, buildJsonObject { put("is_admin", false) })
            fail()
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertEquals("Cannot remove the last admin.", e.message)
        }
    }

    @Test fun deleteWithTransferSendsABody() {
        respond(200, """{"success": true, "receiver": "bob", "over_quota": true}""")
        val r = api.deleteUser(4, buildJsonObject { put("files", "transfer"); put("to", "bob") })
        assertEquals(UserDeleted("bob", overQuota = true), r)
        val req = server.takeRequest()
        assertEquals("DELETE", req.method)
        assertEquals("""{"files":"transfer","to":"bob"}""", req.body!!.utf8())
    }

    @Test fun createUserUnlimitedSendsNullQuota() {
        respond(200, """{"success": true, "id": 5}""")
        api.createUser("sara", "longpassword", isAdmin = false, quotaMb = null, mustChangePassword = true)
        assertEquals(
            """{"username":"sara","password":"longpassword","is_admin":false,"quota_mb":null,"must_change_password":true}""",
            server.takeRequest().body!!.utf8(),
        )
    }

    @Test fun eventsFiltersAndPages() {
        respond(200, """{"events": [{"id": 9, "ts": 1795000000.5, "event": "login_ok", "user": "amir", "ip": "10.0.0.2",
            "details": {}}], "next": 9, "event_types": ["login_ok"], "users": ["amir"]}""")
        val page = api.events("amir", "login_ok", " photo ", before = 50, from = 1000, to = 2000)
        assertEquals(9L, page.next)
        assertEquals(listOf("login_ok"), page.eventTypes)
        val url = server.takeRequest().url
        assertEquals("amir", url.queryParameter("user"))
        assertEquals("login_ok", url.queryParameter("event"))
        assertEquals("photo", url.queryParameter("q"))
        assertEquals("50", url.queryParameter("before"))
        assertEquals("1000", url.queryParameter("from"))
        assertEquals("2000", url.queryParameter("to"))
    }

    @Test fun dayFilterIsLocalMidnight() {
        val day = java.time.LocalDate.of(2026, 3, 20)
        val start = dayStart(day)
        assertEquals(day.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().epochSecond, start)
        assertTrue(dayStart(day.plusDays(1)) - start in 82800..90000) // 23-25 h across a clock change
    }

    @Test fun userSearchIgnoresCase() {
        fun u(name: String) = AdminUser(id = name.length.toLong(), username = name)
        val all = listOf(u("Amir"), u("sara"), u("TEST_android_alice"))
        assertEquals(listOf("TEST_android_alice"), matching(all, " ALI ").map { it.username })
        assertEquals(all, matching(all, ""))
    }

    @Test fun systemStats() {
        respond(200, """{"disk": {"total": 100, "used": 60, "free": 40, "cloud": 50, "other": 10, "free_pct": 40.0},
            "users": [{"id": 1, "username": "a", "disabled": false, "used": 50, "file_count": 3, "quota": null,
              "pct_quota": null, "pct_disk": 50.0, "pct_cloud": 100.0}],
            "allocation": {"quota_total": 0, "capacity": 100, "available": 90, "unlimited_users": ["a"],
              "over_capacity": false, "over_available": false},
            "largest": [{"name": "big.iso", "size": 50, "created_at": "2026-01-02 03:04:05", "owner": "a"}],
            "warnings": [{"code": "unlimited_users", "users": ["a"]}], "generated_at": 1795000000.0,
            "backups": {"folder": "/var/backups/simplecloud", "writable": true, "keep": 14, "count": 0, "archives": [],
              "last": null, "age_hours": null, "timer": null, "warnings": [{"code": "backup_missing"}]},
            "backup_run": null}""")
        val s = api.system()
        assertEquals(50L, s.disk.cloud)
        assertEquals("unlimited_users", (s.warnings.single()["code"] as JsonPrimitive).content)
        assertNull(s.backups.timer)
        assertNull(s.backupRun)
    }

    @Test fun backupAlreadyRunning() {
        respond(409, """{"success": false, "error": "A backup is already running.", "run": {"id": 3, "status": "running",
            "started_at": 1.0, "finished_at": null, "started_by": "a", "path": null, "error": null}}""")
        try {
            api.startBackup()
            fail()
        } catch (e: ApiException) {
            assertEquals(409, e.status)
            assertTrue(ApiClient.json.decodeFromJsonElement(BackupRun.serializer(), e.data!!["run"]!!).running)
        }
    }

    @Test fun apkUploadIsMultipartWithForce() {
        respond(200, """{"success": true, "app": {"version_name": "1.4.0", "version_code": 10400, "size": 3, "sha256": "ab",
            "download_url": "/app/android.apk", "notes": {"fa": "", "en": ""}, "min_version_code": null, "uploaded_at": 1.0}}""")
        assertEquals(10400L, api.uploadApk(byteArrayOf(1, 2, 3).toRequestBody(APK_TYPE), "app.apk", force = true).app.versionCode)
        val req = server.takeRequest()
        assertEquals("/api/admin/app/android", req.url.encodedPath)
        assertTrue(req.headers["Content-Type"]!!.startsWith("multipart/form-data"))
        val body = req.body!!.utf8()
        assertTrue(body.contains("name=\"apk\"; filename=\"app.apk\""))
        assertTrue(body.contains("name=\"force\""))
    }

    @Test fun adminApkFromGithubWithNullNotes() {
        respond(200, """{"success": true, "unchanged": true, "app": {"version_name": "1.4.0", "version_code": 10400, "size": 3,
            "sha256": "ab", "download_url": "/api/admin/app/admin.apk", "notes": null, "min_version_code": null, "uploaded_at": 1.0}}""")
        val r = api.apkFromGithub(admin = true, force = false)
        assertTrue(r.unchanged)
        assertEquals(emptyMap<String, String>(), r.app.notes)
        val req = server.takeRequest()
        assertEquals("/api/admin/app/admin/github", req.url.encodedPath)
        assertEquals("""{"force":false}""", req.body!!.utf8())
    }

    @Test fun numbersAndVersions() {
        assertEquals(10.0, parseNumber("۱۰")!!, 0.0)
        assertEquals(1.5, parseNumber("1٫5")!!, 0.0)
        assertNull(parseNumber("-1"))
        assertNull(parseNumber("abc"))
        assertEquals(1536L, toMb("1.5", gb = true))
        assertEquals(700L, toMb("700", gb = false))
        assertNull(toMb(" ", gb = true))
        assertEquals("1.0.1", versionText(10001))
        assertEquals("2.13.7", versionText(21307))
        assertEquals("120", digits(" ۱۲۰ "))
    }

    @Test fun eventDetailsLikeTheWeb() {
        val e = Event(1, 0.0, "upload", details = JsonObject(mapOf(
            "size" to JsonPrimitive(10), "name" to JsonPrimitive("a.jpg"), "via" to JsonPrimitive(""),
            "folder" to kotlinx.serialization.json.JsonNull, "admin_app" to JsonPrimitive(false), "ok" to JsonPrimitive(true),
        )))
        assertEquals("a.jpg · size=10 · ok=true", eventDetails(e))
        assertEquals("something_new", eventLabel("something_new"))
    }
}
