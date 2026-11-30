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
