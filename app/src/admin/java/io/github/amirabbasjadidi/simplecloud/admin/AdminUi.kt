package io.github.amirabbasjadidi.simplecloud.admin

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.files.errorText
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/**
 * What every admin screen's model needs: a request off the main thread through [Account.call] (so
 * signed-out / disabled / not-an-admin are handled everywhere alike), a busy flag, and the message to
 * show (the server's error in the UI language, or a network error).
 */
abstract class AdminModel(app: Application) : AndroidViewModel(app) {
    var busy by mutableStateOf(false)
        private set
    /** A one-off message for the snackbar (success or failure). */
    var message by mutableStateOf<String?>(null)

    /** Runs [block] with the API; [onError] gets the exception and its text, and returns whether it showed it itself. */
    protected fun request(
        onError: (Exception, String) -> Boolean = { _, _ -> false },
        block: suspend (ApiClient) -> Unit,
    ): Job = viewModelScope.launch {
        busy = true
        try {
            val api = Account.session.value?.api() ?: return@launch
            block(api)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            (e as? ApiException)?.let { Account.handle(getApplication(), it) }
            val text = errorText(getApplication(), e, R.string.load_failed)
            if (!onError(e, text)) message = text
        } finally {
            busy = false
        }
    }

    /** A blocking call on the IO dispatcher. */
    protected suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }
}

/** Shows [model]'s message once in [host]. */
@Composable
fun MessageEffect(model: AdminModel, host: SnackbarHostState) {
    val text = model.message
    LaunchedEffect(text) {
        if (text != null) {
            host.showSnackbar(text)
            model.message = null
        }
    }
}

/** A screen under a tab: back arrow, no bottom bar. */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, host: SnackbarHostState? = null, content: @Composable (PaddingValues) -> Unit) =
    TabScreen(
        title, bottomBar = {}, snackbarHost = host,
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
        },
        content = content,
    )

@Composable
fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(horizontal = Dimens.space4, vertical = Dimens.space2).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

/** Label above value, read as one item. [ltr]: Latin-only text (paths, hashes, IPs). */
@Composable
fun LabeledValue(label: String, value: String, ltr: Boolean = false, error: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Dimens.space4, vertical = Dimens.space1).semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge.let { if (ltr) it.copy(textDirection = TextDirection.Ltr) else it },
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** A yes/no question; [danger] colours the confirm button. */
@Composable
fun Confirm(text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, title: String? = null, danger: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Dimens.radiusLg),
        title = title?.let { { Text(it) } },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = { onDismiss(); onConfirm() },
                colors = if (danger) ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error) else ButtonDefaults.textButtonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Numbers in the UI language (Persian digits in Persian), like the web's SC.num. */
@Composable
fun num(value: Number, decimals: Int = 0): String {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale, decimals) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = decimals } }
    return format.format(value)
}

/** "12.5%", or "—" for none, like the web's pct(). */
@Composable
fun pct(value: Double?): String = if (value == null) "—" else "${num(value, 1)}%"

/** A Latin name inside a Persian sentence keeps its place (the web's ⁨…⁩). */
fun iso(text: String) = "⁨$text⁩"
