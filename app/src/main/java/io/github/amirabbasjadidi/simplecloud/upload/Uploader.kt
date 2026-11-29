package io.github.amirabbasjadidi.simplecloud.upload

import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import java.io.EOFException
import java.io.InputStream

/** What has to survive a restart: the server's upload id and how far it got (docs/api.md §4). */
data class UploadProgress(val uploadId: String? = null, val chunkSize: Long = 0, val received: Long = 0)

sealed interface Outcome {
    /** Uploaded. [file] is null when it was uploaded but deleted on the server since (still done). */
    data class Done(val file: FileItem?) : Outcome

    /** The server has every byte but is still storing the file: ask again shortly. */
    data object Finishing : Outcome
}

/**
 * One attempt at a chunked, resumable upload: no Android, so every server answer is unit-tested.
 * Network failures are thrown (IOException) after [save] has recorded how far it got; the caller
 * retries later and continues from there. Server refusals (quota, size, …) are thrown as ApiException.
 */
class Uploader(
    private val api: ApiClient,
    private val name: String,
    private val size: Long,
    private val folderId: Long?,
    private val open: () -> InputStream,
) {
    fun run(start: UploadProgress, save: (UploadProgress) -> Unit, onProgress: (Long) -> Unit = {}): Outcome {
        var p = start
        while (true) {
            // Resume: where did the server get to? A lost reply to the last chunk shows up here as finished.
            if (p.uploadId != null) {
                try {
                    val state = api.uploadStatus(p.uploadId!!)
                    if (state.finished) return Outcome.Done(state.file)
                    if (state.received == size) return Outcome.Finishing
                    p = p.copy(received = state.received)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                    p = UploadProgress() // gone (cancelled or abandoned after 24 h): start over
                }
            }
            if (p.uploadId == null) {
                val started = api.startUpload(name, size, folderId)
                p = UploadProgress(started.uploadId, started.chunkSize, started.received)
                save(p)
                started.file?.let { return Outcome.Done(it) } // a 0-byte file is complete at once
            }
            save(p)
            onProgress(p.received)
            sendChunks(p, save, onProgress)?.let { return it }
            // A 409 or 404 mid-way: loop to ask the server again and continue from its answer.
        }
    }

    /** Sends from [p].received to the end. Returns the outcome, or null to re-sync with the server first. */
    private fun sendChunks(start: UploadProgress, save: (UploadProgress) -> Unit, onProgress: (Long) -> Unit): Outcome? {
        val uploadId = start.uploadId!!
        var received = start.received
        val buffer = ByteArray(start.chunkSize.coerceIn(1, Int.MAX_VALUE.toLong()).toInt())
        open().use { input ->
            input.skipFully(received)
            while (true) {
                val n = input.readUpTo(buffer, minOf(buffer.size.toLong(), size - received).toInt())
                if (n == 0 && received < size) throw EOFException("the file is shorter than when it was queued")
                val state = try {
                    api.putChunk(uploadId, received, buffer, n)
                } catch (e: ApiException) {
                    when (e.status) {
                        409 -> { save(start.copy(received = e.received ?: received)); return null } // wrong offset
                        404 -> return null // the upload is gone; the status check starts over
                        else -> throw e
                    }
                }
                if (state.finished) return Outcome.Done(state.file)
                received = state.received
                save(start.copy(received = received))
                onProgress(received)
                if (received >= size) return Outcome.Finishing
            }
        }
    }
}

private fun InputStream.skipFully(n: Long) {
    var left = n
    while (left > 0) {
        val skipped = skip(left)
        if (skipped > 0) left -= skipped else if (read() == -1) throw EOFException("can't skip to $n") else left--
    }
}

/** Reads until [max] bytes or the end of the stream (a content Uri's stream may return short reads). */
private fun InputStream.readUpTo(buffer: ByteArray, max: Int): Int {
    var total = 0
    while (total < max) {
        val n = read(buffer, total, max - total)
        if (n < 0) break
        total += n
    }
    return total
}
