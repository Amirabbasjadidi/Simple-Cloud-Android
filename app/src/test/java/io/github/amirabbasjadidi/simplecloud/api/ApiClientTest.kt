package io.github.amirabbasjadidi.simplecloud.api

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Responses are copied from the server repo's docs/api.md and tests (test_devices.py,
 * test_uploads.py); comments say which. Requests are checked against what the server expects.
 */
class ApiClientTest {
    private val server = MockWebServer()
    private lateinit var api: ApiClient

    @Before fun setUp() {
        server.start()
        api = ApiClient(server.url("/"), token = "tok-123")
    }

    @After fun tearDown() = server.close()

    private fun respond(code: Int, body: String) =
        server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())

    private fun request(): RecordedRequest = server.takeRequest()

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        fail("expected ${T::class.simpleName}")
        throw AssertionError()
    }

    // ---- app updates (docs/api.md §8)

    @Test fun appRelease() {
        respond(200, """{"version_name": "1.2.3", "version_code": 10203, "size": 27706509, "sha256": "5da8",
            "download_url": "/app/android.apk", "notes": {"fa": "", "en": "Fixes"}, "min_version_code": null,
            "uploaded_at": 1795000000.0}""") // apps.py
        assertEquals(AppRelease("1.2.3", 10203, 27706509, "5da8", "/app/android.apk", mapOf("fa" to "", "en" to "Fixes"), null, 1795000000.0),
            api.appRelease())
        assertEquals("/api/app/android", request().url.encodedPath)
        respond(404, """{"success": false, "error": "No Android app has been uploaded yet."}""")
        assertNull(api.appRelease())
        request()
        respond(500, """{"success": false, "error": "boom"}""")
        assertEquals(500, assertThrows<ApiException> { api.appRelease() }.status)
    }

    // ---- pairing

    @Test fun version() {
        respond(200, """{"name": "Simple Cloud", "api": 1}""") // docs/api.md, test_pair_and_use_file_api
        assertEquals(VersionInfo("Simple Cloud", 1), ApiClient(server.url("/")).version())
        val req = request()
        assertEquals("/api/version", req.url.encodedPath)
        assertNull(req.headers["Authorization"]) // no token before pairing
    }

    @Test fun pairSendsCodeAndDeviceAndParsesToken() {
        respond(200, """{"success": true, "token": "…", "api": 1,
             "device": {"id": 7, "name": "Pixel 8"},
             "user": {"username": "amir", "is_admin": false}}""") // docs/api.md
        val pairing = ApiClient(server.url("/")).pair("ABCDE-FGHJK", "Pixel 8", "0.1.0")
        assertEquals("…", pairing.token)
        assertEquals(Device(7, "Pixel 8"), pairing.device)
        assertEquals(User("amir", isAdmin = false), pairing.user)

        val req = request()
        assertEquals("POST", req.method)
        assertEquals("/api/devices/pair", req.url.encodedPath)
        assertTrue(req.headers["Content-Type"]!!.startsWith("application/json"))
        assertEquals(
            """{"code":"ABCDE-FGHJK","name":"Pixel 8","platform":"android","app_version":"0.1.0"}""",
            req.body!!.utf8(),
        )
    }

    @Test fun invalidPairingCode() {
        respond(400, """{"success": false, "error": "This pairing code is invalid or has expired."}""") // docs/api.md
        val e = assertThrows<ApiException> { ApiClient(server.url("/")).pair("x", "Pixel 8", "0.1.0") }
        assertEquals(400, e.status)
        assertEquals("This pairing code is invalid or has expired.", e.message)
        assertFalse(e.deviceRevoked)
    }

    // ---- admin app (docs/api.md §9, test_admin_app.py)

    @Test fun adminPairingSendsAdminTrue() {
        respond(200, """{"success": true, "token": "t", "api": 1, "device": {"id": 9, "name": "Pixel 8", "admin": true},
             "user": {"username": "boss", "is_admin": true}}""")
        ApiClient(server.url("/")).pair("ABCDEFGHJK", "Pixel 8", "1.3.24", admin = true)
        assertEquals(
            """{"code":"ABCDEFGHJK","name":"Pixel 8","platform":"android","app_version":"1.3.24","admin":true}""",
            request().body!!.utf8(),
        )
    }

    @Test fun wrongAppCode() {
        respond(400, """{"success": false, "wrong_app": true, "error": "This code is for the admin app."}""")
        val e = assertThrows<ApiException> { ApiClient(server.url("/")).pair("x", "Pixel 8", "1.3.24") }
        assertTrue(e.wrongApp)
        assertEquals("This code is for the admin app.", e.message)
        respond(400, """{"success": false, "error": "This pairing code is invalid or has expired."}""")
        assertFalse(assertThrows<ApiException> { ApiClient(server.url("/")).pair("x", "Pixel 8", "1.3.24") }.wrongApp)
    }

    @Test fun noLongerAnAdmin() {
        respond(403, """{"success": false, "error": "This account is no longer an admin.", "not_admin": true}""")
        val e = assertThrows<ApiException> { api.me() }
        assertTrue(e.notAdmin)
        assertFalse(e.accountDisabled)
    }

    @Test fun adminAppReleaseNeedsTheAdminPath() {
        respond(200, """{"version_name": "1.3.24", "version_code": 10400, "size": 5, "sha256": "ab",
            "download_url": "/api/admin/app/admin.apk", "uploaded_at": 1795000000.0}""")
        assertEquals("/api/admin/app/admin.apk", api.appRelease(admin = true)!!.downloadUrl)
        val req = request()
        assertEquals("/api/admin/app/admin", req.url.encodedPath)
        assertEquals("Bearer tok-123", req.headers["Authorization"])
        respond(404, """{"success": false, "error": "The admin app has not been downloaded yet."}""")
        assertNull(api.appRelease(admin = true))
    }

    @Test fun downgradeDetailsAreKept() {
        respond(409, """{"success": false, "downgrade": true, "current": "1.3.0", "uploaded": "1.2.0",
            "error": "This APK is older than the current one."}""")
        val e = assertThrows<ApiException> { api.me() }
        assertEquals("1.2.0", e.data!!["uploaded"].toString().trim('"'))
    }

    @Test fun translations() {
        respond(200, """{"This pairing code is invalid or has expired.": "این کد نامعتبر است یا منقضی شده."}""")
        val fa = api.translations("fa")
        assertEquals("این کد نامعتبر است یا منقضی شده.", fa["This pairing code is invalid or has expired."])
        assertEquals("/api/i18n/fa", request().url.encodedPath)

        respond(200, "{}") // test_translations_for_apps: en -> {}
        assertEquals(emptyMap<String, String>(), api.translations("en"))
    }

    // ---- auth

    @Test fun meSendsBearerToken() {
        respond(200, """{"username": "amir", "is_admin": false, "api": 1,
             "usage": {"used": 123456, "reserved": 0, "quota": 21474836480},
             "device": {"id": 7, "name": "Pixel 8"}}""") // docs/api.md
        val me = api.me()
        assertEquals("amir", me.username)
        assertEquals(Usage(used = 123456, reserved = 0, quota = 21474836480), me.usage)
        assertEquals(Device(7, "Pixel 8"), me.device)
        assertEquals("Bearer tok-123", request().headers["Authorization"])
    }

    @Test fun signOutDeletesOwnDevice() {
        respond(200, """{"success": true}""") // docs/api.md §1 DELETE /api/devices/me
        api.signOut()
        val req = request()
        assertEquals("DELETE", req.method)
        assertEquals("/api/devices/me", req.url.encodedPath)
        assertEquals("Bearer tok-123", req.headers["Authorization"])
    }

    @Test fun signOutWhenAlreadySignedOut() {
        respond(401, """{"success": false, "error": "This device was signed out. Pair it again.", "device_revoked": true}""")
        assertTrue(assertThrows<ApiException> { api.signOut() }.deviceRevoked) // Account clears the token anyway
    }

    @Test fun unlimitedQuotaIsNull() {
        respond(200, """{"username": "amir", "is_admin": true, "api": 1, "usage": {"used": 5, "reserved": 0, "quota": null}}""")
        assertNull(api.me().usage.quota)
    }

    @Test fun revokedDevice() {
        respond(401, """{"success": false, "error": "This device was signed out. Pair it again.", "device_revoked": true}""") // docs/api.md
        val e = assertThrows<ApiException> { api.files() }
        assertEquals(401, e.status)
        assertTrue(e.deviceRevoked)
        assertFalse(e.accountDisabled)
    }

    @Test fun disabledAccount() {
        respond(403, """{"success": false, "error": "This account is disabled. Contact the administrator.", "account_disabled": true}""") // docs/api.md
        val e = assertThrows<ApiException> { api.files() }
        assertEquals(403, e.status)
        assertTrue(e.accountDisabled)
        assertFalse(e.deviceRevoked) // test_devices: "device_revoked" not in the answer
    }

    @Test fun notAvailableToApps() {
        respond(403, """{"success": false, "error": "Not available to apps."}""") // docs/api.md
        val e = assertThrows<ApiException> { api.me() }
        assertEquals(403, e.status)
        assertFalse(e.accountDisabled)
    }

    @Test fun nonJsonErrorBody() {
        server.enqueue(MockResponse.Builder().code(404).addHeader("Content-Type", "text/html")
            .body("<!doctype html><title>404 Not Found</title>").build()) // Flask abort(404)
        val e = assertThrows<ApiException> { api.files(folderId = 99) }
        assertEquals(404, e.status)
        assertEquals("HTTP 404", e.message)
    }

    // ---- browsing

    private val fileJson = """{
       "id": 18, "name": "IMG_0001.jpg", "size": 2345678, "mime_type": "image/jpeg",
       "created_at": "2026-11-28 09:12:00", "folder_id": 3,
       "preview_kind": "image",
       "download_url": "/files/18/download", "preview_url": "/files/18/preview",
       "thumb": null, "thumb_url": "/files/18/thumb",
       "uploaded_by": null, "via_link": false, "streamable": false}""" // docs/api.md

    @Test fun folderListing() {
        respond(200, """{"folder": {"id": 3, "name": "Photos", "parent_id": null, "created_at": "2026-11-20 10:00:00"},
             "breadcrumbs": [{"id": 3, "name": "Photos"}],
             "search": false,
             "folders": [{"id": 4, "name": "2026", "parent_id": 3, "created_at": "…"}],
             "files": [$fileJson]}""") // docs/api.md
        val listing = api.files(folderId = 3, sort = "name", order = "asc")

        assertEquals(Folder(3, "Photos", null, "2026-11-20 10:00:00"), listing.folder)
        assertEquals(listOf(Crumb(3, "Photos")), listing.breadcrumbs)
        assertEquals(listOf(Folder(4, "2026", 3, "…")), listing.folders)
        val file = listing.files.single()
        assertEquals(18L, file.id)
        assertEquals("image/jpeg", file.mimeType)
        assertEquals("image", file.previewKind)
        assertEquals("/files/18/preview", file.previewUrl)
        assertNull(file.thumb)
        assertFalse(file.viaLink)
        assertFalse(file.streamable)

        val url = request().url
        assertEquals("/api/files", url.encodedPath)
        assertEquals("3", url.queryParameter("folder"))
        assertEquals("name", url.queryParameter("sort"))
        assertEquals("asc", url.queryParameter("order"))
    }

    @Test fun rootListingAndSearch() {
        respond(200, """{"folder": null, "breadcrumbs": [], "search": false, "folders": [], "files": []}""")
        assertNull(api.files().folder)
        val root = request().url
        assertEquals("root", root.queryParameter("folder"))
        assertNull(root.queryParameter("order")) // server default: desc for date

        respond(200, """{"folder": null, "breadcrumbs": [], "search": true, "folders": [], "files": [$fileJson]}""")
        assertTrue(api.files(folderId = 3, query = "گزارش").search)
        val search = request().url
        assertEquals("گزارش", search.queryParameter("q"))
        assertNull(search.queryParameter("folder")) // q searches all folders
    }

    @Test fun createFolder() {
        respond(200, """{"success": true, "folder": {"id": 9, "name": "Camera", "parent_id": null, "created_at": "2026-11-29 10:00:00"}}""") // files.create_folder
        assertEquals(Folder(9, "Camera", null, "2026-11-29 10:00:00"), api.createFolder("Camera", null))
        val req = request()
        assertEquals("/api/folders", req.url.encodedPath)
        assertEquals("""{"name":"Camera","parent_id":null}""", req.body!!.utf8())
    }

    @Test fun createFolderThatExists() {
        respond(409, """{"success": false, "error": "A folder with this name already exists here."}""") // files._folder_name
        assertEquals(409, assertThrows<ApiException> { api.createFolder("Camera", null) }.status)
    }

    @Test fun moveToRootSendsNull() {
        respond(200, """{"success": true}""") // files.update_folder
        api.moveFolder(4, null)
        val req = request()
        assertEquals("PATCH", req.method)
        assertEquals("/api/folders/4", req.url.encodedPath)
        assertEquals("""{"parent_id":null}""", req.body!!.utf8()) // the key must be there: null = root
        respond(200, """{"success": true, "file": $fileJson}""") // files.update_file
        api.renameFile(18, "گزارش.pdf")
        assertEquals("""{"name":"گزارش.pdf"}""", request().body!!.utf8())
    }

    @Test fun trashListRestoreEmpty() {
        respond(200, """{"files": [{"id": 18, "name": "a.jpg", "size": 10, "mime_type": "image/jpeg",
            "deleted_at": 1764400000.5, "purge_at": 1766992000.5, "folder": "Photos / 2026"}], "total_size": 10, "days": 30}""") // trash.list_trash
        val trash = api.trash()
        assertEquals(TrashItem(18, "a.jpg", 10, "image/jpeg", 1764400000.5, 1766992000.5, "Photos / 2026"), trash.files.single())
        assertEquals(10L, trash.totalSize)
        assertEquals(30, trash.days)
        request()
        respond(200, """{"success": true, "folder_id": null, "name": "a (1).jpg"}""") // trash.restore
        assertEquals(Restored(null, "a (1).jpg"), api.restore(18))
        assertEquals("/api/trash/18/restore", request().url.encodedPath)
        respond(200, """{"success": true, "deleted": 3}""") // trash.empty_trash
        assertEquals(3, api.emptyTrash())
        val req = request()
        assertEquals("DELETE", req.method)
        assertEquals("/api/trash", req.url.encodedPath)
    }

    @Test fun deleteSeveralItems() {
        respond(200, """{"success": true, "deleted_files": 5}""") // files.delete_items
        assertEquals(5, api.deleteItems(listOf(1, 2), listOf(3)))
        val req = request()
        assertEquals("/api/items/delete", req.url.encodedPath)
        assertEquals("""{"files":[1,2],"folders":[3]}""", req.body!!.utf8())
        assertEquals("/files/zip?files=1,2&folders=", ApiClient.zipPath(listOf(1, 2), emptyList()))
    }

    @Test fun putThumb() {
        respond(200, """{"success": true, "thumb": "none"}""") // thumbs.put_thumb
        assertEquals("none", api.putThumb(18, ByteArray(0)))
        val req = request()
        assertEquals("PUT", req.method)
        assertEquals("/files/18/thumb", req.url.encodedPath)
        assertEquals("image/jpeg", req.headers["Content-Type"])
    }

    @Test fun shareLinks() {
        respond(200, """{"share": {"id": 5, "kind": "folder", "file_id": null, "folder_id": 3, "file_name": "Photos",
            "url": "http://cloud.lan/s/abc", "created_at": 1764400000.0, "expires_at": null, "has_password": true,
            "max_downloads": 3, "download_count": 0, "login_required": false, "expired": false}}""") // docs/api.md §6
        val share = api.createShare(3, folder = true, expiresHours = null, password = "pw", maxDownloads = 3, loginRequired = false)
        assertEquals("http://cloud.lan/s/abc", share.url)
        assertTrue(share.hasPassword)
        val req = request()
        assertEquals("/api/folders/3/shares", req.url.encodedPath)
        assertEquals("""{"expires_hours":null,"password":"pw","max_downloads":3,"login_required":false}""", req.body!!.utf8())
        respond(200, """{"links": []}""")
        api.uploadLinks(null)
        assertEquals("root", request().url.queryParameter("folder_id"))
        respond(200, """{"links": []}""")
        api.uploadLinks(all = true)
        assertNull(request().url.queryParameter("folder_id"))
    }

    @Test fun fetchJobs() {
        respond(200, """{"jobs": [{"id": "ab12", "url": "https://example.com/a.zip", "status": "running", "done_bytes": 10,
            "total_bytes": null, "file_id": null, "name": null, "error": null, "folder_id": 3, "created_at": 1764400000.0}]}""") // docs/api.md §7
        val job = api.startFetch(listOf("https://example.com/a.zip"), 3).single()
        assertTrue(job.active)
        assertNull(job.totalBytes)
        assertEquals("""{"urls":["https://example.com/a.zip"],"folder_id":3}""", request().body!!.utf8())
    }

    @Test fun ignoresUnknownFields() {
        respond(200, """{"folders": [{"id": 1, "name": "A", "parent_id": null, "created_at": "x", "color": "red"}], "extra": 1}""")
        assertEquals(listOf(Folder(1, "A", null, "x")), api.folders())
    }

    @Test fun downloadStreamsTheFile() {
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "application/octet-stream")
            .addHeader("Content-Disposition", "attachment; filename*=UTF-8''%DA%AF%D8%B2%D8%A7%D8%B1%D8%B4.txt")
            .body("hello").build()) // docs/api.md §3, RFC 5987 name
        api.download("/files/18/download").use { assertEquals("hello", it.body.string()) }
        val req = request()
        assertEquals("/files/18/download", req.url.encodedPath)
        assertEquals("Bearer tok-123", req.headers["Authorization"])
        assertNull(req.headers["Range"])
    }

    @Test fun downloadResumesWithRange() {
        server.enqueue(MockResponse.Builder().code(206).addHeader("Content-Range", "bytes 3-4/5").body("lo").build())
        api.download("/files/18/download", from = 3).use { assertEquals("lo", it.body.string()) }
        assertEquals("bytes=3-", request().headers["Range"])
    }

    @Test fun downloadOfMissingFile() {
        server.enqueue(MockResponse.Builder().code(404).addHeader("Content-Type", "text/html").body("<h1>Not Found</h1>").build())
        assertEquals(404, assertThrows<ApiException> { api.download("/files/99/download") }.status)
    }

    // ---- uploads

    @Test fun startUpload() {
        respond(200, """{"success": true, "upload_id": "u1", "chunk_size": 8388608, "received": 0}""") // docs/api.md
        val start = api.startUpload("گزارش.txt", 19, folderId = 3)
        assertEquals(UploadStart("u1", 8388608, 0), start)
        val req = request()
        assertEquals("/api/uploads", req.url.encodedPath)
        assertEquals("""{"name":"گزارش.txt","size":19,"folder_id":3}""", req.body!!.utf8())
    }

    @Test fun startUploadToRootSendsNullFolder() {
        respond(200, """{"success": true, "upload_id": "u1", "chunk_size": 4, "received": 0}""")
        api.startUpload("a.bin", 8, folderId = null)
        assertEquals("""{"name":"a.bin","size":8,"folder_id":null}""", request().body!!.utf8())
    }

    @Test fun emptyFileCompletesOnStart() {
        respond(200, """{"success": true, "upload_id": "u0", "chunk_size": 4, "received": 0, "file": $fileJson}""") // test_empty_file_completes_immediately
        assertEquals(18L, api.startUpload("empty.txt", 0, null).file?.id)
    }

    @Test fun putChunksUntilComplete() {
        // test_chunked_upload_roundtrip / test_resume_after_interruption with chunk_size 4
        respond(200, """{"success": true, "received": 4}""")
        respond(200, """{"success": true, "received": 8, "file": $fileJson}""")
        val data = "abcdefgh".toByteArray()

        val first = api.putChunk("u1", 0, data.copyOfRange(0, 4))
        assertEquals(4L, first.received)
        assertNull(first.file)
        assertFalse(first.finished)
        val done = api.putChunk("u1", 4, data.copyOfRange(4, 8))
        assertEquals(8L, done.received)
        assertEquals("IMG_0001.jpg", done.file?.name)
        assertTrue(done.finished)

        val req = request()
        assertEquals("PUT", req.method)
        assertEquals("/api/uploads/u1", req.url.encodedPath)
        assertEquals("0", req.url.queryParameter("offset"))
        assertEquals("application/octet-stream", req.headers["Content-Type"])
        assertEquals("4", req.headers["Content-Length"]) // the server requires Content-Length
        assertArrayEquals("abcd".toByteArray(), req.body!!.toByteArray())
        assertEquals("4", request().url.queryParameter("offset"))
    }

    @Test fun putChunkSendsOnlyLengthBytes() {
        respond(200, """{"success": true, "received": 3}""")
        val buffer = "xyz-unused".toByteArray() // a reused read buffer, partly filled
        api.putChunk("u1", 0, buffer, length = 3)
        val req = request()
        assertEquals("3", req.headers["Content-Length"])
        assertArrayEquals("xyz".toByteArray(), req.body!!.toByteArray())
    }

    @Test fun wrongOffsetTellsWhereToContinue() {
        respond(409, """{"success": false, "error": "Unexpected offset.", "received": 4}""") // docs/api.md, test_resume_after_interruption
        val e = assertThrows<ApiException> { api.putChunk("u1", 0, "abcd".toByteArray()) }
        assertEquals(409, e.status)
        assertEquals(4L, e.received)
    }

    @Test fun uploadStatusForResume() {
        respond(200, """{"success": true, "received": 4, "size": 8, "name": "big.bin"}""") // uploads.status()
        val state = api.uploadStatus("u1")
        assertEquals(UploadState(received = 4, size = 8, name = "big.bin"), state)
        assertFalse(state.finished)
        assertEquals("/api/uploads/u1", request().url.encodedPath)
    }

    // docs/api.md §4 "Finished uploads are remembered for 7 days"; test_lost_final_reply_never_duplicates
    @Test fun finishedUploadAfterLostReply() {
        respond(200, """{"success": true, "received": 2345678, "size": 2345678, "name": "IMG_0001.jpg", "file": $fileJson}""")
        val state = api.uploadStatus("u1")
        assertTrue(state.finished)
        assertEquals(18L, state.file?.id)
    }

    @Test fun repeatedFinalChunkReturnsTheSameFile() {
        respond(200, """{"success": true, "received": 2345678, "size": 2345678, "name": "IMG_0001.jpg", "file": $fileJson}""")
        val state = api.putChunk("u1", 0, "abcd".toByteArray()) // any offset: nothing is written
        assertTrue(state.finished)
        assertEquals(18L, state.file?.id)
    }

    @Test fun finishedUploadDeletedSince() {
        respond(200, """{"success": true, "received": 6, "size": 6, "name": "IMG_1.jpg", "file": null}""")
        val state = api.uploadStatus("u1")
        assertTrue(state.finished) // done: don't upload again
        assertNull(state.file)
    }

    @Test fun uploadStillFinishing() {
        respond(200, """{"success": true, "received": 6, "size": 6, "name": "IMG_1.jpg"}""")
        val state = api.uploadStatus("u1")
        assertFalse(state.finished) // received == size but no "file" key: ask again shortly
        assertEquals(6L, state.received)
    }

    @Test fun goneUpload() {
        respond(404, """{"success": false, "error": "Upload not found."}""") // uploads._owned_upload
        val e = assertThrows<ApiException> { api.uploadStatus("gone") }
        assertEquals(404, e.status)
        assertNull(e.received)
    }

    @Test fun overQuota() {
        respond(507, """{"success": false, "error": "Not enough storage space: this would exceed your quota."}""") // test_quota_enforced_and_reserved
        val e = assertThrows<ApiException> { api.startUpload("big.bin", 11, null) }
        assertEquals(507, e.status)
    }

    @Test fun cancelUpload() {
        respond(200, """{"success": true}""")
        api.cancelUpload("u1")
        val req = request()
        assertEquals("DELETE", req.method)
        assertEquals("/api/uploads/u1", req.url.encodedPath)
    }

    // ---- play in another app (docs/api.md §3 "Stream link")

    @Test fun streamLink() {
        // files.py stream_link: expires_at is time.time() + …, a float
        respond(200, """{"success": true, "url": "http://cloud.lan/stream/abc/movie.mkv", "expires_at": 1796000000.53,
            "valid_hours": 24}""")
        assertEquals(StreamLink("http://cloud.lan/stream/abc/movie.mkv", 1796000000.53, 24), api.streamLink(18))
        val req = request()
        assertEquals("POST", req.method)
        assertEquals("/api/files/18/stream", req.url.encodedPath)
        assertEquals("Bearer tok-123", req.headers["Authorization"])

        respond(400, """{"success": false, "error": "Only video and audio files can be played in another app."}""")
        val e = assertThrows<ApiException> { api.streamLink(19) }
        assertEquals(400, e.status)
        assertEquals("Only video and audio files can be played in another app.", e.message)
        request()
        respond(404, """{"success": false, "error": "File not found."}""")
        assertEquals(404, assertThrows<ApiException> { api.streamLink(20) }.status)
    }
}
