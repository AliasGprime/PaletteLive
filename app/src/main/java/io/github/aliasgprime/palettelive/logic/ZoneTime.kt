package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Part estimée du temps passé par la rondelle dans chaque zone, en pourcentage. Le total fait toujours 100. */
data class ZoneTime(val away: Int, val neutral: Int, val home: Int)

/** Lignes bleues, en pieds à partir du centre. */
const val BLUE_LINE = 25f

private const val MIN_SECONDS = 300

/** D'une zone de défense à l'autre, la rondelle traverse forcément le centre. */
private const val CROSSING = 0.12

/** Les événements se produisent surtout près des filets et exagèrent l'avantage d'une équipe. */
private const val DAMPING = 0.7

/**
 * La LNH ne publie pas ce temps match par match. On le déduit de la position des événements : le temps entre deux
 * événements est partagé entre leurs zones. Réglages établis et vérifiés dans docs/DECISIONS.md.
 * `null` tant qu'il n'y a pas cinq minutes de jeu à analyser.
 */
fun zoneTime(events: List<PlayEvent>): ZoneTime? {
    val seconds = DoubleArray(3)
    fun zone(spot: Spot) = if (abs(spot.x) <= BLUE_LINE) 1 else if (spot.x < 0) 0 else 2
    events.filter { it.spot != null }.zipWithNext { a, b ->
        val elapsed = AlertEngine.seconds(b.time) - AlertEngine.seconds(a.time)
        if (a.period != b.period || elapsed <= 0) return@zipWithNext
        val from = zone(a.spot!!)
        val to = zone(b.spot!!)
        val crossing = if (abs(from - to) == 2) CROSSING else 0.0
        seconds[from] += elapsed * (1 - crossing) / 2
        seconds[to] += elapsed * (1 - crossing) / 2
        seconds[1] += elapsed * crossing
    }
    val total = seconds.sum()
    if (total < MIN_SECONDS) return null
    val middle = (seconds[0] + seconds[2]) / 2
    fun percent(value: Double) = ((middle + (value - middle) * DAMPING) / total * 100).roundToInt()
    val away = percent(seconds[0])
    val home = percent(seconds[2])
    return ZoneTime(away, 100 - away - home, home)
}
