package io.github.aliasgprime.palettelive.live

import android.content.Context
import androidx.core.content.ContextCompat
import io.github.aliasgprime.palettelive.container
import io.github.aliasgprime.palettelive.logic.liveGame
import io.github.aliasgprime.palettelive.model.GamePhase
import kotlinx.coroutines.withTimeoutOrNull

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
        if (liveGame(games, System.currentTimeMillis()) != null) return Result.LiveGame
        val last = games.lastOrNull { it.phase == GamePhase.FINAL } ?: return Result.Unavailable
        val feed = container.repository.feed(last.id).refresh().data?.takeIf { it.game.phase == GamePhase.FINAL }
            ?: return Result.Unavailable
        // Sans ce relevé, la simulation fonctionne quand même, sauf pour les joueurs sur la glace.
        val shifts = withTimeoutOrNull(8_000) { container.repository.shifts(last.id).refresh().data }.orEmpty()
        val run = SimulationRun(feed, speed, refusedGoal, System.currentTimeMillis(), shifts)
        container.settings.setSimulatorSpeed(speed)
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

    /** Le service s'en aperçoit au relevé suivant et s'arrête. Le suivi d'un vrai match n'est jamais touché. */
    fun stop(context: Context) = context.container.repository.endSimulation()
}
