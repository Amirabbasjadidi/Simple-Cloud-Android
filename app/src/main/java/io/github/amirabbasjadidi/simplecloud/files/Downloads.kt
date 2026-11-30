package io.github.amirabbasjadidi.simplecloud.files

import android.content.Context
import android.net.Uri
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.coroutines.coroutineContext

/**
 * Downloads for "open" and "save". They run while the app is open (the progress dialog can cancel them).
 * shortcut: not resumable and not in the background; move to WorkManager if large downloads matter.
 */
object Downloads {
    /** For opening in another app: cache/open/<id>/<name>; reused when already complete. */
    suspend fun toCache(context: Context, file: FileItem, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "open/${file.id}").apply { mkdirs() }
        val target = File(dir, file.name.replace('/', '_'))
        if (target.length() == file.size) return@withContext target
        val part = File(dir, ".part")
        try {
            part.outputStream().use { copy(context, file.downloadUrl, file.size, it, onProgress) }
            if (!part.renameTo(target)) throw IOException("rename failed")
        } finally {
            part.delete()
        }
        target
    }

    /**
     * "Save": [path] (a `download_url` or a ZIP path) into a file the user picked (ACTION_CREATE_DOCUMENT);
     * a cancelled or failed save leaves nothing behind. [size] 0 = unknown (no progress).
     */
    suspend fun toUri(context: Context, path: String, size: Long, uri: Uri, onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        try {
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("can't write $uri")
            out.use { copy(context, path, size, it, onProgress) }
        } catch (e: Throwable) {
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw e
        }
    }

    internal suspend fun copy(context: Context, path: String, size: Long, out: OutputStream, onProgress: (Float) -> Unit) {
        Account.call(context) { it.download(path) }.use { response ->
            val input = response.body.byteStream()
            val buffer = ByteArray(64 * 1024)
            var done = 0L
            while (true) {
                coroutineContext.ensureActive() // cancel from the dialog
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                done += n
                if (size > 0) onProgress((done.toFloat() / size).coerceAtMost(1f))
            }
        }
    }
}
