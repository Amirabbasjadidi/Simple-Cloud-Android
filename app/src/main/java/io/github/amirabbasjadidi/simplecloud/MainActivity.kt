package io.github.amirabbasjadidi.simplecloud

import android.content.Context
import android.os.Bundle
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
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppSettings.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // bar icons follow the app's light/dark (AppSettings puts it in the Configuration)
        super.onCreate(savedInstanceState)
        setContent {
            SimpleCloudTheme {
                val session by Account.session.collectAsStateWithLifecycle()
                if (session == null) {
                    PairScreen()
                } else {
                    // Every time the app comes to the foreground, so a sign-out on the website shows at once.
                    val scope = rememberCoroutineScope()
                    LifecycleResumeEffect(session) {
                        val job = scope.launch { Account.check(applicationContext) }
                        onPauseOrDispose { job.cancel() }
                    }
                    AppShell()
                }
            }
        }
    }
}
