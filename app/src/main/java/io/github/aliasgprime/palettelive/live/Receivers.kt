package io.github.aliasgprime.palettelive.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.container
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Alarmes programmées par l'application. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        val gameId = intent.getLongExtra(EXTRA_GAME, 0)
        when (intent.action) {
            // Le droit de démarrer un service depuis l'arrière-plan ne dure que quelques secondes : on n'attend pas.
            ACTION_TRACK -> try {
                container.alerts.keepAlive(gameId)
                ContextCompat.startForegroundService(context, MatchTrackingService.intent(context, gameId))
            } catch (_: IllegalStateException) {
                async(container.scope) { container.alerts.replan() }
            }
            ACTION_REMINDER -> async(container.scope) { container.alerts.remind(gameId) }
            ACTION_WIDGET -> async(container.scope) { container.alerts.checkWidget() }
            ACTION_TEST -> container.notifier.post(
                AlertContent(
                    AlertChannel.MY_GOAL, "essai", context.getString(R.string.test_alert_title),
                    context.getString(R.string.test_alert_text), 0, AlertContent.Sound.AGAIN,
                ),
            )
        }
    }

    companion object {
        const val ACTION_REMINDER = "io.github.aliasgprime.palettelive.RAPPEL"
        const val ACTION_TRACK = "io.github.aliasgprime.palettelive.SUIVI"
        const val ACTION_WIDGET = "io.github.aliasgprime.palettelive.WIDGET"
        const val ACTION_TEST = "io.github.aliasgprime.palettelive.ESSAI"
        const val EXTRA_GAME = "match"
    }
}

/** Redémarrage, mise à jour de l'application ou changement d'heure : les alarmes sont à refaire. */
class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
            -> {
                val container = context.container
                async(container.scope) {
                    container.alerts.replan()
                    container.widget.refresh()
                }
            }
        }
    }
}

private fun BroadcastReceiver.async(scope: CoroutineScope, block: suspend () -> Unit) {
    val result = goAsync()
    scope.launch {
        try {
            withTimeoutOrNull(9_000) { block() }
        } finally {
            result.finish()
        }
    }
}
