package io.github.amirabbasjadidi.simplecloud.backup

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.upload.AppDatabase
import io.github.amirabbasjadidi.simplecloud.upload.UploadEntity
import io.github.amirabbasjadidi.simplecloud.upload.UploadWorker
import java.io.File
import java.util.concurrent.TimeUnit

/** Backup settings (on the phone): on/off, Wi-Fi only (default), only while charging, last scan. */
object BackupSettings {
    private fun prefs(context: Context) = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun wifiOnly(context: Context) = prefs(context).getBoolean("wifi_only", true)
    fun chargingOnly(context: Context) = prefs(context).getBoolean("charging_only", false)
    fun lastScan(context: Context) = prefs(context).getLong("last_scan", 0)

    fun setEnabled(context: Context, on: Boolean) { prefs(context).edit { putBoolean("enabled", on) }; BackupWorker.schedule(context) }
    fun setWifiOnly(context: Context, on: Boolean) { prefs(context).edit { putBoolean("wifi_only", on) }; UploadWorker.start(context, backup = true, replace = true) }
    fun setChargingOnly(context: Context, on: Boolean) { prefs(context).edit { putBoolean("charging_only", on) }; UploadWorker.start(context, backup = true, replace = true) }
    internal fun setLastScan(context: Context) = prefs(context).edit { putLong("last_scan", System.currentTimeMillis()) }
}

/** Photos and videos on the phone, from MediaStore (needs READ_MEDIA_IMAGES/VIDEO, or READ_EXTERNAL_STORAGE before 13). */
object MediaScanner {
    private val files = MediaStore.Files.getContentUri("external")
    private const val MEDIA = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"

    /** Every folder holding photos or videos, with how many: "DCIM/Camera/" -> 812. */
    fun folders(context: Context): Map<String, Int> = all(context).groupingBy { it.folder }.eachCount().toSortedMap()

    fun all(context: Context): List<MediaItem> {
        val columns = mutableListOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.MEDIA_TYPE,
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Files.FileColumns.RELATIVE_PATH else @Suppress("DEPRECATION") MediaStore.Files.FileColumns.DATA,
        )
        val out = mutableListOf<MediaItem>()
        context.contentResolver.query(files, columns.toTypedArray(), MEDIA, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val image = c.getInt(4) == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
                val collection = if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                val folder = if (Build.VERSION.SDK_INT >= 29) c.getString(5).orEmpty() else relativeFolder(c.getString(5))
                out += MediaItem(id, ContentUris.withAppendedId(collection, id).toString(), c.getString(1) ?: "$id", c.getLong(2), c.getLong(3), folder)
            }
        }
        return out
    }

    /** Android 8–9 have no RELATIVE_PATH: "/storage/emulated/0/DCIM/Camera/x.jpg" -> "DCIM/Camera/". */
    @Suppress("DEPRECATION")
    private fun relativeFolder(path: String?): String {
        val parent = File(path ?: return "").parent ?: return ""
        val root = Environment.getExternalStorageDirectory().path
        return parent.removePrefix(root).trim('/') + "/"
    }
}

/**
 * The backup scan: finds new photos and videos in the chosen folders and queues them for the backup
 * upload queue (UploadWorker with backup = true, under the backup's Wi-Fi / charging constraints).
 * Runs every hour, and soon after new media appear (a MediaStore content trigger, also when the app
 * is closed).
 */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!BackupSettings.enabled(context) || Account.session.value == null) return Result.success()
        val db = AppDatabase.get(context)
        val sources = db.backup().sourcesNow()
        if (sources.isNotEmpty()) {
            val items = try {
                MediaScanner.all(context)
            } catch (_: SecurityException) { // media permission taken back: the backup screen says so
                return Result.success()
            }
            val new = toBackUp(items, sources, db.backup().doneKeys().toSet(), db.uploads().queuedMediaKeys().toSet())
            for ((item, source) in new) {
                db.uploads().insert(UploadEntity(uri = item.uri, name = item.name, size = item.size, folderId = source.folderId,
                    folderName = source.folderPath, mediaKey = item.key, backup = true))
            }
            BackupSettings.setLastScan(context)
            UploadWorker.start(context, backup = true)
        }
        if (inputData.getBoolean(TRIGGERED, false)) watchMedia(context, ExistingWorkPolicy.APPEND_OR_REPLACE) // keep watching
        return Result.success()
    }

    companion object {
        private const val TRIGGERED = "triggered"

        /** Start or stop everything the backup needs, after it is switched on or off. */
        fun schedule(context: Context) {
            val work = WorkManager.getInstance(context)
            if (!BackupSettings.enabled(context)) {
                work.cancelUniqueWork("backup-scan")
                work.cancelUniqueWork("backup-watch")
                work.cancelUniqueWork(UploadWorker.workName(backup = true)) // queued rows stay for later
                return
            }
            work.enqueueUniquePeriodicWork("backup-scan", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.HOURS).build())
            watchMedia(context, ExistingWorkPolicy.KEEP)
            scanNow(context)
        }

        /** "Back up now", and the first scan after switching on. */
        fun scanNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("backup-now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<BackupWorker>().build())
        }

        /** Runs a scan a few seconds after photos or videos are added (JobScheduler content trigger). */
        private fun watchMedia(context: Context, policy: ExistingWorkPolicy) {
            val constraints = Constraints.Builder()
                .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                .setTriggerContentUpdateDelay(10, TimeUnit.SECONDS)
                .setTriggerContentMaxDelay(2, TimeUnit.MINUTES)
                .build()
            val request = OneTimeWorkRequestBuilder<BackupWorker>()
                .setConstraints(constraints)
                .setInputData(androidx.work.workDataOf(TRIGGERED to true))
                .build()
            // From the running watcher: appended, so the next one waits for the next change.
            WorkManager.getInstance(context).enqueueUniqueWork("backup-watch", policy, request)
        }
    }
}
