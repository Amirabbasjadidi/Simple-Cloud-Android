package io.github.amirabbasjadidi.simplecloud.backup

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.ui.AppButton
import io.github.amirabbasjadidi.simplecloud.ui.InfoAlert
import io.github.amirabbasjadidi.simplecloud.ui.TabScreen
import io.github.amirabbasjadidi.simplecloud.ui.theme.Dimens
import io.github.amirabbasjadidi.simplecloud.ui.theme.SimpleCloudTheme

/** Whether Android exempts the app from battery optimisation (so the backup isn't put to sleep). */
fun batteryUnrestricted(context: Context) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** The phone maker's own extra switch, if it is a maker known to stop background work. */
private fun makerSteps(): Int? = when (Build.MANUFACTURER.lowercase()) {
    "xiaomi", "redmi", "poco" -> R.string.battery_xiaomi
    "samsung" -> R.string.battery_samsung
    "huawei", "honor" -> R.string.battery_huawei
    "oppo", "realme", "oneplus" -> R.string.battery_oppo
    "vivo" -> R.string.battery_vivo
    else -> null
}

/**
 * Why the backup may stop on some phones and how to prevent it: step 1, Android's battery-optimisation
 * exemption (asked in place); step 2, the maker's own setting (explained, with a shortcut to the app's
 * settings page). The status is re-read whenever the user comes back.
 */
@SuppressLint("BatteryLife") // the app's purpose is background backup; there is no Play Store policy to meet
@Composable
fun BatteryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(batteryUnrestricted(context)) }
    LifecycleResumeEffect(Unit) { unrestricted = batteryUnrestricted(context); onPauseOrDispose {} }
    val maker = makerSteps()

    TabScreen(
        title = stringResource(R.string.battery_title),
        bottomBar = {},
        navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) } },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(Dimens.space4),
            verticalArrangement = Arrangement.spacedBy(Dimens.space4),
        ) {
            Text(stringResource(R.string.battery_intro), style = MaterialTheme.typography.bodyLarge)

            Step(1, stringResource(R.string.battery_step_android))
            if (unrestricted) {
                Text(stringResource(R.string.battery_done), color = SimpleCloudTheme.colors.success,
                    style = MaterialTheme.typography.bodyLarge)
            } else {
                AppButton(primary = true, modifier = Modifier.fillMaxWidth(), onClick = {
                    open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
                        fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }) { Text(stringResource(R.string.battery_allow)) }
            }

            Step(2, stringResource(R.string.battery_step_maker))
            InfoAlert(stringResource(maker ?: R.string.battery_other))
            AppButton(modifier = Modifier.fillMaxWidth(), onClick = {
                open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }) { Text(stringResource(R.string.open_app_settings)) }
        }
    }
}

@Composable
private fun Step(number: Int, title: String) {
    Text(
        stringResource(R.string.battery_step, number, title),
        Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
}

/** Some makers remove the exemption screen; then the general list (or the app page) opens instead. */
private fun open(context: Context, intent: Intent, fallback: Intent? = null) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        fallback?.let { runCatching { context.startActivity(it) } }
    }
}

/** At the bottom of the backup screen: whether the backup may be stopped, and the way to the guide. */
@Composable
fun BatteryRow(onOpen: () -> Unit) {
    val context = LocalContext.current
    var unrestricted by remember { mutableStateOf(batteryUnrestricted(context)) }
    LifecycleResumeEffect(Unit) { unrestricted = batteryUnrestricted(context); onPauseOrDispose {} }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.tap)
            .clickable(onClickLabel = stringResource(R.string.open), onClick = onOpen)
            .padding(horizontal = Dimens.space4, vertical = Dimens.space3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (unrestricted) R.drawable.ic_check else R.drawable.ic_alert), null,
            tint = if (unrestricted) SimpleCloudTheme.colors.success else MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f).padding(horizontal = Dimens.space3)) {
            Text(stringResource(R.string.battery_row), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(if (unrestricted) R.string.battery_row_ok else R.string.battery_row_warn),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_chevron), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
