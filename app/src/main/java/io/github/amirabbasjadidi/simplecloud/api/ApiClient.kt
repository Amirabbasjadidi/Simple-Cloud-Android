package io.github.amirabbasjadidi.simplecloud.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.serializer
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * A non-2xx answer from the server: `{"success": false, "error": "<English message>", …}`.
 * Network failures are plain IOExceptions instead (retry later); this one means the server said no.
 */
class ApiException(
    val status: Int,
    message: String,
    /** 401: the user signed this device out on the website. Clear the token and pair again. */
    val deviceRevoked: Boolean = false,
    /** 403: the account is disabled. Keep the token; tell the user to contact the admin. */
    val accountDisabled: Boolean = false,
    /** 409 on a chunk: the server already has this many bytes; continue from here. */
    val received: Long? = null,
    /** 400 on pairing: the code is for the other app (normal vs admin); it stays valid there. */
    val wrongApp: Boolean = false,
    /** 403 to the admin app: the account is no longer an admin. Show it and offer to disconnect. */
    val notAdmin: Boolean = false,
    /** The whole error body, for fields only one endpoint sends (e.g. 409 `downgrade`). */
    val data: JsonObject? = null,
) : Exception(message)

/**
 * The Simple Cloud HTTP API (server repo: docs/api.md). Blocking calls: run them off the main thread.
 * [baseUrl] is the server root, e.g. http://cloud.lan/ ; [token] is null only for the calls made
 * before pairing.
 */
class ApiClient(
    private val baseUrl: HttpUrl,
    @PublishedApi internal val token: String? = null,
    @PublishedApi internal val http: OkHttpClient = defaultHttp,
) {
    // ---- pairing (no token)

    fun version(): VersionInfo = get("api/version")

    /** [admin]: the admin app redeems an admin code (docs/api.md §9); the normal app sends no "admin" field. */
    fun pair(code: String, deviceName: String, appVersion: String, admin: Boolean = false): Pairing =
        post("api/devices/pair", buildJsonObject {
            put("code", code); put("name", deviceName); put("platform", "android"); put("app_version", appVersion)
            if (admin) put("admin", true)
        })

    /**
     * The app on the server; null when none was uploaded. The normal app's needs no auth (sent with the
     * token when there is one); the admin app's own ([admin]) needs the admin token (docs/api.md §9).
     */
    fun appRelease(admin: Boolean = false): AppRelease? = try {
        get(if (admin) "api/admin/app/admin" else "api/app/android")
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

    /** The server's translation catalog, English message → [lang] ("fa"); "en" gives an empty map. */
    fun translations(lang: String): Map<String, String> = get("api/i18n/$lang")

    // ---- account and browsing

    fun me(): Me = get("api/me")

    /** Bytes used (trash included), reserved by unfinished uploads, and the quota (null = none). */
    fun usage(): Usage = get("api/usage")

    /** The device signs itself out (docs/api.md §1); afterwards the token gets 401 device_revoked. */
    fun signOut() {
        call<JsonObject>(Request.Builder().url(url("api/devices/me")).delete())
    }

    /** One folder (null = root), or a search across all folders when [query] is set. */
    fun files(folderId: Long? = null, query: String? = null, sort: String = "date", order: String? = null): Listing =
        get("api/files") {
            if (query.isNullOrBlank()) addQueryParameter("folder", folderId?.toString() ?: "root")
            else addQueryParameter("q", query)
            addQueryParameter("sort", sort)
            if (order != null) addQueryParameter("order", order)
        }

    fun folders(): List<Folder> = get<FolderList>("api/folders").folders

    /** New folder ([parentId] null = root). 409 if the name exists there. */
    fun createFolder(name: String, parentId: Long?): Folder =
        post<FolderCreated>("api/folders", buildJsonObject { put("name", name); put("parent_id", parentId) }).folder

    // Rename / move (docs/api.md §3). 409 if the name is taken there; a null folder is the root.
    fun renameFile(id: Long, name: String) = patch("api/files/$id", buildJsonObject { put("name", name) })
    fun moveFile(id: Long, folderId: Long?) = patch("api/files/$id", buildJsonObject { put("folder_id", folderId) })
    fun renameFolder(id: Long, name: String) = patch("api/folders/$id", buildJsonObject { put("name", name) })
    fun moveFolder(id: Long, parentId: Long?) = patch("api/folders/$id", buildJsonObject { put("parent_id", parentId) })

    // ---- trash (docs/api.md §3, §5)

    /** To the trash (restorable until its purge date). */
    fun deleteFile(id: Long) = delete("api/files/$id")

    /** The folder and its subfolders are removed; their files go to the trash. */
    fun deleteFolder(id: Long) = delete("api/folders/$id")

    /** Several at once: files to the trash, folders removed (their files to the trash). Returns how many files. */
    fun deleteItems(files: List<Long>, folders: List<Long>): Int = post<ItemsDeleted>("api/items/delete", buildJsonObject {
        put("files", JsonArray(files.map(::JsonPrimitive)))
        put("folders", JsonArray(folders.map(::JsonPrimitive)))
    }).deletedFiles

    fun trash(): Trash = get("api/trash")

    /** Back where it was (the root if that folder is gone; renamed on a clash). */
    fun restore(id: Long): Restored = post("api/trash/$id/restore", buildJsonObject {})

    fun deleteForever(id: Long) = delete("api/trash/$id")

    /** Returns how many files were deleted. */
    fun emptyTrash(): Int = call<Emptied>(Request.Builder().url(url("api/trash")).delete()).deleted

    /**
     * GET a file's bytes: [path] is a `download_url` / `preview_url` from a listing (relative to the
     * server). [from] > 0 asks for the rest only (`Range`, docs/api.md §3). The caller closes the response.
     */
    fun download(path: String, from: Long = 0): Response {
        val request = Request.Builder().url(baseUrl.resolve(path) ?: throw IllegalArgumentException(path))
        if (token != null) request.header("Authorization", "Bearer $token")
        if (from > 0) request.header("Range", "bytes=$from-")
        val response = http.newCall(request.build()).execute()
        if (!response.isSuccessful) {
            val text = response.use { it.body.string() }
            throw error(response, text)
        }
        return response
    }

    /**
     * Stores a thumbnail drawn on the phone for a PDF or video (page 1 / a frame): a JPEG of at most
     * 300 KB, or empty = "nothing to show" so nobody tries again. Returns the new `thumb` (ready / none).
     */
    fun putThumb(fileId: Long, jpeg: ByteArray): String =
        call<ThumbStored>(Request.Builder().url(url("files/$fileId/thumb")).put(jpeg.toRequestBody(JPEG))).thumb

    /** A fresh play link for another app (video/audio only: 400 otherwise, 404 if the file is gone). */
    fun streamLink(id: Long): StreamLink = post("api/files/$id/stream", buildJsonObject {})

    // ---- share links and upload links (docs/api.md §6); null options = none

    /** A link to a file ([folder] false) or a whole folder. */
    fun createShare(id: Long, folder: Boolean, expiresHours: Int?, password: String, maxDownloads: Int?, loginRequired: Boolean): Share =
        post<ShareCreated>("api/${if (folder) "folders" else "files"}/$id/shares", buildJsonObject {
            put("expires_hours", expiresHours); put("password", password)
            put("max_downloads", maxDownloads); put("login_required", loginRequired)
        }).share

    /** All share links, or those of one file / folder. */
    fun shares(id: Long? = null, folder: Boolean = false): List<Share> = get<ShareList>("api/shares") {
        if (id != null) addQueryParameter(if (folder) "folder_id" else "file_id", id.toString())
    }.shares

    fun revokeShare(id: Long) = delete("api/shares/$id")

    /** Others upload into [folderId] (null = My files). */
    fun createUploadLink(folderId: Long?, expiresHours: Int?, password: String, maxFiles: Int?, loginRequired: Boolean): UploadLink =
        post<LinkCreated>("api/upload-links", buildJsonObject {
            put("folder_id", folderId); put("expires_hours", expiresHours); put("password", password)
            put("max_files", maxFiles); put("login_required", loginRequired)
        }).link

    /** All upload links ([all]), or those of one folder (null = My files). */
    fun uploadLinks(folderId: Long? = null, all: Boolean = false): List<UploadLink> = get<LinkList>("api/upload-links") {
        if (!all) addQueryParameter("folder_id", folderId?.toString() ?: "root")
    }.links

    fun revokeUploadLink(id: Long) = delete("api/upload-links/$id")

    // ---- fetch from URL (docs/api.md §7): the server downloads in the background

    fun startFetch(urls: List<String>, folderId: Long?): List<FetchJob> = post<FetchJobs>("api/fetch", buildJsonObject {
        put("urls", JsonArray(urls.map(::JsonPrimitive))); put("folder_id", folderId)
    }).jobs

    fun fetchJobs(): List<FetchJob> = get<FetchJobs>("api/fetch").jobs

    /** Cancels a running job, or dismisses a finished one. */
    fun deleteFetch(id: String) = delete("api/fetch/$id")

    // ---- chunked, resumable uploads

    fun startUpload(name: String, size: Long, folderId: Long?): UploadStart =
        post("api/uploads", buildJsonObject { put("name", name); put("size", size); put("folder_id", folderId) })

    /**
     * Sends `bytes[0 until length]` at [offset]. Returns the new `received` (and `file` when complete).
     * A wrong offset throws [ApiException] with status 409 and `received` = where to continue.
     */
    fun putChunk(uploadId: String, offset: Long, bytes: ByteArray, length: Int = bytes.size): UploadState =
        uploadState(call(Request.Builder()
            .url(url("api/uploads/$uploadId") { addQueryParameter("offset", offset.toString()) })
            .put(bytes.toRequestBody(OCTET_STREAM, 0, length))))

    /** Where to resume. 404 = the upload is gone (cancelled or abandoned): start over. */
    fun uploadStatus(uploadId: String): UploadState = uploadState(get("api/uploads/$uploadId"))

    // "file": null (deleted since) and no "file" key (still finishing) mean different things.
    private fun uploadState(obj: JsonObject) =
        json.decodeFromJsonElement(UploadState.serializer(), obj).copy(finished = "file" in obj)

    fun cancelUpload(uploadId: String) {
        call<JsonObject>(Request.Builder().url(url("api/uploads/$uploadId")).delete())
    }

    // ---- plumbing

    // internal: the admin app's calls (src/admin) are extensions built on these.
    @PublishedApi internal fun url(path: String, query: HttpUrl.Builder.() -> Unit = {}): HttpUrl =
        baseUrl.newBuilder().addPathSegments(path).apply(query).build()

    internal inline fun <reified T> get(path: String, noinline query: HttpUrl.Builder.() -> Unit = {}): T =
        call(Request.Builder().url(url(path, query)).get())

    internal inline fun <reified T> post(path: String, body: JsonObject): T =
        call(Request.Builder().url(url(path)).post(body.toString().toRequestBody(JSON)))

    /** Any method with a JSON body (PATCH, DELETE with a body…), decoding the answer. */
    internal inline fun <reified T> send(method: String, path: String, body: JsonObject): T =
        call(Request.Builder().url(url(path)).method(method, body.toString().toRequestBody(JSON)))

    private fun delete(path: String) {
        call<JsonObject>(Request.Builder().url(url(path)).delete())
    }

    private fun patch(path: String, body: JsonObject) {
        call<JsonObject>(Request.Builder().url(url(path)).patch(body.toString().toRequestBody(JSON)))
    }

    internal inline fun <reified T> call(request: Request.Builder): T {
        if (token != null) request.header("Authorization", "Bearer $token")
        http.newCall(request.build()).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) throw error(response, text)
            return json.decodeFromString(serializer<T>(), text)
        }
    }

    @PublishedApi internal fun error(response: Response, text: String): ApiException {
        // Some errors (e.g. a plain 404 on a download URL) are HTML, not JSON.
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        fun field(name: String) = obj?.get(name)?.jsonPrimitive
        return ApiException(
            status = response.code,
            message = field("error")?.contentOrNull ?: "HTTP ${response.code}",
            deviceRevoked = field("device_revoked")?.booleanOrNull == true,
            accountDisabled = field("account_disabled")?.booleanOrNull == true,
            received = field("received")?.longOrNull,
            wrongApp = field("wrong_app")?.booleanOrNull == true,
            notAdmin = field("not_admin")?.booleanOrNull == true,
            data = obj,
        )
    }

    companion object {
        /** `GET /files/zip` path for [download] (streamed, no size, no resume). */
        fun zipPath(files: List<Long>, folders: List<Long>): String =
            "/files/zip?files=${files.joinToString(",")}&folders=${folders.joinToString(",")}"

        @OptIn(ExperimentalSerializationApi::class)
        internal val json = Json {
            ignoreUnknownKeys = true // the server may add fields
            coerceInputValues = true // a null where a default exists (e.g. the admin APK's "notes") takes the default
            namingStrategy = JsonNamingStrategy.SnakeCase
        }
        @PublishedApi internal val JSON = "application/json".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
        private val JPEG = "image/jpeg".toMediaType()

        private val defaultHttp = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)  // the server writes a whole chunk before answering
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()

    }
}
