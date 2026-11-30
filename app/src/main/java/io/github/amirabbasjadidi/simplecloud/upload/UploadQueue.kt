package io.github.amirabbasjadidi.simplecloud.upload

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.provider.OpenableColumns
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Adding to, and managing, the transfer queue (the `uploads` table: UploadWorker, and DownloadWorker for saves). */
object UploadQueue {
    /**
     * Queue files picked with the system picker (ACTION_OPEN_DOCUMENT): the read permission is made
     * persistent, so the upload can continue after a restart. Returns how many were added.
     */
    suspend fun addPicked(context: Context, uris: List<Uri>, folderId: Long?, folderName: String?): Int = withContext(Dispatchers.IO) {
        val dao = AppDatabase.get(context).uploads()
        var added = 0
        for (uri in uris) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val (name, size) = describe(context, uri) ?: continue
            dao.insert(UploadEntity(uri = uri.toString(), name = name, size = size, folderId = folderId, folderName = folderName))
            added++
        }
        if (added > 0) UploadWorker.start(context)
        added
    }

    /**
     * Queue a file only readable now (e.g. shared from another app, whose permission ends with the
     * share): it is copied into the app's storage first and deleted once uploaded.
     */
    suspend fun addCopy(context: Context, uri: Uri, folderId: Long?, folderName: String?): Boolean = withContext(Dispatchers.IO) {
        val dao = AppDatabase.get(context).uploads()
        val (name, _) = describe(context, uri) ?: return@withContext false
        val dir = File(context.filesDir, "outbox").apply { mkdirs() }
        val copy = File.createTempFile("share", ".part", dir)
        try {
            context.contentResolver.openInputStream(uri)!!.use { input -> copy.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
            copy.delete()
            return@withContext false
        }
        dao.insert(UploadEntity(uri = Uri.fromFile(copy).toString(), name = name, size = copy.length(),
            folderId = folderId, folderName = folderName, ownCopy = true))
        UploadWorker.start(context)
        true
    }

    /** Cancel a queued or running upload: the row goes now; the server's partial upload is dropped too. */
    suspend fun cancel(context: Context, row: UploadEntity) = withContext(Dispatchers.IO) {
        AppDatabase.get(context).uploads().delete(row.id) // the worker notices between chunks
        if (row.download) DownloadWorker.deletePartial(context, row.uri.toUri())
        row.uploadId?.let { id -> runCatching { Account.call(context) { it.cancelUpload(id) } } }
        if (row.ownCopy) row.uri.toUri().path?.let { File(it).delete() }
    }

    suspend fun retry(context: Context, row: UploadEntity) {
        AppDatabase.get(context).uploads().update(row.copy(state = UploadEntity.QUEUED, error = null))
        if (row.download) DownloadWorker.start(context) else UploadWorker.start(context, backup = row.backup)
    }

    /** Remove a finished or failed row from the list (nothing on the server changes). */
    suspend fun remove(context: Context, row: UploadEntity) = withContext(Dispatchers.IO) {
        AppDatabase.get(context).uploads().delete(row.id)
        if (row.ownCopy) row.uri.toUri().path?.let { File(it).delete() }
    }

    suspend fun clearDone(context: Context) = AppDatabase.get(context).uploads().clearDone()

    /** Display name and size from the provider; null when unreadable. Size unknown -> measured by reading. */
    private fun describe(context: Context, uri: Uri): Pair<String, Long>? {
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        if (size < 0) size = runCatching {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) { val n = input.read(buffer); if (n < 0) break; total += n }
                total
            }
        }.getOrNull() ?: return null
        return (name ?: uri.lastPathSegment ?: "file") to size
    }
}
