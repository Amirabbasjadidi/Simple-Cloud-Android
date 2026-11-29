package io.github.amirabbasjadidi.simplecloud

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.auth.PairScreen
import io.github.amirabbasjadidi.simplecloud.ui.AppShell
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // status/navigation bar icons follow the system light/dark theme, like the app
        super.onCreate(savedInstanceState)
        setContent {
            SimpleCloudTheme {
                val session by Account.session.collectAsStateWithLifecycle()
                val current = session
                if (current == null) {
                    PairScreen()
                } else {
                    LaunchedEffect(current) { Account.check(applicationContext, current) }
                    AppShell()
                }
            }
        }
    }
}
