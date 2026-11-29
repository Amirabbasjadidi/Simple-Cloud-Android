package io.github.amirabbasjadidi.simplecloud.upload

import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The resume logic against the server's answers (docs/api.md §4, tests/test_uploads.py with
 * CHUNK_SIZE = 4). The fake server below is driven per test with exact JSON bodies.
 */
class UploaderTest {
    private val server = MockWebServer()
    private lateinit var api: ApiClient
    private val data = "abcdefghij".toByteArray() // 10 bytes = chunks of 4, 4, 2
    private val saved = mutableListOf<UploadProgress>()

    private val fileJson = """{"id": 18, "name": "a.bin", "size": 10, "mime_type": "application/octet-stream",
        "created_at": "2026-11-28 09:12:00", "folder_id": null, "preview_kind": null, "download_url": "/files/18/download",
        "preview_url": "/files/18/preview", "thumb": null, "thumb_url": "/files/18/thumb", "uploaded_by": null, "via_link": false}"""

    @Before fun setUp() {
        server.start()
        val http = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()
        api = ApiClient(server.url("/"), "tok", http)
    }

    @After fun tearDown() = server.close()

    private fun respond(code: Int, body: String) =
        server.enqueue(MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build())

    private fun uploader() = Uploader(api, "a.bin", data.size.toLong(), folderId = 3) { ByteArrayInputStream(data) }

    /** The bytes the server received in PUTs, in order, and their offsets. */
    private fun sentChunks(): List<Pair<Long, String>> {
        val out = mutableListOf<Pair<Long, String>>()
        while (server.requestCount > 0) {
            val r = server.takeRequest(100, TimeUnit.MILLISECONDS) ?: break
            if (r.method == "PUT") out += r.url.queryParameter("offset")!!.toLong() to r.body!!.utf8()
        }
        return out
    }

    @Test fun freshUploadInChunks() {
        respond(200, """{"success": true, "upload_id": "u1", "chunk_size": 4, "received": 0}""")
        respond(200, """{"success": true, "received": 4}""")
        respond(200, """{"success": true, "received": 8}""")
        respond(200, """{"success": true, "received": 10, "file": $fileJson}""")
        val out = uploader().run(UploadProgress(), { saved += it })
        assertEquals(18L, (out as Outcome.Done).file?.id)
        assertEquals(listOf(0L to "abcd", 4L to "efgh", 8L to "ij"), sentChunks())
        assertEquals(UploadProgress("u1", 4, 8), saved.last()) // persisted after each chunk
    }

    @Test fun resumesWhereTheServerGot() {
        // After a restart: the app had saved received = 4, the server actually has 8.
        respond(200, """{"success": true, "received": 8, "size": 10, "name": "a.bin"}""")
        respond(200, """{"success": true, "received": 10, "file": $fileJson}""")
        val out = uploader().run(UploadProgress("u1", 4, 4), { saved += it })
        assertTrue(out is Outcome.Done)
        assertEquals(listOf(8L to "ij"), sentChunks())
    }

    @Test fun wrongOffsetContinuesFromTheServersCount() {
        respond(200, """{"success": true, "received": 0, "size": 10, "name": "a.bin"}""")
        respond(409, """{"success": false, "error": "Unexpected offset.", "received": 4}""") // test_resume_after_interruption
        respond(200, """{"success": true, "received": 4, "size": 10, "name": "a.bin"}""")
        respond(200, """{"success": true, "received": 8}""")
        respond(200, """{"success": true, "received": 10, "file": $fileJson}""")
        val out = uploader().run(UploadProgress("u1", 4, 0), { saved += it })
        assertTrue(out is Outcome.Done)
        assertEquals(listOf(0L to "abcd", 4L to "efgh", 8L to "ij"), sentChunks())
    }

    @Test fun lostFinalReplyNeverUploadsTwice() {
        // The last chunk reached the server but its reply was lost: on resume the server says finished.
        respond(200, """{"success": true, "received": 10, "size": 10, "name": "a.bin", "file": $fileJson}""")
        val out = uploader().run(UploadProgress("u1", 4, 8), { saved += it })
        assertEquals(18L, (out as Outcome.Done).file?.id)
        assertEquals(emptyList<Pair<Long, String>>(), sentChunks()) // nothing sent again
    }

    @Test fun finishedButDeletedSinceIsDone() {
        respond(200, """{"success": true, "received": 10, "size": 10, "name": "a.bin", "file": null}""")
        val out = uploader().run(UploadProgress("u1", 4, 8), { saved += it })
        assertTrue(out is Outcome.Done)
        assertNull((out as Outcome.Done).file)
    }

    @Test fun stillFinishingAsksAgainLater() {
        respond(200, """{"success": true, "received": 10, "size": 10, "name": "a.bin"}""")
        assertEquals(Outcome.Finishing, uploader().run(UploadProgress("u1", 4, 8), { saved += it }))
    }

    @Test fun goneUploadStartsOver() {
        respond(404, """{"success": false, "error": "Upload not found."}""") // abandoned after 24 h
        respond(200, """{"success": true, "upload_id": "u2", "chunk_size": 8, "received": 0}""")
        respond(200, """{"success": true, "received": 8}""")
        respond(200, """{"success": true, "received": 10, "file": $fileJson}""")
        val out = uploader().run(UploadProgress("u1", 4, 4), { saved += it })
        assertTrue(out is Outcome.Done)
        assertEquals(listOf(0L to "abcdefgh", 8L to "ij"), sentChunks())
        assertEquals("u2", saved.last().uploadId)
    }

    @Test fun networkDropKeepsProgressForTheNextAttempt() {
        respond(200, """{"success": true, "upload_id": "u1", "chunk_size": 4, "received": 0}""")
        respond(200, """{"success": true, "received": 4}""")
        server.enqueue(MockResponse.Builder().code(200).bodyDelay(5, TimeUnit.SECONDS).body("{}").build()) // times out
        try {
            uploader().run(UploadProgress(), { saved += it })
            fail("expected a network error")
        } catch (_: IOException) {
        }
        assertEquals(UploadProgress("u1", 4, 4), saved.last()) // the next attempt asks the server and resumes
    }

    @Test fun emptyFileCompletesOnStart() {
        respond(200, """{"success": true, "upload_id": "u0", "chunk_size": 4, "received": 0, "file": $fileJson}""")
        val out = Uploader(api, "empty", 0, null) { ByteArrayInputStream(ByteArray(0)) }.run(UploadProgress(), { saved += it })
        assertTrue(out is Outcome.Done)
        assertEquals(emptyList<Pair<Long, String>>(), sentChunks())
    }

    @Test fun overQuotaIsAServerRefusal() {
        respond(507, """{"success": false, "error": "Not enough storage space: this would exceed your quota."}""")
        try {
            uploader().run(UploadProgress(), { saved += it })
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(507, e.status)
        }
    }

    @Test fun sendsTheWholeFileByteForByte() {
        val big = ByteArray(10_000) { (it * 31).toByte() }
        respond(200, """{"success": true, "upload_id": "u1", "chunk_size": 4096, "received": 0}""")
        respond(200, """{"success": true, "received": 4096}""")
        respond(200, """{"success": true, "received": 8192}""")
        respond(200, """{"success": true, "received": 10000, "file": $fileJson}""")
        Uploader(api, "big", big.size.toLong(), null) { ByteArrayInputStream(big) }.run(UploadProgress(), { saved += it })
        val got = ByteArrayOutputStream()
        while (true) {
            val r = server.takeRequest(100, TimeUnit.MILLISECONDS) ?: break
            if (r.method == "PUT") got.write(r.body!!.toByteArray())
        }
        assertArrayEquals(big, got.toByteArray())
    }
}
