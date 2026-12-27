package io.github.aliasgprime.palettelive.ui.screens

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.AlarmPlan
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*

/** État des permissions dont dépendent les alertes, avec un bouton pour corriger chaque problème. */
@SuppressLint("BatteryLife") // Distribuée hors de Google Play, et utile seulement si l'utilisateur le demande.
@Composable
fun ReliabilityScreen() {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val context = LocalContext.current
    val enable = rememberEnableAlerts()
    val plan by container.alerts.plan.collectAsStateWithLifecycle()
    var sent by remember { mutableStateOf(false) }

    val allowed = rememberOnResume { container.notifier.allowed() }
    val blocked = rememberOnResume { container.notifier.blockedChannels() }
    val exact = rememberOnResume { container.alerts.canBeExact() }
    val unrestrictedBattery = rememberOnResume {
        context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true
    }
    val background = rememberOnResume {
        Build.VERSION.SDK_INT < 28 || context.getSystemService<ActivityManager>()?.isBackgroundRestricted != true
    }
    val appPage = "package:${context.packageName}".toUri()

    RefreshableList(refreshing = false, onRefresh = {}) {
        item { Text(stringResource(R.string.reliability_intro)) }
        item {
            Panel {
                Check(R.string.check_enabled, settings.alertsEnabled, stringResource(R.string.check_enabled_off), enable)
                Check(R.string.check_permission, allowed, stringResource(R.string.check_permission_off)) {
                    context.openNotificationSettings()
                }
                Check(
                    R.string.check_channels,
                    blocked.isEmpty(),
                    stringResource(R.string.check_channels_off, blocked.map { stringResource(it.label) }.joinToString(", ")),
                ) { context.openNotificationSettings() }
                Check(R.string.check_exact, exact, stringResource(R.string.check_exact_off)) {
                    if (Build.VERSION.SDK_INT >= 31) {
                        context.tryStart(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, appPage))
                    }
                }
                Check(R.string.check_battery, unrestrictedBattery, stringResource(R.string.check_battery_off)) {
                    context.tryStart(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, appPage))
                }
                Check(R.string.check_background, background, stringResource(R.string.check_background_off), last = true) {
                    context.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appPage))
                }
            }
        }
        item {
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = allowed, onClick = {
                        container.alerts.scheduleTest()
                        sent = true
                    }) { Text(stringResource(R.string.test_alert)) }
                    Text(
                        stringResource(if (sent) R.string.test_alert_sent else R.string.test_alert_detail),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        item { NextAlarms(plan) }
        item { Text(stringResource(R.string.manufacturer_note), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun NextAlarms(plan: AlarmPlan) {
    val labels = LocalLabels.current
    fun moment(at: AlarmPlan.At) = labels.day(labels.zoned(at.atMillis).toLocalDate()) + ", " + labels.time(at.atMillis)
    Column {
        SectionTitle(stringResource(R.string.next_alarms))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                plan.reminder?.let { Text(stringResource(R.string.next_reminder, moment(it))) }
                plan.tracking?.let { Text(stringResource(R.string.next_tracking, moment(it))) }
                if (plan.reminder == null && plan.tracking == null) Text(stringResource(R.string.next_none))
            }
        }
    }
}

@Composable
private fun Check(title: Int, ok: Boolean, problem: String, onFix: () -> Unit) = Check(title, ok, problem, false, onFix)

@Composable
private fun Check(title: Int, ok: Boolean, problem: String, last: Boolean, onFix: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    (if (ok) "✓ " else "! ") + stringResource(if (ok) R.string.status_ok else R.string.status_problem),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            if (!ok) Text(problem, style = MaterialTheme.typography.bodyMedium)
        }
        if (!ok) OutlinedButton(onClick = onFix) { Text(stringResource(R.string.fix)) }
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}
