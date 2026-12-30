package io.github.aliasgprime.palettelive.live

import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.aliasgprime.palettelive.container
import io.github.aliasgprime.palettelive.logic.AlarmPlanner
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Suit un match des Canadiens, du début à la fin, avec une notification permanente. S'arrête dès que
 * le match est terminé, reporté ou annulé. La simulation passe par le même chemin.
 */
class MatchTrackingService : LifecycleService() {
    private var job: Job? = null
    @Volatile private var tracked = 0L
    @Volatile private var lastStart = 0
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStart = startId
        val container = container
        if (!enterForeground()) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            val stopped = tracked
            job?.cancel()
            job = lifecycleScope.launch(Dispatchers.Default) {
                if (stopped > 0) container.settings.setStoppedGame(stopped) else container.repository.endSimulation()
                leave()
            }
            return START_NOT_STICKY
        }
        val requested = intent?.getLongExtra(EXTRA_GAME, 0) ?: 0
        val restart = intent?.action == ACTION_RESTART
        if (requested != 0L && requested == tracked && !restart && job?.isActive == true) return START_STICKY
        // Un vrai match l'emporte toujours sur une simulation, jamais l'inverse.
        if (requested < 0 && tracked > 0 && job?.isActive == true) {
            container.repository.endSimulation()
            return START_STICKY
        }

        job?.cancel()
        tracked = requested
        job = lifecycleScope.launch(Dispatchers.Default) {
            // Sans numéro, le système vient de relancer le service : on retrouve le match au calendrier.
            val gameId = if (requested != 0L) requested else container.alerts.gameToTrackNow()?.id ?: 0
            tracked = gameId
            if (gameId != 0L) track(gameId)
            leave()
        }
        return START_STICKY
    }

    private fun enterForeground(): Boolean = try {
        if (job?.isActive != true) {
            ServiceCompat.startForeground(
                this, Notifier.TRACKING_ID, container.notifier.ongoing(null, null, container.labels),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }
        true
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Premier plan refusé", e)
        stopSelf()
        false
    }

    private suspend fun track(gameId: Long) {
        val container = container
        val simulated = gameId < 0
        val run = container.repository.simulation.value
        if (simulated && run == null) return
        holdCpu()
        if (!simulated) {
            container.repository.endSimulation()
            armIfEarly(gameId)
        }
        val resource = container.repository.feed(gameId)
        val waiting = ArrayDeque<Pair<Long, GameFeed>>()
        var lastFetch = 0L
        var nextWatchdog = 0L
        val began = SystemClock.elapsedRealtime()

        while (true) {
            if (simulated && container.repository.simulation.value !== run) return
            val loaded = resource.refresh()
            val now = System.currentTimeMillis()
            val data = loaded.data
            val fetchedAt = loaded.fetchedAt
            if (data != null && fetchedAt != null && fetchedAt != lastFetch) {
                waiting += fetchedAt to data
                lastFetch = fetchedAt
            }
            val settings = container.settings.current()
            val hold = settings.spoilerDelaySeconds * 1000L
            // Chaque relevé attend le délai anti-divulgâcheur, puis ils sortent dans l'ordre.
            while (waiting.isNotEmpty() && waiting.first().first + hold <= now) {
                val (at, feed) = waiting.removeFirst()
                publish(feed, at + hold, (feed.game.clock?.since ?: at) + hold)
                if (feed.game.phase.endsTracking) {
                    finish(feed, run.takeIf { simulated })
                    return
                }
            }
            container.widget.checkClock()
            if (data != null && !simulated && now - data.game.startMillis > AlarmPlanner.LONGEST_GAME) return
            if (SystemClock.elapsedRealtime() - began > AlarmPlanner.LONGEST_GAME) return
            if (!simulated && now >= nextWatchdog) {
                container.alerts.keepAlive(gameId)
                nextWatchdog = now + 5 * 60_000
            }
            delay(if (simulated) 500 else 2_000)
        }
    }

    /** Si le match n'a pas encore commencé, on enregistre un état vide pour n'oublier aucun but. */
    private suspend fun armIfEarly(gameId: Long) {
        val game = container.repository.schedule().cached().orEmpty().firstOrNull { it.id == gameId } ?: return
        if (System.currentTimeMillis() < game.startMillis + 3 * 60_000) container.processor.arm(gameId)
    }

    private suspend fun publish(feed: GameFeed, at: Long, clockAt: Long) {
        val container = container
        try {
            val settings = container.settings.current()
            container.processor.process(feed, settings)
            container.notifier.updateOngoing(container.notifier.ongoing(feed.game, settings, container.labels))
            container.widget.publish(feed.game, at, clockAt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Un relevé fautif ne doit pas arrêter le suivi de tout un match.
            Log.w(TAG, "Relevé ignoré", e)
        }
    }

    private suspend fun finish(feed: GameFeed, simulation: SimulationRun?) {
        val container = container
        if (simulation != null) {
            // Comme après un vrai match, le résultat reste à l'accueil; il s'efface seul au bout de dix minutes.
            container.scope.launch {
                delay(RESULT_SHOWN)
                container.repository.endSimulation(simulation)
            }
            // Le temps de voir le résultat simulé dans la notification.
            withTimeoutOrNull(15_000) { container.repository.simulation.first { it !== simulation } }
            container.widget.publish(null)
        } else {
            // Reporté ou interrompu : ne pas relancer le suivi en boucle.
            if (feed.game.phase != GamePhase.FINAL) container.settings.setStoppedGame(feed.game.id)
            container.repository.schedule().refresh(force = true)
            container.repository.standings().refresh(force = true)
        }
    }

    private suspend fun leave() {
        tracked = 0
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        container.widget.publish(null)
        container.alerts.replan()
        // Un démarrage reçu entre-temps garde le service en vie.
        if (tracked == 0L) stopSelf(lastStart)
    }

    private fun holdCpu() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService<PowerManager>()
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PaletteLive:suivi")
            ?.apply { acquire(AlarmPlanner.LONGEST_GAME) }
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "PaletteLive"
        private const val EXTRA_GAME = "match"
        private const val RESULT_SHOWN = 10 * 60_000L
        const val ACTION_RESTART = "io.github.aliasgprime.palettelive.RECOMMENCER"
        const val ACTION_STOP = "io.github.aliasgprime.palettelive.ARRETER"

        fun intent(context: Context, gameId: Long): Intent =
            Intent(context, MatchTrackingService::class.java).putExtra(EXTRA_GAME, gameId)

        private val GamePhase.endsTracking
            get() = when (this) {
                GamePhase.FINAL, GamePhase.POSTPONED, GamePhase.CANCELLED, GamePhase.SUSPENDED -> true
                else -> false
            }
    }
}
