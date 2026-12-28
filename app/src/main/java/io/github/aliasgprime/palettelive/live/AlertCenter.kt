package io.github.aliasgprime.palettelive.live

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.store.SettingsStore
import io.github.aliasgprime.palettelive.logic.AlarmPlan
import io.github.aliasgprime.palettelive.logic.AlarmPlanner
import io.github.aliasgprime.palettelive.model.Game
import io.github.aliasgprime.palettelive.model.GamePhase
import io.github.aliasgprime.palettelive.model.isAhead
import io.github.aliasgprime.palettelive.widget.WidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Programme les rappels et le suivi des matchs à partir du calendrier. */
class AlertCenter(
    private val context: Context,
    private val repository: Repository,
    private val settings: SettingsStore,
    private val processor: AlertProcessor,
    private val texts: AlertTexts,
    private val notifier: Notifier,
    private val widget: WidgetUpdater,
) {
    private val alarms = context.getSystemService<AlarmManager>()!!
    private val mutex = Mutex()
    private val _plan = MutableStateFlow(AlarmPlan())

    /** Dernier plan établi, affiché dans l'écran de fiabilité. */
    val plan: StateFlow<AlarmPlan> = _plan

    /** Replanifie chaque fois que le calendrier ou les réglages d'alertes changent. */
    suspend fun watch() {
        val relevant = settings.flow.map {
            listOf(it.alertsEnabled, it.reminder, it.reminderMinutes, it.wantsLiveTracking, it.stoppedGame, it.lastReminder)
        }.distinctUntilChanged()
        val games = repository.schedule().state.map { it.data }.distinctUntilChanged()
        combine(relevant, games) { _, _ -> }.collect { replan() }
    }

    /** Relit le calendrier au besoin, puis replanifie. */
    suspend fun refreshAndReplan(force: Boolean = false) {
        withTimeoutOrNull(NETWORK_PATIENCE) { repository.schedule().refresh(force) }
        replan()
    }

    suspend fun replan() = mutex.withLock {
        val games = repository.schedule().cached().orEmpty()
        val now = System.currentTimeMillis()
        val candidates = games.filterNot { processor.isFinished(it.id) }
        val plan = AlarmPlanner.plan(candidates, settings.current(), now, trackForWidget = widget.isPlaced())
        _plan.value = plan
        schedule(AlarmReceiver.ACTION_REMINDER, plan.reminder)
        val widgetAt = if (widget.isPlaced()) widget.nextCheck() else null
        val widgetAlarm = pending(AlarmReceiver.ACTION_WIDGET, 0)
        if (widgetAt == null) alarms.cancel(widgetAlarm) else setAlarm(widgetAt, widgetAlarm)
        val tracking = plan.tracking
        if (tracking != null && tracking.atMillis <= now) {
            startTracking(tracking.game)
        } else {
            schedule(AlarmReceiver.ACTION_TRACK, tracking)
        }
    }

    /** Match à suivre en ce moment, d'après le calendrier en cache. */
    suspend fun gameToTrackNow(): Game? {
        val now = System.currentTimeMillis()
        val candidates = repository.schedule().cached().orEmpty().filterNot { processor.isFinished(it.id) }
        return AlarmPlanner.plan(candidates, settings.current(), now, widget.isPlaced()).tracking
            ?.takeIf { it.atMillis <= now }?.game
    }

    /** Le calendrier est revérifié avant de rappeler : un match reporté ne doit pas être annoncé. */
    suspend fun remind(gameId: Long) {
        withTimeoutOrNull(NETWORK_PATIENCE) { repository.schedule().refresh(force = true) }
        val current = settings.current()
        val game = repository.schedule().cached().orEmpty().firstOrNull { it.id == gameId }
        val now = System.currentTimeMillis()
        val lead = current.reminderMinutes * 60_000L
        val due = game != null && game.phase.isAhead && game.startMillis > now && game.startMillis - lead <= now + 60_000
        if (due && current.alertsEnabled && current.reminder && AlarmPlanner.reminderKey(game) != current.lastReminder) {
            notifier.post(texts.reminder(game))
            settings.setLastReminder(AlarmPlanner.reminderKey(game))
        }
        replan()
    }

    /** Fait apparaître ou disparaître le widget. Pendant un suivi, le match est déjà à jour : aucun appel de plus. */
    suspend fun checkWidget() {
        widget.refresh()
        if (widget.isFollowing) replan() else refreshAndReplan(force = true)
        widget.refresh()
    }

    /** Démarre le service. Android peut le refuser en arrière-plan : on prévient alors l'utilisateur. */
    fun startTracking(game: Game) {
        // Garde-fou : si le service est tué, cette alarme le relance.
        keepAlive(game.id)
        try {
            ContextCompat.startForegroundService(context, MatchTrackingService.intent(context, game.id))
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Suivi refusé en arrière-plan", e)
            if (game.phase != GamePhase.FINAL) notifier.post(texts.trackingBlocked(game))
        }
    }

    fun keepAlive(gameId: Long) =
        setAlarm(System.currentTimeMillis() + WATCHDOG, pending(AlarmReceiver.ACTION_TRACK, gameId))

    fun canBeExact(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Alerte d'essai : elle suit le même trajet qu'un rappel, y compris l'alarme et le réveil. */
    fun scheduleTest() = setAlarm(System.currentTimeMillis() + TEST_DELAY, pending(AlarmReceiver.ACTION_TEST, 0))

    private fun schedule(action: String, at: AlarmPlan.At?) {
        val intent = pending(action, at?.game?.id ?: 0)
        if (at == null) alarms.cancel(intent) else setAlarm(at.atMillis, intent)
    }

    private fun setAlarm(atMillis: Long, intent: PendingIntent) {
        if (canBeExact()) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "Alarme exacte refusée", e)
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
    }

    private fun pending(action: String, gameId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, AlarmReceiver::class.java).setAction(action).putExtra(AlarmReceiver.EXTRA_GAME, gameId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val TAG = "PaletteLive"
        const val WATCHDOG = 10 * 60_000L
        const val TEST_DELAY = 10_000L
        const val NETWORK_PATIENCE = 7_000L
    }
}
