package io.github.amirabbasjadidi.simplecloud.admin

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.auth.PairScreen
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.ErrorAlert
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme
import io.github.amirabbasjadidi.simplecloud.update.UpdateRequiredScreen
import io.github.amirabbasjadidi.simplecloud.update.Updater
import kotlinx.coroutines.launch

/** The admin app (server docs/api.md §9): pairing, then the admin tabs. Shares the files app's pairing, token store and updater. */
class AdminActivity : ComponentActivity() {
    /** Opened from the update notification: show Settings. */
    private var openSettings by mutableStateOf(false)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppSettings.wrap(base))

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openSettings = intent.getBooleanExtra(Updater.OPEN_SETTINGS, false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Catalog.load(this)
        openSettings = savedInstanceState == null && intent.getBooleanExtra(Updater.OPEN_SETTINGS, false)
        setContent {
            SimpleCloudTheme {
                val session by Account.session.collectAsStateWithLifecycle()
                val notAdmin by Account.notAdmin.collectAsStateWithLifecycle()
                val release by Updater.release.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                session?.let { s ->
                    // On every return to the foreground: still paired, still an admin, a new version, fresh words.
                    LifecycleResumeEffect(s) {
                        val job = scope.launch {
                            Catalog.refresh(applicationContext, s.server)
                            Account.check(applicationContext)
                            Updater.checkQuietly(applicationContext)
                        }
                        onPauseOrDispose { job.cancel() }
                    }
                }
                val required = Updater.required(Updater.installedCode(this), release)
                when {
                    session == null -> PairScreen()
                    notAdmin -> NotAdminScreen()
                    required != null -> UpdateRequiredScreen(required)
                    else -> AdminShell(openSettings, onSettingsOpened = { openSettings = false })
                }
            }
        }
    }
}

/** 403 not_admin: the account lost the admin role. Nothing works until it is back; offer to sign out. */
@Composable
private fun NotAdminScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(Dimens.space5),
                verticalArrangement = Arrangement.spacedBy(Dimens.space4),
            ) {
                Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                ErrorAlert(t("This account is no longer an admin."))
                Text(stringResource(R.string.admin_not_admin_hint), style = MaterialTheme.typography.bodyLarge)
                AppButton(
                    primary = true, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    onClick = { busy = true; scope.launch { Account.signOut(context.applicationContext); busy = false } },
                ) { Text(stringResource(R.string.disconnect)) }
                AppButton(
                    enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    onClick = { busy = true; scope.launch { Account.check(context.applicationContext); busy = false } },
                ) { Text(stringResource(R.string.try_again)) }
            }
        }
    }
}
