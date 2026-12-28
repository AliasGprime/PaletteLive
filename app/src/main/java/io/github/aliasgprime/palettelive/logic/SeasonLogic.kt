package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

/** Ce que la carte principale doit montrer. */
sealed interface HeroState {
    data class Live(val game: Game) : HeroState
    data class Upcoming(val game: Game) : HeroState
    data class Result(val game: Game, val next: Game?) : HeroState
    /** Aucun match récent ni proche : intersaison ou longue pause. */
    data class Break(val next: Game?, val last: Game?) : HeroState
}

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR

/** Un match terminé reste à l'affiche 18 heures, sauf si le suivant commence dans moins de 6 heures. */
fun heroState(games: List<Game>, now: Long): HeroState {
    liveGame(games, now)?.let { return HeroState.Live(it) }
    val next = nextGame(games, now)
    val last = games.lastOrNull { it.phase == GamePhase.FINAL }
    val recent = last != null && now - last.startMillis < 21 * HOUR
    if (recent && (next == null || next.startMillis - now > 6 * HOUR)) return HeroState.Result(last, next)
    if (next != null && next.startMillis - now < 10 * DAY) return HeroState.Upcoming(next)
    return HeroState.Break(next, last)
}

fun liveGame(games: List<Game>, now: Long): Game? =
    games.firstOrNull { it.phase.isLive || (it.phase == GamePhase.PREGAME && now - it.startMillis > 0) }
        ?.takeIf { now - it.startMillis < 12 * HOUR }

/** Calendrier où le match simulé prend place comme un vrai. Un vrai match en direct passe toujours avant lui. */
fun withSimulation(games: List<Game>, simulated: Game?, now: Long): List<Game> =
    if (simulated == null || liveGame(games, now) != null) games else (games + simulated).sortedBy { it.startMillis }

fun nextGame(games: List<Game>, now: Long): Game? =
    games.filter { it.phase.isAhead && it.startMillis > now - 4 * HOUR }.minByOrNull { it.startMillis }

/** Calendrier séparé pour l'onglet Matchs. */
data class SplitSchedule(
    val live: List<Game>,
    /** Du plus récent au plus ancien. */
    val past: List<Game>,
    /** Du prochain au plus lointain. */
    val upcoming: List<Game>,
)

/** Un match reporté ou annulé suit sa date. Un match dont l'état n'a pas été rafraîchi depuis 12 heures est passé. */
fun splitSchedule(games: List<Game>, now: Long): SplitSchedule {
    val sorted = games.sortedBy { it.startMillis }
    val (live, others) = sorted.partition { it.phase.isLive && now - it.startMillis < 12 * HOUR }
    val (past, upcoming) = others.partition {
        when {
            it.phase == GamePhase.FINAL || it.phase.isLive -> true
            it.phase.isAhead -> now - it.startMillis >= 12 * HOUR
            else -> it.startMillis < now
        }
    }
    return SplitSchedule(live, past.asReversed(), upcoming)
}

fun upcomingGames(games: List<Game>, now: Long, count: Int): List<Game> =
    games.filter { it.phase.isAhead && it.startMillis > now }.sortedBy { it.startMillis }.take(count)

fun lastResults(games: List<Game>, count: Int): List<Game> =
    games.filter { it.phase == GamePhase.FINAL && it.type != GameType.PRESEASON }.takeLast(count)

data class PointsStep(val gameNumber: Int, val game: Game, val total: Int)

/** Points cumulés par une équipe, match par match, en saison régulière. */
fun pointsProgress(games: List<Game>, team: String = MY_TEAM): List<PointsStep> {
    var total = 0
    return games.filter { it.type == GameType.REGULAR && it.phase == GamePhase.FINAL }
        .sortedBy { it.startMillis }
        .mapIndexedNotNull { index, game ->
            total += when (game.outcomeFor(team) ?: return@mapIndexedNotNull null) {
                Outcome.WIN -> 2
                Outcome.OT_LOSS -> 1
                Outcome.LOSS -> 0
            }
            PointsStep(index + 1, game, total)
        }
}

/** Nombre de matchs de la saison régulière, lu dans le calendrier et jamais supposé. */
fun regularSeasonLength(games: List<Game>): Int? =
    games.count { it.type == GameType.REGULAR && it.phase != GamePhase.CANCELLED }.takeIf { it > 0 }

data class PlayoffRace(
    val row: StandingRow,
    val inPlayoffs: Boolean,
    /** Équipe à laquelle on se compare : dernière qualifiée ou première exclue. */
    val rival: StandingRow,
    /** Points d'avance (en séries) ou de retard (hors séries). Jamais négatif. */
    val gap: Int,
    val remaining: Int?,
    val rivalRemaining: Int?,
    /** Rythme de points projeté sur la saison complète. */
    val projectedPoints: Int?,
)

/**
 * Course aux séries : trois premiers de chaque division et deux équipes repêchées par association.
 * Le rang de quatrième as est nul pour les trois premiers d'une division.
 */
fun playoffRace(standings: Standings, seasonLength: Int?, team: String = MY_TEAM): PlayoffRace? {
    val row = standings.rows.firstOrNull { it.team.abbrev == team } ?: return null
    val conference = standings.rows.filter { it.conference == row.conference }
    val lastIn = conference.firstOrNull { it.wildcardRank == WILDCARD_SPOTS } ?: return null
    val firstOut = conference.firstOrNull { it.wildcardRank == WILDCARD_SPOTS + 1 } ?: return null
    val inPlayoffs = row.wildcardRank <= WILDCARD_SPOTS
    val rival = if (inPlayoffs) firstOut else lastIn
    return PlayoffRace(
        row = row,
        inPlayoffs = inPlayoffs,
        rival = rival,
        gap = kotlin.math.abs(row.points - rival.points),
        remaining = seasonLength?.let { (it - row.games).coerceAtLeast(0) },
        rivalRemaining = seasonLength?.let { (it - rival.games).coerceAtLeast(0) },
        projectedPoints = seasonLength?.takeIf { row.games > 0 }
            ?.let { Math.round(row.points.toDouble() / row.games * it).toInt() },
    )
}

const val WILDCARD_SPOTS = 2

/** Groupes du tableau des quatrièmes as, dans l'ordre d'affichage. */
data class WildcardTable(val conference: String, val divisions: List<Pair<String, List<StandingRow>>>, val wildcards: List<StandingRow>)

fun wildcardTables(standings: Standings, team: String = MY_TEAM): List<WildcardTable> {
    val mine = standings.rows.firstOrNull { it.team.abbrev == team }
    return standings.rows.groupBy { it.conference }
        .toList()
        .sortedBy { (conference, _) -> if (conference == mine?.conference) 0 else 1 }
        .map { (_, rows) ->
            WildcardTable(
                conference = rows.first().conferenceName,
                divisions = rows.groupBy { it.divisionName }.toList()
                    .sortedBy { (name, _) -> if (name == mine?.divisionName) "" else name }
                    .map { (name, list) -> name to list.filter { it.wildcardRank == 0 }.sortedBy { it.divisionRank } },
                wildcards = rows.filter { it.wildcardRank > 0 }.sortedBy { it.wildcardRank },
            )
        }
}

/** Série en cours ou la plus récente de l'équipe dans un tableau éliminatoire. */
fun currentSeries(bracket: Bracket, team: String = MY_TEAM): BracketSeries? =
    bracket.series.filter { it.top?.abbrev == team || it.bottom?.abbrev == team }.maxByOrNull { it.round }
