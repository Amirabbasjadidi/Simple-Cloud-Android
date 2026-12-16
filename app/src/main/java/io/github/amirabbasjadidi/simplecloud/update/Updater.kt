package io.github.amirabbasjadidi.simplecloud.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.BuildConfig
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.AppRelease
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * In-app update from the user's own server (docs/api.md §8): what the server offers, a daily background
 * check with one notification per new version, the download (resumable, then size + SHA-256 + same
 * package, version and signing key checked) and the hand-over to Android's installer.
 */
object Updater {
    /** Extra on the notification's intent: open the Settings tab. */
    const val OPEN_SETTINGS = "open_settings"
    private const val CHANNEL = "update"
    private const val NOTIFICATION_ID = 3 // 1, 2: uploads and backup; 4: downloads

    private val _release = MutableStateFlow<AppRelease?>(null)

    /** The last answer from the server (kept across restarts, so a required update holds offline too); null = no APK there. */
    val release: StateFlow<AppRelease?> = _release

    /** The update was refused before installing; [text] says why. */
    class Rejected(@StringRes val text: Int) : Exception()

    /** Offered only when newer: the admin may deliberately go back to an older APK. */
    fun offered(installed: Long, r: AppRelease?): AppRelease? = r?.takeIf { it.versionCode > installed }

    /** Below the minimum, and the server's APK meets it (else installing it would not help). */
    fun required(installed: Long, r: AppRelease?): AppRelease? = offered(installed, r)?.takeIf {
        val min = it.minVersionCode
        min != null && installed < min && it.versionCode >= min
    }

    fun installedCode(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    fun installedName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** The notes in the UI language, else the other one ("" when both are empty). */
    fun notes(r: AppRelease, language: String): String =
        r.notes[language].orEmpty().ifBlank { r.notes.values.firstOrNull { it.isNotBlank() }.orEmpty() }.trim()

    private fun prefs(context: Context) = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    /** At app start: the last known release, the daily check, and APKs left over from an install that happened. */
    fun load(context: Context) {
        _release.value = prefs(context).getString("release", null)
            ?.let { runCatching { ApiClient.json.decodeFromString(AppRelease.serializer(), it) }.getOrNull() }
        val installed = installedCode(context)
        dir(context).listFiles()?.forEach { f ->
            val code = f.name.substringAfter("simplecloud-").substringBefore('.').toLongOrNull()
            if (code == null || code <= installed) f.delete()
        }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "update-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    /** Asks the server; throws on a network or server error. Posts the notification for a version not seen before. */
    suspend fun check(context: Context) = withContext(Dispatchers.IO) {
        val r = Account.call(context) { it.appRelease(BuildConfig.ADMIN) } // each app updates to its own APK
        _release.value = r
        prefs(context).edit {
            if (r == null) remove("release") else putString("release", ApiClient.json.encodeToString(AppRelease.serializer(), r))
        }
        notifyOnce(context, r)
    }

    /** [check] where a failure just means "try another time". */
    suspend fun checkQuietly(context: Context) {
        try {
            check(context)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private fun notifyOnce(context: Context, r: AppRelease?) {
        val new = offered(installedCode(context), r) ?: return
        if (new.versionCode <= prefs(context).getLong("notified", 0)) return
        prefs(context).edit { putLong("notified", new.versionCode) } // once, even if notifications are off (Settings shows it)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val text = AppSettings.wrap(context) // the app's language, not the phone's
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, text.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP) // reach a running app's onNewIntent
            .putExtra(OPEN_SETTINGS, true)
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(text.getString(R.string.update_notify_title, new.versionName))
                .setContentText(text.getString(R.string.update_notify_text))
                .setContentIntent(PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun dir(context: Context) = File(context.cacheDir, "update")

    /**
     * Downloads [r] (resuming a partial file from an earlier try) and checks it; returns the APK, ready
     * to install. Throws [Rejected] (and deletes the file) when it isn't the expected, same-key app.
     */
    suspend fun download(context: Context, r: AppRelease, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = dir(context).apply { mkdirs() }
        val apk = File(dir, "simplecloud-${r.versionCode}.apk")
        val part = File(dir, "simplecloud-${r.versionCode}.part")
        dir.listFiles()?.forEach { if (it != apk && it != part) it.delete() } // an older version's leftovers
        if (!apk.exists()) {
            var from = part.length()
            Account.call(context) { it.download(r.downloadUrl, from) }.use { response ->
                if (from > 0 && response.code != 206) from = 0 // the whole file came back: start over
                FileOutputStream(part, from > 0).use { out ->
                    val input = response.body.byteStream()
                    val buffer = ByteArray(64 * 1024)
                    var done = from
                    while (true) {
                        coroutineContext.ensureActive() // cancel keeps the part for next time
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (r.size > 0) onProgress((done.toFloat() / r.size).coerceAtMost(1f))
                    }
                }
            }
            if (!part.renameTo(apk)) throw IOException("rename failed")
        }
        try {
            verify(context, apk, r)
        } catch (e: Rejected) {
            apk.delete()
            throw e
        }
        apk
    }

    private fun verify(context: Context, apk: File, r: AppRelease) {
        if (apk.length() != r.size || !sha256(apk).equals(r.sha256, ignoreCase = true)) throw Rejected(R.string.update_bad_file)
        val pm = context.packageManager
        @Suppress("DEPRECATION") // the int-flags form is fine on every supported version
        val archive = pm.getPackageArchiveInfo(apk.path, SIGNATURES) ?: throw Rejected(R.string.update_bad_file)
        if (archive.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(archive) != r.versionCode) {
            throw Rejected(R.string.update_bad_file)
        }
        @Suppress("DEPRECATION")
        val installed = signers(pm.getPackageInfo(context.packageName, SIGNATURES))
        // Android would refuse a different key too, but only after asking the user; say why instead.
        if (installed.isEmpty() || signers(archive) != installed) throw Rejected(R.string.update_bad_signature)
    }

    @Suppress("DEPRECATION")
    private val SIGNATURES = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    /** SHA-256 of each certificate the APK is signed with. */
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return certs.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    /** Android's installer asks the user to confirm; the app is replaced, its data and pairing stay. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** The daily check (only while paired); a failure waits for the next day. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (Account.session.value != null) Updater.checkQuietly(applicationContext)
        return Result.success()
    }
}
