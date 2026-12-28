package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.BetPoint

private fun decided(point: BetPoint) = point.away <= 0.01f || point.away >= 0.99f

/** Une fois le gagnant connu, le prix reste collé à 0 ou à 100 % : on garde seulement le premier de ces points. */
fun untilDecided(points: List<BetPoint>): List<BetPoint> {
    val open = points.indexOfLast { !decided(it) }
    return points.take(open + 2)
}

/** Les paris réagissent avant tout le reste : le délai anti-divulgâcheur s'y applique aussi. */
fun visibleBets(points: List<BetPoint>, now: Long, delaySeconds: Int): List<BetPoint> =
    if (delaySeconds <= 0) points else points.filter { it.at <= now - delaySeconds * 1000L }
