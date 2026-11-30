package io.github.amirabbasjadidi.simplecloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.amirabbasjadidi.simplecloud.upload.ShareScreen
import io.github.amirabbasjadidi.simplecloud.upload.sharedUris
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.auth.PairScreen
import io.github.amirabbasjadidi.simplecloud.ui.AppShell
import io.github.amirabbasjadidi.simplecloud.update.UpdateRequiredScreen
import io.github.amirabbasjadidi.simplecloud.update.Updater
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

class MainActivity : ComponentActivity() {
    /** Files shared with us ("Share -> Simple Cloud"); null when opened normally. */
    private var shared by mutableStateOf<List<Uri>?>(null)
    /** Opened from the update notification: show Settings. */
    private var openSettings by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shared = intent.takeIf { it.isShare() }?.let(::sharedUris)
        openSettings = intent.getBooleanExtra(Updater.OPEN_SETTINGS, false)
    }

    private fun Intent.isShare() = action == Intent.ACTION_SEND || action == Intent.ACTION_SEND_MULTIPLE

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppSettings.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // bar icons follow the app's light/dark (AppSettings puts it in the Configuration)
        super.onCreate(savedInstanceState)
        shared = intent.takeIf { it.isShare() }?.let(::sharedUris)
        openSettings = savedInstanceState == null && intent.getBooleanExtra(Updater.OPEN_SETTINGS, false)
        setContent {
            SimpleCloudTheme {
                val session by Account.session.collectAsStateWithLifecycle()
                val files = shared
                val release by Updater.release.collectAsStateWithLifecycle()
                if (session != null) {
                    // Every time the app comes to the foreground, so a sign-out on the website (or a new
                    // version on the server) shows at once.
                    val scope = rememberCoroutineScope()
                    LifecycleResumeEffect(session) {
                        val job = scope.launch {
                            Account.check(applicationContext)
                            Updater.checkQuietly(applicationContext)
                        }
                        onPauseOrDispose { job.cancel() }
                    }
                }
                val required = Updater.required(Updater.installedCode(this), release)
                if (session == null) {
                    PairScreen() // a share waits here until the phone is paired
                } else if (required != null) {
                    UpdateRequiredScreen(required) // the server's minimum: nothing else until updated
                } else if (files != null) {
                    ShareScreen(files, onDone = { shared = null; finish() }) // back to the app that shared
                } else {
                    AppShell(openSettings, onSettingsOpened = { openSettings = false })
                }
            }
        }
    }
}
