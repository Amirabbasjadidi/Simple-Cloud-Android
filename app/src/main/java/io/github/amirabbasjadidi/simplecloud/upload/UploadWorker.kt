package io.github.amirabbasjadidi.simplecloud.upload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import androidx.core.app.NotificationCompat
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The upload queue: one unique job uploads every queued row of the `uploads` table, one at a time,
 * resuming each from what the server already has. It survives the app being closed and the phone
 * restarting (WorkManager), runs as a foreground service with a progress notification when Android
 * allows it, and waits for a network. A dropped connection ends the run with "retry": the next run
 * continues from the saved progress.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    // Strings in the app's own language, even if it changed after the process started.
    private val text = AppSettings.wrap(applicationContext)
    private val dao = AppDatabase.get(applicationContext).uploads()

    override suspend fun getForegroundInfo() = foregroundInfo(null, 0f, 0)

    override suspend fun doWork(): Result {
        val session = Account.session.value ?: return Result.success() // not paired: nothing can be sent
        while (true) {
            val row = dao.nextQueued() ?: return Result.success()
            val left = dao.countQueued()
            try {
                setForeground(foregroundInfo(row.name, row.received.fraction(row.size), left))
            } catch (_: IllegalStateException) {
                // Android 12+ may refuse a foreground service started from the background; the upload still runs.
            }
            when (uploadOne(row, session, left)) {
                Step.NEXT -> {}
                Step.RETRY_LATER -> return Result.retry()
            }
        }
    }

    private enum class Step { NEXT, RETRY_LATER }

    /** Thrown from the progress callback when the row was removed (cancelled) while uploading. */
    private class Cancelled : RuntimeException()

    private suspend fun uploadOne(start: UploadEntity, session: io.github.amirabbasjadidi.simplecloud.auth.Session, left: Int): Step {
        var row = start.copy(state = UploadEntity.RUNNING, error = null)
        dao.update(row)
        val uploader = Uploader(session.api(), row.name, row.size, row.folderId) {
            applicationContext.contentResolver.openInputStream(row.uri.toUri()) ?: throw FileNotFoundException(row.uri)
        }
        var lastNotified = 0L
        return try {
            val outcome = withContext(Dispatchers.IO) {
                uploader.run(
                    row.progress,
                    save = { p ->
                        if (dao.getNow(row.id) == null) throw Cancelled()
                        row = row.copy(uploadId = p.uploadId, chunkSize = p.chunkSize, received = p.received)
                        dao.updateNow(row)
                    },
                    onProgress = { received ->
                        val now = System.currentTimeMillis()
                        if (now - lastNotified > 1000) { // at most once a second
                            lastNotified = now
                            notify(foregroundInfo(row.name, received.fraction(row.size), left).notification)
                        }
                    },
                )
            }
            when (outcome) {
                is Outcome.Done -> {
                    dao.update(row.copy(state = UploadEntity.DONE, received = row.size, fileId = outcome.file?.id))
                    if (row.ownCopy) File(row.uri.toUri().path!!).delete()
                    finishedEvents.tryEmit(row.folderId)
                    Step.NEXT
                }
                Outcome.Finishing -> {
                    dao.update(row.copy(state = UploadEntity.QUEUED))
                    Step.RETRY_LATER
                }
            }
        } catch (_: Cancelled) {
            row.uploadId?.let { id -> runCatching { withContext(Dispatchers.IO) { session.api().cancelUpload(id) } } }
            Step.NEXT
        } catch (e: ApiException) {
            Account.handle(applicationContext, e) // a revoked device goes back to pairing
            val message = withContext(Dispatchers.IO) {
                ServerText.translate(session.server.toHttpUrl(), e.message.orEmpty(), AppSettings.language(applicationContext))
            }
            dao.update(row.copy(state = UploadEntity.FAILED, error = message))
            if (e.deviceRevoked) Step.RETRY_LATER else Step.NEXT
        } catch (e: IOException) {
            if (e is FileNotFoundException || e is EOFException) {
                dao.update(row.copy(state = UploadEntity.FAILED, error = text.getString(R.string.file_gone)))
                Step.NEXT
            } else { // network: keep the progress, try again when the network is back
                dao.update(row.copy(state = UploadEntity.WAITING_NETWORK))
                Step.RETRY_LATER
            }
        } catch (_: SecurityException) { // the read permission for this file was taken back
            dao.update(row.copy(state = UploadEntity.FAILED, error = text.getString(R.string.file_gone)))
            Step.NEXT
        }
    }

    private fun Long.fraction(total: Long) = if (total > 0) (toFloat() / total).coerceIn(0f, 1f) else 0f

    private fun notify(notification: Notification) {
        applicationContext.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
    }

    private fun foregroundInfo(name: String?, progress: Float, left: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager?.createNotificationChannel(
            NotificationChannel(CHANNEL, text.getString(R.string.upload_queue), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_upload)
            .setContentTitle(name ?: text.getString(R.string.upload_queue))
            .setContentText(text.resources.getQuantityString(R.plurals.files_in_queue, left, left))
            .setProgress(100, (progress * 100).toInt(), name == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(launchApp())
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun launchApp() = android.app.PendingIntent.getActivity(
        applicationContext, 0,
        applicationContext.packageManager.getLaunchIntentForPackage(applicationContext.packageName),
        android.app.PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val CHANNEL = "uploads"
        private const val NOTIFICATION_ID = 1
        private const val WORK = "uploads"

        private val finishedEvents = MutableSharedFlow<Long?>(extraBufferCapacity = 64)

        /** Folder id of every upload that finished (null = root), so an open listing can refresh. */
        val finished: SharedFlow<Long?> = finishedEvents

        /** Run the queue (again). Appends, so files added while it runs are picked up by the next run. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
