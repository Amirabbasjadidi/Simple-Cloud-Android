package io.github.amirabbasjadidi.simplecloud.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// Shapes from the server's docs/api.md. JSON keys are snake_case (see ApiClient's Json config).
// Timestamps stay as the server sends them: created_at is UTC text, the others Unix seconds.

@Serializable
data class VersionInfo(val name: String, val api: Int)

/** The Android app on the server (docs/api.md §8). [notes]: "fa" / "en", either may be empty. */
@Serializable
data class AppRelease(
    val versionName: String,
    val versionCode: Long,
    val size: Long,
    val sha256: String,
    val downloadUrl: String,
    val notes: Map<String, String> = emptyMap(),
    val minVersionCode: Long? = null,
    val uploadedAt: Double? = null,
)

@Serializable
data class Device(val id: Long, val name: String)

@Serializable
data class User(val username: String, val isAdmin: Boolean)

@Serializable
data class Pairing(val token: String, val api: Int, val device: Device, val user: User)

@Serializable
data class Usage(val used: Long, val reserved: Long, val quota: Long? = null) // quota null = unlimited

@Serializable
data class Me(val username: String, val isAdmin: Boolean, val api: Int, val usage: Usage, val device: Device? = null)

@Serializable
data class Folder(val id: Long, val name: String, val parentId: Long? = null, val createdAt: String)

@Serializable
data class Crumb(val id: Long, val name: String)

@Serializable
data class FileItem(
    val id: Long,
    val name: String,
    val size: Long,
    val mimeType: String,
    val createdAt: String,
    val folderId: Long? = null,
    val previewKind: String? = null, // image | video | audio | pdf | text | null = download only
    val downloadUrl: String,
    val previewUrl: String,
    val thumb: String? = null, // ready | none | missing | null
    val thumbUrl: String,
    val uploadedBy: String? = null,
    val viaLink: Boolean = false,
    val streamable: Boolean = false, // video or audio: "Play in another app" (docs/api.md §3)
)

@Serializable
data class Listing(
    val folder: Folder? = null, // null at the root
    val breadcrumbs: List<Crumb> = emptyList(),
    val search: Boolean = false,
    val folders: List<Folder> = emptyList(),
    val files: List<FileItem> = emptyList(),
)

@Serializable
internal data class FolderList(val folders: List<Folder>)

@Serializable
internal data class FolderCreated(val folder: Folder)

/** A temporary play link that needs no sign-in (docs/api.md §3); never stored. [expiresAt] is Unix seconds. */
@Serializable
data class StreamLink(val url: String, val expiresAt: Double? = null, val validHours: Int? = null)

/** A file in the trash: [folder] is the path it came from ("" = My files); times are Unix seconds. */
@Serializable
data class TrashItem(
    val id: Long,
    val name: String,
    val size: Long,
    val mimeType: String,
    val deletedAt: Double,
    val purgeAt: Double,
    val folder: String = "",
)

/** [days] is TRASH_DAYS; servers before Phase 4 don't send it. */
@Serializable
data class Trash(val files: List<TrashItem> = emptyList(), val totalSize: Long = 0, val days: Int? = null)

@Serializable
data class Restored(val folderId: Long? = null, val name: String)

@Serializable
internal data class Emptied(val deleted: Int)

@Serializable
internal data class ItemsDeleted(val deletedFiles: Int)

@Serializable
internal data class ThumbStored(val thumb: String)

/** A share link for a file or a folder (docs/api.md §6); times are Unix seconds, null = never. */
@Serializable
data class Share(
    val id: Long,
    val kind: String, // file | folder
    val fileName: String = "",
    val url: String,
    val expiresAt: Double? = null,
    val hasPassword: Boolean = false,
    val maxDownloads: Int? = null,
    val downloadCount: Int = 0,
    val loginRequired: Boolean = false,
    val expired: Boolean = false,
)

/** An upload link: others upload into [folder] (its path, "" = My files). */
@Serializable
data class UploadLink(
    val id: Long,
    val url: String,
    val folder: String = "",
    val expiresAt: Double? = null,
    val hasPassword: Boolean = false,
    val loginRequired: Boolean = false,
    val maxFiles: Int? = null,
    val fileCount: Int = 0,
    val expired: Boolean = false,
)

@Serializable
internal data class ShareCreated(val share: Share)

@Serializable
internal data class ShareList(val shares: List<Share>)

@Serializable
internal data class LinkCreated(val link: UploadLink)

@Serializable
internal data class LinkList(val links: List<UploadLink>)

/** A server-side download (docs/api.md §7): status queued | running | done | failed | cancelled. */
@Serializable
data class FetchJob(
    val id: String,
    val url: String,
    val status: String,
    val doneBytes: Long = 0,
    val totalBytes: Long? = null,
    val fileId: Long? = null,
    val name: String? = null,
    val error: String? = null,
) {
    val active get() = status == "queued" || status == "running"
}

@Serializable
internal data class FetchJobs(val jobs: List<FetchJob>)

/** POST /api/uploads. A 0-byte file is complete at once: `file` is set. */
@Serializable
data class UploadStart(val uploadId: String, val chunkSize: Long, val received: Long, val file: FileItem? = null)

/**
 * PUT a chunk or GET the status: continue from `received`.
 * [finished] = the server reported the result: [file] is the stored file, or null if it was
 * deleted since (still done). `received == size` without [finished] = still finishing; ask again.
 * Finished uploads are remembered for 7 days (docs/api.md §4).
 */
@Serializable
data class UploadState(
    val received: Long,
    val size: Long? = null,
    val name: String? = null,
    val file: FileItem? = null,
    @Transient val finished: Boolean = false,
)
