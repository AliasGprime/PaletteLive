package io.github.aliasgprime.palettelive.live

import io.github.aliasgprime.palettelive.logic.GameSimulation
import io.github.aliasgprime.palettelive.model.*

/**
 * Simulation en cours. Le match rejoué porte le numéro du vrai match en négatif, si bien que ses
 * alertes et son écran suivent le même chemin que ceux d'un vrai match sans jamais s'y mêler.
 */
class SimulationRun(
    private val source: GameFeed,
    val speed: Int,
    refusedGoal: Boolean,
    private val startedAt: Long,
    shifts: List<Shift> = emptyList(),
) {
    private val simulation = GameSimulation(source, refusedGoal, maxOf(GameSimulation.REFUSED_VISIBLE_SECONDS, speed * 3), shifts)
    val gameId: Long = -source.game.id

    /** Moment de l'arrêt : le match reste alors figé où il en était. */
    @Volatile
    private var stoppedAt: Long? = null

    fun stop(now: Long) {
        if (stoppedAt == null) stoppedAt = now
    }

    fun feed(now: Long): GameFeed {
        val elapsed = (((stoppedAt ?: now) - startedAt).coerceAtLeast(0) / 1000.0 * speed).toInt()
        val feed = simulation.at(elapsed)
        return feed.copy(game = feed.game.copy(id = gameId, startMillis = startedAt))
    }
}

/** Vitesses acceptées. Au-delà, un match entier passerait entre quelques relevés. */
val SIMULATION_SPEEDS = 1..300

/** Un numéro négatif désigne toujours un match simulé. */
val Game.isSimulated get() = id < 0
