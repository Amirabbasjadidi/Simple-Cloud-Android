package io.github.amirabbasjadidi.simplecloud

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

/**
 * Test tooling for the real-phone backup test, run by hand with the phone's own pairing:
 *
 *   adb shell am instrument -w -e class io.github.amirabbasjadidi.simplecloud.BackupTestFolder#report \
 *       -e folder SimpleCloudTest io.github.amirabbasjadidi.simplecloud.test/androidx.test.runner.AndroidJUnitRunner
 *   (#cleanup instead of #report deletes the test folder, then its files from the trash)
 *
 * Safety: it only looks in a root folder with exactly that name, only touches files named TEST_backup…,
 * and deletes the folder itself only if nothing else is left in it.
 */
@RunWith(AndroidJUnit4::class)
class BackupTestFolder {
    private val args = InstrumentationRegistry.getArguments()
    private val folderName = args.getString("folder") ?: "SimpleCloudTest"
    private val session = Account.session.value
    private val http = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    private fun call(method: String, path: String): JsonObject {
        val s = assertNotNullSession()
        val request = Request.Builder().url(s.server.trimEnd('/') + path).header("Authorization", "Bearer ${s.token}")
            .method(method, null).build()
        http.newCall(request).execute().use { r ->
            val body = r.body.string()
            assertTrue("$method $path -> ${r.code} $body", r.isSuccessful)
            return json.parseToJsonElement(body.ifBlank { "{}" }).jsonObject
        }
    }

    private fun assertNotNullSession() = session.also { assertNotNull("the app is not paired", it) }!!

    /** The test folder's id, its TEST_backup… files, and how many other files it holds (never touched). */
    private fun testFolder(): Triple<Long, List<JsonObject>, Int>? {
        val folder = call("GET", "/api/folders")["folders"]!!.jsonArray.map { it.jsonObject }
            .singleOrNull { it["name"]!!.jsonPrimitive.content == folderName && it["parent_id"].toString() == "null" } ?: return null
        val id = folder["id"]!!.jsonPrimitive.long
        val listing = call("GET", "/api/files?folder=$id&sort=name&order=asc")
        assertTrue("the test folder has subfolders; not touching it", listing["folders"]!!.jsonArray.isEmpty())
        val (files, others) = listing["files"]!!.jsonArray.map { it.jsonObject }
            .partition { it["name"]!!.jsonPrimitive.content.startsWith("TEST_backup") }
        return Triple(id, files, others.size)
    }

    /** Prints each file with its size and the MD5 of what the server stores (downloaded). */
    @Test fun report() {
        val (_, files, others) = testFolder() ?: run { println("REPORT no folder '$folderName'"); return }
        val s = assertNotNullSession()
        println("REPORT ${files.size} test files in '$folderName' (+$others other files, not touched)")
        for (f in files) {
            val request = Request.Builder().url(s.server.trimEnd('/') + f["download_url"]!!.jsonPrimitive.content)
                .header("Authorization", "Bearer ${s.token}").build()
            val md5 = http.newCall(request).execute().use { r ->
                val digest = MessageDigest.getInstance("MD5")
                r.body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            println("REPORT ${f["name"]!!.jsonPrimitive.content} ${f["size"]} $md5")
        }
    }

    /** Deletes the TEST_backup… files (to the trash, then from it), then the folder if it is empty. */
    @Test fun cleanup() {
        val (id, files, others) = testFolder() ?: run { println("CLEANUP no folder '$folderName'"); return }
        val names = files.map { it["name"]!!.jsonPrimitive.content }.toSet()
        files.forEach { call("DELETE", "/api/files/${it["id"]!!.jsonPrimitive.long}") }
        if (others == 0) call("DELETE", "/api/folders/$id")
        val trash = call("GET", "/api/trash")["files"]!!.jsonArray.map { it.jsonObject }
        var purged = 0
        for (t in trash) {
            val name = t["name"]!!.jsonPrimitive.content
            if (name in names && name.startsWith("TEST_backup") && t["folder"]!!.jsonPrimitive.content == folderName) {
                call("DELETE", "/api/trash/${t["id"]!!.jsonPrimitive.long}")
                purged++
            }
        }
        println("CLEANUP deleted ${files.size} test files, purged $purged from the trash; folder " +
            if (others == 0) "deleted" else "kept ($others other files in it)")
    }
}
