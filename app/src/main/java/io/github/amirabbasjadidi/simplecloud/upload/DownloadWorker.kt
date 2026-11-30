package io.github.amirabbasjadidi.simplecloud.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.api.ServerText
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * "Save" downloads (a file, or a ZIP the server builds) into a document the user picked, in the
 * background like uploads: rows of the `uploads` table with `download` set, shown in Transfers. A file
 * continues from the last saved byte count (Range); a ZIP has no size and starts over.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val text = AppSettings.wrap(applicationContext)
    private val dao = AppDatabase.get(applicationContext).uploads()

    override suspend fun getForegroundInfo() = foregroundInfo(null, null)

    override suspend fun doWork(): Result {
        val session = Account.session.value ?: return Result.success()
        while (true) {
            val row = dao.nextDownload() ?: return Result.success()
            try {
                setForeground(foregroundInfo(row.name, null))
            } catch (_: IllegalStateException) {
                // Android 12+ may refuse a foreground service started from the background; it still runs.
            }
            if (!downloadOne(row, session)) return Result.retry()
        }
    }

    /** Thrown from the copy loop when the row was removed (cancelled). */
    private class Cancelled : RuntimeException()

    /** False: the network dropped; the next run continues. */
    private suspend fun downloadOne(start: UploadEntity, session: io.github.amirabbasjadidi.simplecloud.auth.Session): Boolean {
        var row = start.copy(state = UploadEntity.RUNNING, error = null)
        dao.update(row)
        val uri = row.uri.toUri()
        return try {
            withContext(Dispatchers.IO) {
                // [received] is only saved after those bytes are written, so it is the safe place to go on from
                // (the provider's own size for the document can lag while it is being written).
                var from = if (row.size > 0) row.received.coerceIn(0, row.size) else 0L
                session.api().download(row.source!!, from).use { response ->
                    // A read blocked on a dead connection ends at once when the work is stopped.
                    coroutineContext.job.invokeOnCompletion { response.close() }
                    if (from > 0 && response.code != 206) from = 0 // the whole file came back
                    val pfd = applicationContext.contentResolver.openFileDescriptor(uri, if (from > 0) "rw" else "wt")
                        ?: throw FileNotFoundException(row.uri)
                    pfd.use { FileOutputStream(it.fileDescriptor).use { out ->
                        out.channel.truncate(from) // drop anything written after the last saved point
                        out.channel.position(from)
                        val input = response.body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        var done = from
                        var lastSaved = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            // Stopped (network lost, cancelled)? Never write after that.
                            coroutineContext.ensureActive()
                            out.write(buffer, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastSaved > 1000) { // progress and the cancel check, once a second
                                lastSaved = now
                                if (dao.getNow(row.id) == null) throw Cancelled()
                                row = row.copy(received = done)
                                dao.updateNow(row)
                                notify(row.name, if (row.size > 0) done.toFloat() / row.size else null)
                            }
                        }
                        if (row.size > 0 && done != row.size) throw IOException("ended at $done of ${row.size}")
                        row = row.copy(received = done, size = if (row.size > 0) row.size else done)
                    } }
                }
            }
            dao.update(row.copy(state = UploadEntity.DONE, received = row.size))
            true
        } catch (_: Cancelled) {
            deletePartial(applicationContext, uri)
            true
        } catch (e: CancellationException) { // WorkManager stopped us (e.g. no network): continues on the next run
            withContext(NonCancellable) { if (dao.get(row.id) != null) dao.update(row.copy(state = UploadEntity.WAITING_NETWORK)) }
            throw e
        } catch (e: ApiException) {
            Account.handle(applicationContext, e)
            val message = withContext(Dispatchers.IO) {
                ServerText.translate(session.server.toHttpUrl(), e.message.orEmpty(), AppSettings.language(applicationContext))
            }
            dao.update(row.copy(state = UploadEntity.FAILED, error = message))
            !e.deviceRevoked
        } catch (e: FileNotFoundException) { // the document was deleted, or its permission is gone
            dao.update(row.copy(state = UploadEntity.FAILED, error = text.getString(R.string.save_target_gone)))
            true
        } catch (_: SecurityException) {
            dao.update(row.copy(state = UploadEntity.FAILED, error = text.getString(R.string.save_target_gone)))
            true
        } catch (e: IOException) { // network: keep what came, continue when it is back
            withContext(NonCancellable) { if (dao.get(row.id) != null) dao.update(row.copy(state = UploadEntity.WAITING_NETWORK)) }
            coroutineContext.ensureActive() // stopped by WorkManager: let it reschedule
            false
        }
    }

    private fun notify(name: String, progress: Float?) {
        applicationContext.getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, foregroundInfo(name, progress).notification)
    }

    private fun foregroundInfo(name: String?, progress: Float?): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(NotificationChannel(CHANNEL, text.getString(R.string.downloads_channel), NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(name ?: text.getString(R.string.downloads_channel))
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(applicationContext, 0,
                applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName), PendingIntent.FLAG_IMMUTABLE))
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 4 // 1, 2: uploads and backup; 3: app update

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) // a tap: start now
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("downloads", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }

        /**
         * Queue [path] (a `download_url`, or a ZIP path with [size] 0) into [uri], a document from
         * ACTION_CREATE_DOCUMENT; the write permission is kept so a restart can continue.
         */
        suspend fun add(context: Context, path: String, name: String, size: Long, uri: Uri) = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            AppDatabase.get(context).uploads().insert(UploadEntity(uri = uri.toString(), name = name, size = size,
                folderId = null, folderName = null, download = true, source = path))
            start(context)
        }

        /** A cancelled save leaves nothing behind. */
        fun deletePartial(context: Context, uri: Uri) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }
    }
}
