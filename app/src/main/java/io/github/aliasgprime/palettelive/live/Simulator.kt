package io.github.aliasgprime.palettelive.live

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import io.github.aliasgprime.palettelive.container
import io.github.aliasgprime.palettelive.model.GamePhase

/** Lance une simulation à partir du dernier match terminé des Canadiens. */
object Simulator {
    sealed interface Result {
        data class Started(val gameId: Long) : Result
        data object Unavailable : Result
        data object LiveGame : Result
    }

    suspend fun start(context: Context, speed: Int, refusedGoal: Boolean): Result {
        val container = context.container
        if (container.settings.current().wantsLiveTracking && container.alerts.gameToTrackNow() != null) return Result.LiveGame
        val schedule = container.repository.schedule()
        val games = schedule.cached() ?: schedule.refresh().data.orEmpty()
        val last = games.lastOrNull { it.phase == GamePhase.FINAL } ?: return Result.Unavailable
        val feed = container.repository.feed(last.id).refresh().data?.takeIf { it.game.phase == GamePhase.FINAL }
            ?: return Result.Unavailable
        val run = SimulationRun(feed, speed, refusedGoal, System.currentTimeMillis())
        container.processor.forget(run.gameId)
        container.notifier.clearSimulated()
        container.processor.arm(run.gameId)
        container.repository.simulate(run)
        // On arrête d'abord une simulation déjà en cours : même numéro de match, nouveau départ.
        ContextCompat.startForegroundService(
            context,
            MatchTrackingService.intent(context, run.gameId).setAction(MatchTrackingService.ACTION_RESTART),
        )
        return Result.Started(run.gameId)
    }

    fun stop(context: Context) {
        context.startService(Intent(context, MatchTrackingService::class.java).setAction(MatchTrackingService.ACTION_STOP))
    }
}
