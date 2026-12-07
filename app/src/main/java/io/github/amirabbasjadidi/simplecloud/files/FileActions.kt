package io.github.amirabbasjadidi.simplecloud.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import java.io.File
import android.app.Application
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import io.github.amirabbasjadidi.simplecloud.auth.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** "Downloading…" with the name and progress (indeterminate when the size is unknown), and Cancel. */
@Composable
fun TransferDialog(t: Transfer, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(stringResource(R.string.downloading)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.space3)) {
                Text(t.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val p = t.progress
                if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth()) // a ZIP has no size
                else LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/** ACTION_VIEW through our FileProvider; false when no app on the phone takes this type. */
fun openWithOtherApp(context: Context, file: FileItem, local: File): Boolean {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", local)
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, file.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

/** The type a stream link is offered as: audio players for audio, video players (they play audio too) otherwise. */
fun playMime(mimeType: String) = if (mimeType.startsWith("audio/")) "audio/*" else "video/*"

/** A fresh play link from the server on every tap (never stored): [FolderModel.Event.Play], or the server's error. */
suspend fun playEvent(app: Application, file: FileItem): FolderModel.Event = try {
    FolderModel.Event.Play(file, withContext(Dispatchers.IO) { Account.call(app) { it.streamLink(file.id) } }.url)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    FolderModel.Event.Message(errorText(app, e, R.string.load_failed))
}

/** The link (no sign-in needed) to a player the user picks: VLC, MX Player…; false when no app plays it. */
fun playInOtherApp(context: Context, file: FileItem, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), playMime(file.mimeType))
        .putExtra(Intent.EXTRA_TITLE, file.name)
        .putExtra("title", file.name) // VLC and MX Player read this one
    // Needs the <queries> in the manifest to see the players (Android 11+).
    if (context.packageManager.queryIntentActivities(intent, 0).isEmpty()) return false
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.play_in_other_app)))
    return true
}

/** No player on the phone: offer VLC or MX Player in the Play Store. */
@Composable
fun NoPlayerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun store(pkg: String) {
        onDismiss()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (_: ActivityNotFoundException) { // no Play Store: its website
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg")))
            } catch (_: ActivityNotFoundException) {}
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(stringResource(R.string.no_player_title)) },
        text = { Text(stringResource(R.string.no_player_text)) },
        confirmButton = {
            TextButton(onClick = { store("org.videolan.vlc") }) { Text("VLC") }
            TextButton(onClick = { store("com.mxtech.videoplayer.ad") }) { Text("MX Player") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * One download at a time with its progress dialog state, for a screen's model ([transfer] drives
 * [TransferDialog]). A failure is reported through [onError] as the text to show.
 */
class Transfers(private val app: Application, private val scope: CoroutineScope, private val onError: (String) -> Unit) {
    var transfer by mutableStateOf<Transfer?>(null)
        private set
    private var job: Job? = null

    /** [known] false = no size (a ZIP): an indeterminate bar. */
    fun run(name: String, known: Boolean = true, work: suspend ((Float) -> Unit) -> Unit) {
        job?.cancel()
        transfer = Transfer(name, if (known) 0f else null)
        job = scope.launch {
            try {
                work { p -> transfer = transfer?.copy(progress = p) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(errorText(app, e, R.string.download_failed))
            } finally {
                transfer = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
        transfer = null
    }
}
