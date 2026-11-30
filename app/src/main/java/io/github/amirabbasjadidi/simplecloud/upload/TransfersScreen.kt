package io.github.amirabbasjadidi.simplecloud.upload

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.files.Kind
import io.github.amirabbasjadidi.simplecloud.files.formatBytes
import io.github.amirabbasjadidi.simplecloud.ui.EmptyState
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme
import kotlinx.coroutines.launch
import java.text.NumberFormat

/** The transfer queue: each upload or save with its destination, progress and state; cancel, retry, remove. */
@Composable
fun TransfersScreen(bottomBar: @Composable () -> Unit) {
    val context = LocalContext.current
    val dao = remember { AppDatabase.get(context).uploads() }
    val rows by dao.all().collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    TabScreen(
        stringResource(R.string.nav_transfers), bottomBar,
        actions = {
            if (rows.orEmpty().any { it.state == UploadEntity.DONE }) {
                // Words, not an icon: a bin would suggest deleting files on the server.
                TextButton(onClick = { scope.launch { UploadQueue.clearDone(context) } }, modifier = Modifier.heightIn(min = Dimens.tap)) {
                    Text(stringResource(R.string.clear_done))
                }
            }
        },
    ) { padding ->
        val list = rows ?: return@TabScreen
        if (list.isEmpty()) {
            EmptyState(R.drawable.ic_upload, stringResource(R.string.no_transfers), padding)
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(vertical = Dimens.space2)) {
                items(list, key = { it.id }) { row ->
                    TransferRow(
                        row,
                        onCancel = { scope.launch { UploadQueue.cancel(context, row) } },
                        onRetry = { scope.launch { UploadQueue.retry(context, row) } },
                        onRemove = { scope.launch { UploadQueue.remove(context, row) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferRow(row: UploadEntity, onCancel: () -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val fraction = if (row.size > 0) row.received.toFloat() / row.size else 0f
    val units = listOf(R.string.unit_b, R.string.unit_kb, R.string.unit_mb, R.string.unit_gb, R.string.unit_tb).map { stringResource(it) }
    val active = row.state in setOf(UploadEntity.QUEUED, UploadEntity.WAITING_NETWORK, UploadEntity.RUNNING)
    val status = when (row.state) {
        UploadEntity.RUNNING -> when {
            !row.download -> stringResource(R.string.state_uploading, NumberFormat.getPercentInstance(locale).format(fraction))
            row.size > 0 -> stringResource(R.string.state_downloading, NumberFormat.getPercentInstance(locale).format(fraction))
            else -> stringResource(R.string.downloading) // a ZIP: no size
        }
        UploadEntity.WAITING_NETWORK -> stringResource(R.string.state_retrying)
        UploadEntity.DONE -> stringResource(if (row.download) R.string.saved_to_phone else R.string.state_uploaded)
        UploadEntity.FAILED -> row.error.orEmpty()
        else -> stringResource(R.string.state_waiting)
    }
    val statusColor = when (row.state) {
        UploadEntity.FAILED -> MaterialTheme.colorScheme.error
        UploadEntity.DONE -> SimpleCloudTheme.colors.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = Dimens.space4, end = Dimens.space2, top = Dimens.space2, bottom = Dimens.space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.space3),
    ) {
        Box(
            Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(Dimens.radius)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(Kind.of(android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(row.name.substringAfterLast('.', "").lowercase()) ?: "").icon),
                null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Dimens.space1)) {
            Text(row.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                (if (row.download) stringResource(R.string.download_to_phone)
                else stringResource(R.string.uploading_to, row.folderName ?: stringResource(R.string.my_files))) +
                    (if (row.size > 0) " · " + formatBytes(row.size, units, locale) else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // A bar only once bytes moved; a waiting file just says so.
            if (active && (row.state == UploadEntity.RUNNING || row.received > 0)) {
                if (row.size > 0) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = Dimens.space1))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = Dimens.space1))
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = statusColor, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        when {
            active -> RowAction(R.drawable.ic_x, stringResource(R.string.cancel) + ": " + row.name, onCancel)
            row.state == UploadEntity.FAILED -> {
                RowAction(R.drawable.ic_refresh, stringResource(R.string.try_again) + ": " + row.name, onRetry)
                RowAction(R.drawable.ic_trash, stringResource(R.string.remove) + ": " + row.name, onRemove)
            }
            else -> RowAction(R.drawable.ic_x, stringResource(R.string.remove) + ": " + row.name, onRemove)
        }
    }
}

@Composable
private fun RowAction(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) { Icon(painterResource(icon), null) }
}
