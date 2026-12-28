package io.github.aliasgprime.palettelive.ui.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.EXTRA_APP_PACKAGE
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.live.AlertChannel
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Valeur relue chaque fois que l'écran revient au premier plan, par exemple après un détour par les réglages d'Android. */
@Composable
fun <T> rememberOnResume(read: () -> T): T {
    var value by remember { mutableStateOf(read()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { value = read() }
    return value
}

fun Context.openNotificationSettings() = tryStart(
    Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, packageName),
)

fun Context.tryStart(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // Écran absent de cette version d'Android.
    }
}

/** Active les alertes. La permission n'est demandée qu'ici, après une explication. */
@Composable
fun rememberEnableAlerts(): () -> Unit {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var explaining by remember { mutableStateOf(false) }
    fun enable() {
        scope.launch { container.settings.setAlertsEnabled(true) }
    }
    // Même refusée, la permission n'empêche pas d'activer les réglages : un message explique alors le blocage.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { enable() }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false },
            title = { Text(stringResource(R.string.alerts_explain_title)) },
            text = { Text(stringResource(R.string.alerts_explain_text)) },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else enable()
                }) { Text(stringResource(R.string.continue_action)) }
            },
            dismissButton = {
                TextButton(onClick = { explaining = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    return { if (Build.VERSION.SDK_INT < 33 || container.notifier.allowed()) enable() else explaining = true }
}

/** Invitation de l'accueil, montrée une seule fois. */
@Composable
fun AlertsInvitation() {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val enable = rememberEnableAlerts()
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.alerts_invite_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.alerts_invite_text))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = enable) { Text(stringResource(R.string.alerts_invite_accept)) }
                TextButton(onClick = { scope.launch { container.settings.dismissAlerts() } }) {
                    Text(stringResource(R.string.alerts_invite_dismiss))
                }
            }
        }
    }
}

@Composable
fun AlertsPanel() {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val store = container.settings
    val scope = rememberCoroutineScope()
    val enable = rememberEnableAlerts()
    val allowed = rememberOnResume { container.notifier.allowed() } || container.notifier.allowed()

    Column {
        SectionTitle(stringResource(R.string.alerts))
        Panel {
            SwitchRow(
                stringResource(R.string.alerts_enable),
                settings.alertsEnabled,
                { on -> if (on) enable() else scope.launch { store.setAlertsEnabled(false) } },
                stringResource(R.string.alerts_enable_detail),
            )
            if (settings.alertsEnabled) {
                if (!allowed) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.alerts_blocked), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = { context.openNotificationSettings() }) {
                            Text(stringResource(R.string.open_settings))
                        }
                    }
                }
                Line()
                SwitchRow(
                    stringResource(R.string.alerts_muted),
                    settings.alertsMuted,
                    { scope.launch { store.setAlertsMuted(it) } },
                    stringResource(R.string.alerts_muted_detail),
                )
                Line()
                SwitchRow(stringResource(R.string.alert_reminder), settings.reminder, { scope.launch { store.setReminder(it) } })
                if (settings.reminder) {
                    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) {
                        Text(stringResource(R.string.alert_reminder_when), style = MaterialTheme.typography.bodyMedium)
                        ChoiceRow(
                            REMINDER_CHOICES.map { it to stringResource(R.string.minutes_short, it) },
                            settings.reminderMinutes,
                            { scope.launch { store.setReminderMinutes(it) } },
                        )
                    }
                }
                if (settings.reminder) SoundRow(AlertChannel.REMINDER)
                Line()
                SwitchRow(stringResource(R.string.alert_start), settings.gameStart, { scope.launch { store.setGameStart(it) } })
                if (settings.gameStart) SoundRow(AlertChannel.START)
                Line()
                SwitchRow(stringResource(R.string.alert_my_goals), settings.myGoals, { scope.launch { store.setMyGoals(it) } })
                if (settings.myGoals) SoundRow(AlertChannel.MY_GOAL)
                Line()
                SwitchRow(
                    stringResource(R.string.alert_opponent_goals),
                    settings.opponentGoals,
                    { scope.launch { store.setOpponentGoals(it) } },
                )
                if (settings.opponentGoals) SoundRow(AlertChannel.OPPONENT_GOAL)
                Line()
                SwitchRow(stringResource(R.string.alert_final), settings.finalResult, { scope.launch { store.setFinalResult(it) } })
                if (settings.finalResult) SoundRow(AlertChannel.FINAL)
                Line()
                SpoilerDelay(settings.spoilerDelaySeconds) { scope.launch { store.setSpoilerDelay(it) } }
                Line()
                Row(Modifier.padding(8.dp)) {
                    TextButton(onClick = { navigator.open(ReliabilityRoute) }) { Text(stringResource(R.string.reliability)) }
                }
            }
        }
    }
}

@Composable
private fun SpoilerDelay(saved: Int, onSave: (Int) -> Unit) {
    var value by remember(saved) { mutableFloatStateOf(saved.toFloat()) }
    val title = stringResource(R.string.spoiler_delay)
    val seconds = value.roundToInt()
    val text = if (seconds == 0) stringResource(R.string.spoiler_delay_none) else stringResource(R.string.spoiler_delay_value, seconds)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.spoiler_delay_detail),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
        Slider(
            value = value,
            onValueChange = { value = it },
            onValueChangeFinished = { onSave(value.roundToInt()) },
            valueRange = 0f..120f,
            steps = 23,
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = text
            },
        )
    }
}

@Composable
private fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

private val REMINDER_CHOICES = listOf(10, 15, 30, 45, 60, 120)
