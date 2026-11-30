package io.github.amirabbasjadidi.simplecloud.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.RadioRow
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file or folder the user acts on: [parent] is the folder it is in (null = My files). */
data class Target(val id: Long, val name: String, val isFolder: Boolean, val parent: Long?)

/**
 * The web's `SC.prompt` with a text field: new folder, rename. The keyboard opens at once; for a
 * file only the name before the extension is selected. [onConfirm] returns the server's error, shown
 * under the field (the dialog stays open), or null when done.
 */
@Composable
fun NameDialog(
    title: String,
    label: String,
    confirm: String,
    initial: String = "",
    selectExtension: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: suspend (String) -> String?,
) {
    val end = if (selectExtension) initial.length else initial.lastIndexOf('.').takeIf { it > 0 } ?: initial.length
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, end))) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val name = value.text.trim()
    val submit = {
        if (name.isNotEmpty() && name != initial && !busy) {
            busy = true
            scope.launch {
                error = onConfirm(name)
                busy = false
                if (error == null) onDismiss()
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; error = null },
                modifier = Modifier.focusRequester(focus),
                label = { Text(label) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } }, // read out with the field by TalkBack
                shape = RoundedCornerShape(Dimens.radius),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                // Names can be Persian or Latin: each is laid out in its own direction.
                textStyle = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            )
        },
        confirmButton = {
            TextButton(onClick = { submit() }, enabled = name.isNotEmpty() && name != initial && !busy) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * The web's `SC.confirm` with `danger: true`: [confirm] in the danger colour. [onConfirm] returns
 * the server's error (shown in the dialog, which stays open) or null when done.
 */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: suspend () -> String?) {
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(title) },
        text = {
            Column {
                error?.let { ErrorAlert(it, Modifier.padding(bottom = Dimens.space2)) }
                Text(text)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    error = onConfirm()
                    busy = false
                    if (error == null) onDismiss()
                }
            }) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * The web's move dialog: every folder by its full path (a folder can't go into itself), the current
 * one preselected (My files when [targets] come from different folders). [onConfirm] gets the chosen
 * folder (null = My files) and returns an error or null.
 */
@Composable
fun MoveDialog(targets: List<Target>, onDismiss: () -> Unit, onConfirm: suspend (Long?) -> String?) {
    FolderPickerDialog(
        title = if (targets.size == 1) stringResource(R.string.move_title, targets.first().name)
            else pluralStringResource(R.plurals.move_many, targets.size, targets.size),
        confirm = stringResource(R.string.move),
        initial = targets.first().parent.takeIf { p -> targets.all { it.parent == p } },
        notInside = targets.filter { it.isFolder }.map { it.id }.toSet(),
        canConfirm = { chosen -> targets.any { it.parent != chosen } },
        onDismiss = onDismiss,
    ) { onConfirm(it.id) }
}

/**
 * A radio list of every folder by its full path («پوشهٔ مقصد»), [initial] preselected (null = My
 * files), leaving out [notInside] and their subfolders. [onConfirm] returns an error (shown, the
 * dialog stays) or null. Used for move and for the destination of a manual upload.
 */
@Composable
fun FolderPickerDialog(
    title: String,
    confirm: String,
    initial: Long?,
    notInside: Set<Long> = emptySet(),
    canConfirm: (Long?) -> Boolean = { true },
    onDismiss: () -> Unit,
    onConfirm: suspend (Destination) -> String?,
) {
    val context = LocalContext.current
    val root = stringResource(R.string.my_files)
    val loadFailed = stringResource(R.string.load_failed)
    var folders by remember { mutableStateOf<List<Destination>?>(null) }
    var chosen by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val all = runCatching { withContext(Dispatchers.IO) { Account.call(context) { it.folders() } } }
        if (all.isFailure) error = loadFailed
        folders = listOf(Destination(null, root)) + folderPaths(all.getOrDefault(emptyList()), notInside)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = { Text(title) },
        text = {
            val list = folders
            if (list == null) CircularProgressIndicator() else Column {
                error?.let { ErrorAlert(it, Modifier.padding(bottom = Dimens.space2)) }
                Text(stringResource(R.string.choose_folder), style = MaterialTheme.typography.titleSmall)
                LazyColumn(Modifier.heightIn(max = 360.dp).selectableGroup()) {
                    items(list, key = { it.id ?: -1L }) { d -> RadioRow(d.path, chosen == d.id) { chosen = d.id } }
                }
            }
        },
        confirmButton = {
            // A chosen folder that vanished from the list (e.g. deleted meanwhile) can't be confirmed.
            val pick = folders?.find { it.id == chosen }
            TextButton(enabled = pick != null && !busy && canConfirm(chosen), onClick = {
                busy = true
                scope.launch {
                    error = onConfirm(pick!!)
                    busy = false
                    if (error == null) onDismiss()
                }
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
