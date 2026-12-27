package io.github.aliasgprime.palettelive.live

import io.github.aliasgprime.palettelive.logic.GameSimulation
import io.github.aliasgprime.palettelive.model.*

/**
 * Simulation en cours. Le match rejoué porte le numéro du vrai match en négatif, si bien que ses
 * alertes et son écran suivent le même chemin que ceux d'un vrai match sans jamais s'y mêler.
 */
class SimulationRun(
    private val source: GameFeed,
    private val speed: Int,
    refusedGoal: Boolean,
    private val startedAt: Long,
) {
    private val simulation = GameSimulation(source, refusedGoal)
    val gameId: Long = -source.game.id

    fun feed(now: Long): GameFeed {
        val elapsed = ((now - startedAt).coerceAtLeast(0) / 1000.0 * speed).toInt()
        val feed = simulation.at(elapsed)
        return feed.copy(game = feed.game.copy(id = gameId, startMillis = startedAt))
    }
}

/** Un numéro négatif désigne toujours un match simulé. */
val Game.isSimulated get() = id < 0
