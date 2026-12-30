package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.Clock
import io.github.aliasgprime.palettelive.model.Game
import io.github.aliasgprime.palettelive.model.GamePhase
import io.github.aliasgprime.palettelive.model.PeriodType

/**
 * Fait défiler le chronomètre entre deux relevés de la LNH. C'est une estimation pour l'affichage seulement : chaque
 * relevé la replace, et rien d'autre (alertes, statistiques, widget) ne s'en sert.
 */
class ClockTicker {
    private var place: Any? = null
    private var shown = 0

    /** `elapsedMillis` : temps écoulé depuis la lecture de `game`. */
    fun at(game: Game, elapsedMillis: Long): Game {
        val clock = game.clock ?: return game
        val live = game.phase == GamePhase.LIVE && clock.running
        // Une simulation est déjà relue chaque seconde, à sa propre vitesse.
        if (game.id < 0 || clock.seconds <= 0 || (!live && game.phase != GamePhase.INTERMISSION)) {
            place = null
            return game
        }
        val limit = if (live) LIVE_LIMIT else BREAK_LIMIT
        val elapsed = (elapsedMillis / 1000).coerceIn(0, limit).toInt()
        // On n'annonce jamais soi-même la fin d'une période ou de l'entracte.
        var left = (clock.seconds - elapsed).coerceAtLeast(1)
        val here = Triple(game.id, game.phase, game.period?.number)
        // Un relevé en léger retard ferait remonter le temps d'une ou deux secondes : on attend qu'il nous rejoigne.
        if (place == here && left - shown in 1..SMALL_GAP) left = shown
        place = here
        shown = left
        val moved = clock.seconds - left
        return game.copy(
            clock = Clock(GameSimulation.clockText(left), left, clock.running),
            powerPlay = game.powerPlay?.let { pp ->
                if (!live || pp.remaining == null) pp
                else pp.copy(remaining = GameSimulation.clockText((AlertEngine.seconds(pp.remaining) - moved).coerceAtLeast(0)))
            },
        )
    }

    companion object {
        /** Sans nouvelles de la LNH plus longtemps que ça, le chronomètre s'arrête au lieu de deviner. */
        const val LIVE_LIMIT = 45L
        const val BREAK_LIMIT = 90L
        /** Un relevé est toujours un peu en retard : jusqu'à cet écart, en secondes, le temps déjà affiché est le plus juste. */
        const val SMALL_GAP = 8
    }
}

/** `deadline` : moment où le chronomètre atteindra zéro, ou `null` s'il ne défile pas. `game` porte alors le temps à écrire. */
data class RunningClock(val game: Game, val deadline: Long?)

/**
 * Chronomètre du widget : Android le fait descendre tout seul jusqu'à `deadline`, sans réveiller l'application. Mêmes règles
 * que [ClockTicker]. `at` : moment du relevé; `previous` : échéance déjà affichée.
 */
fun runningClock(game: Game, at: Long, now: Long, previous: Long?): RunningClock {
    val clock = game.clock ?: return RunningClock(game, null)
    val live = game.phase == GamePhase.LIVE && clock.running
    val moves = game.id > 0 && clock.seconds > 0 && (live || game.phase == GamePhase.INTERMISSION) && game.period?.type != PeriodType.SO
    if (!moves) return RunningClock(game, null)
    var end = at + clock.seconds * 1000L
    if (previous != null && end - previous in 1..ClockTicker.SMALL_GAP * 1000L) end = previous
    val limit = (if (live) ClockTicker.LIVE_LIMIT else ClockTicker.BREAK_LIMIT) * 1000
    // Arrêté avant zéro, sinon Android continuerait sous zéro en attendant la LNH.
    if (now - at < limit && end - now > WIDGET_STOP_MILLIS) return RunningClock(game, end)
    val left = ((end - minOf(now, at + limit)) / 1000).toInt()
    val shown = if (now - at < limit || left < WIDGET_STOP_MILLIS / 1000) 1 else left
    return RunningClock(game.copy(clock = Clock(GameSimulation.clockText(shown), shown, clock.running)), null)
}

private const val WIDGET_STOP_MILLIS = 3_000L
