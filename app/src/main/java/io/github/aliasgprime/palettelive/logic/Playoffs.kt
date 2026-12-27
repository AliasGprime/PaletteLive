package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

/** Tour des séries, du premier match à la finale. */
data class PlayoffRound(val number: Int, val series: List<BracketSeries>)

/** Avant la fin de la saison, la LNH publie déjà un tableau : c'est une projection, pas un résultat. */
fun isProjection(bracket: Bracket, games: List<Game>): Boolean =
    bracket.series.all { it.topWins == 0 && it.bottomWins == 0 } &&
        games.any { it.type == GameType.REGULAR && (it.phase.isAhead || it.phase.isLive) }

/** Tours dont au moins un duel est connu, le plus récent d'abord. */
fun playoffRounds(bracket: Bracket): List<PlayoffRound> =
    bracket.series.filter { it.top != null || it.bottom != null }
        .groupBy { it.round }
        .map { (round, series) -> PlayoffRound(round, series.sortedBy { it.letter }) }
        .sortedByDescending { it.number }

/** Les séries se jouent dans la seconde année de la saison : 20262027 donne 2027. */
fun playoffYear(season: Int): Int = season % 10_000
