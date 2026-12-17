package io.github.amirabbasjadidi.simplecloud.admin

import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.AppRelease
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody

// The admin endpoints (server docs/api.md §9, simplecloud/admin.py), on the shared ApiClient.

@Serializable
data class AdminUser(
    val id: Long,
    val username: String,
    val isAdmin: Boolean = false,
    val disabled: Boolean = false,
    val quotaBytes: Long? = null, // null = unlimited
    val usedBytes: Long = 0,
    val fileCount: Long = 0,
    val totpEnabled: Boolean = false,
    val mustChangePassword: Boolean = false,
    val isSelf: Boolean = false,
    val fetchUnlimited: Boolean = false,
    val driveEnabled: Boolean = false,
    val drivePasswordSet: Boolean = false,
)

@Serializable data class UserList(val users: List<AdminUser>)
@Serializable data class UserChanged(val temporaryPassword: String? = null)
@Serializable data class UserDeleted(val receiver: String? = null, val overQuota: Boolean = false)

@Serializable
data class ServerSettings(
    val fetchLimitMb: Long? = null, // null = no limit
    val fetchTimeoutMinutes: Long? = null,
    val driveAvailable: Boolean = false,
    val driveDefault: String = "manual", // all | manual
    val streamHours: Long = 24,
)

@Serializable
data class Event(
    val id: Long,
    val ts: Double,
    val event: String,
    val user: String? = null,
    val ip: String? = null,
    val details: JsonObject = JsonObject(emptyMap()),
)

/** One page; [eventTypes] and [users] (the filter choices) come with the first page only. */
@Serializable
data class Events(val events: List<Event>, val next: Long? = null, val eventTypes: List<String>? = null, val users: List<String>? = null)

@Serializable data class Disk(val total: Long, val used: Long, val free: Long, val cloud: Long, val other: Long, val freePct: Double = 0.0)

@Serializable
data class UserUsage(
    val id: Long, val username: String, val disabled: Boolean = false, val used: Long = 0, val fileCount: Long = 0,
    val quota: Long? = null, val pctQuota: Double? = null, val pctDisk: Double? = null, val pctCloud: Double? = null,
)

@Serializable
data class Allocation(
    val quotaTotal: Long, val capacity: Long, val available: Long,
    val unlimitedUsers: List<String> = emptyList(), val overAvailable: Boolean = false,
)

@Serializable data class LargeFile(val name: String, val size: Long, val createdAt: String, val owner: String)
@Serializable data class Archive(val name: String, val size: Long, val mtime: Double)

@Serializable
data class Backups(
    val folder: String, val writable: Boolean, val keep: Long = 0, val count: Long = 0,
    val archives: List<Archive> = emptyList(), val last: Double? = null, val ageHours: Double? = null,
    val timer: Boolean? = null, // null = not a systemd install
    val warnings: List<JsonObject> = emptyList(),
)

@Serializable
data class BackupRun(val id: Long, val status: String, val finishedAt: Double? = null, val path: String? = null, val error: String? = null) {
    val running get() = status == "running"
}

@Serializable data class RunHolder(val run: BackupRun? = null)

@Serializable
data class SystemStats(
    val disk: Disk,
    val users: List<UserUsage> = emptyList(),
    val allocation: Allocation,
    val largest: List<LargeFile> = emptyList(),
    val warnings: List<JsonObject> = emptyList(), // {code, …numbers}: worded by the app
    val generatedAt: Double = 0.0,
    val backups: Backups,
    val backupRun: BackupRun? = null,
)

/** An APK upload or GitHub fetch; [unchanged]: it was the current file already. */
@Serializable data class ApkInstalled(val app: AppRelease, val unchanged: Boolean = false)

fun ApiClient.users(): List<AdminUser> = get<UserList>("api/admin/users").users

/** [quotaMb] null = unlimited. 400 with an error for a taken name or a short password. */
fun ApiClient.createUser(username: String, password: String, isAdmin: Boolean, quotaMb: Long?, mustChangePassword: Boolean) {
    post<JsonObject>("api/admin/users", buildJsonObject {
        put("username", username); put("password", password); put("is_admin", isAdmin)
        put("quota_mb", quotaMb); put("must_change_password", mustChangePassword)
    })
}

/** Any of disabled, is_admin, quota_mb, fetch_unlimited, drive_enabled, reset_2fa, reset_password. */
fun ApiClient.updateUser(id: Long, change: JsonObject): UserChanged = send("PATCH", "api/admin/users/$id", change)

/** {} (no files), {files: delete}, {files: transfer, to} or {files: transfer, new_user: {…}}. */
fun ApiClient.deleteUser(id: Long, body: JsonObject): UserDeleted = send("DELETE", "api/admin/users/$id", body)

fun ApiClient.serverSettings(): ServerSettings = get("api/admin/settings")

fun ApiClient.saveServerSettings(change: JsonObject) {
    send<JsonObject>("PATCH", "api/admin/settings", change)
}

/** [from] (inclusive) and [to] (exclusive) are Unix seconds. */
fun ApiClient.events(user: String?, event: String?, query: String?, before: Long?, from: Long? = null, to: Long? = null): Events = get("api/admin/events") {
    user?.let { addQueryParameter("user", it) }
    event?.let { addQueryParameter("event", it) }
    query?.takeIf { it.isNotBlank() }?.let { addQueryParameter("q", it.trim()) }
    from?.let { addQueryParameter("from", it.toString()) }
    to?.let { addQueryParameter("to", it.toString()) }
    before?.let { addQueryParameter("before", it.toString()) }
}

fun ApiClient.system(): SystemStats = get("api/admin/system")

fun ApiClient.backupRun(): BackupRun? = get<RunHolder>("api/admin/backup").run

/** 202 with the run; 409 when one is running (its run in the error data) or the folder isn't writable. */
fun ApiClient.startBackup(): BackupRun? = post<RunHolder>("api/admin/backup", buildJsonObject {}).run

/** The normal app's APK, by hand. 409 `downgrade` for an older version: ask, then again with [force]. */
fun ApiClient.uploadApk(apk: RequestBody, fileName: String, force: Boolean): ApkInstalled = call(
    Request.Builder().url(url("api/admin/app/android")).post(
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("apk", fileName, apk)
            .apply { if (force) addFormDataPart("force", "1") }
            .build(),
    ),
)

/** The latest GitHub release's APK onto the server: the normal app's, or the admin app's ([admin]). */
fun ApiClient.apkFromGithub(admin: Boolean, force: Boolean): ApkInstalled =
    post(if (admin) "api/admin/app/admin/github" else "api/admin/app/android/github", buildJsonObject { put("force", force) })

/** [minVersion] like "1.0.1", or null for none. */
fun ApiClient.saveApkInfo(notesFa: String, notesEn: String, minVersion: String?): ApkInstalled =
    send("PATCH", "api/admin/app/android", buildJsonObject {
        put("notes", buildJsonObject { put("fa", notesFa); put("en", notesEn) })
        put("min_version_code", minVersion)
    })

val APK_TYPE = "application/vnd.android.package-archive".toMediaType()

/** 10001 → "1.0.1" (major*10000 + minor*100 + patch), as the web shows the minimum. */
fun versionText(code: Long): String = "${code / 10000}.${code / 100 % 100}.${code % 100}"
