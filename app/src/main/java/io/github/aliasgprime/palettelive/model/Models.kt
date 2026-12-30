package io.github.aliasgprime.palettelive.model

import kotlinx.serialization.Serializable

/** Code LNH de l'équipe suivie par l'application. */
const val MY_TEAM = "MTL"

@Serializable
enum class GamePhase { UPCOMING, PREGAME, LIVE, INTERMISSION, FINAL, POSTPONED, SUSPENDED, CANCELLED }

val GamePhase.isLive get() = this == GamePhase.LIVE || this == GamePhase.INTERMISSION

/** Le match n'a pas encore commencé et aura lieu à l'heure prévue. */
val GamePhase.isAhead get() = this == GamePhase.UPCOMING || this == GamePhase.PREGAME

@Serializable
enum class PeriodType { REG, OT, SO }

@Serializable
enum class GameType(val code: Int) {
    PRESEASON(1), REGULAR(2), PLAYOFF(3), OTHER(0);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

@Serializable
data class Period(val number: Int, val type: PeriodType, val regulation: Int = 3) {
    /** 1 pour la première prolongation, 2 pour la deuxième, etc. */
    val overtimeNumber get() = (number - regulation).coerceAtLeast(1)
}

@Serializable
data class Clock(val remaining: String, val seconds: Int, val running: Boolean,
    /** Moment où ce temps a été reçu pour la première fois : la LNH renvoie parfois deux fois le même relevé. */
    val since: Long? = null,
)

@Serializable
data class Team(
    val id: Int = 0,
    val abbrev: String,
    /** Nom courant, par exemple « Canadiens ». */
    val name: String = abbrev,
    val place: String = "",
    val logo: String? = null,
    val darkLogo: String? = null,
)

@Serializable
data class Side(
    val team: Team,
    val score: Int? = null,
    val shots: Int? = null,
    val record: String? = null,
)

@Serializable
data class Broadcast(val network: String, val country: String)

/** Avantage numérique en cours, vu du côté de l'équipe avantagée. */
@Serializable
data class PowerPlay(val team: String, val own: Int, val other: Int, val remaining: String?)

@Serializable
data class SeriesStatus(val round: Int, val homeWins: Int, val awayWins: Int, val gameNumber: Int?, val needed: Int = 4)

@Serializable
data class Game(
    val id: Long,
    val season: Int,
    val type: GameType,
    val date: String,
    val startMillis: Long,
    val timeTbd: Boolean = false,
    val venue: String? = null,
    val phase: GamePhase,
    val home: Side,
    val away: Side,
    val period: Period? = null,
    val clock: Clock? = null,
    /** Période où le match s'est terminé (REG, OT ou SO). */
    val endedIn: PeriodType? = null,
    val broadcasts: List<Broadcast> = emptyList(),
    val powerPlay: PowerPlay? = null,
    val series: SeriesStatus? = null,
) {
    fun involves(abbrev: String) = home.team.abbrev == abbrev || away.team.abbrev == abbrev
    fun side(abbrev: String): Side? = when (abbrev) {
        home.team.abbrev -> home
        away.team.abbrev -> away
        else -> null
    }
    fun opponentOf(abbrev: String): Side = if (home.team.abbrev == abbrev) away else home
    fun isHome(abbrev: String) = home.team.abbrev == abbrev
}

enum class Outcome { WIN, LOSS, OT_LOSS }

/** Résultat du point de vue d'une équipe, ou null si le match n'est pas terminé. */
fun Game.outcomeFor(abbrev: String): Outcome? {
    if (phase != GamePhase.FINAL) return null
    val own = side(abbrev)?.score ?: return null
    val other = opponentOf(abbrev).score ?: return null
    return when {
        own > other -> Outcome.WIN
        type != GameType.PLAYOFF && endedIn != null && endedIn != PeriodType.REG -> Outcome.OT_LOSS
        else -> Outcome.LOSS
    }
}

@Serializable
enum class Strength { EVEN, POWER_PLAY, SHORT_HANDED, PENALTY_SHOT }

@Serializable
data class Goal(
    val eventId: Int,
    val period: Period,
    val time: String,
    val team: String,
    val scorerId: Long?,
    val scorer: String?,
    val scorerTotal: Int?,
    val assists: List<Assist> = emptyList(),
    val homeScore: Int,
    val awayScore: Int,
    val strength: Strength = Strength.EVEN,
    val emptyNet: Boolean = false,
)

@Serializable
data class Assist(val playerId: Long, val name: String, val total: Int?)

@Serializable
data class Penalty(
    val eventId: Int,
    val period: Period,
    val time: String,
    val team: String,
    val player: String?,
    val drawnBy: String?,
    val minutes: Int,
    val descKey: String,
    val typeCode: String = "",
    /** Joueur assis au banc : un coéquipier purge la punition d'un gardien ou de l'équipe. */
    val boxId: Long? = null,
)

@Serializable
data class ShootoutAttempt(val team: String, val player: String?, val scored: Boolean)

@Serializable
data class PeriodCount(val period: Period, val home: Int, val away: Int)

/**
 * Position sur la glace, en pieds à partir du centre. Le visiteur défend toujours à gauche (`x` négatif) et l'équipe
 * locale à droite, comme au tableau indicateur, même si les équipes changent de côté à chaque période.
 */
@Serializable
data class Spot(val x: Float, val y: Float)

@Serializable
data class PlayEvent(
    val eventId: Int,
    val period: Period,
    val time: String,
    val kind: String,
    val team: String? = null,
    val player: String? = null,
    val otherPlayer: String? = null,
    val reason: String? = null,
    /** Absente pour un arrêt de jeu, un changement de période ou un tir de barrage. */
    val spot: Spot? = null,
    val shotType: String? = null,
    val goalie: String? = null,
    /** Gardien et patineurs du visiteur, puis patineurs et gardien de l'équipe locale : « 1551 » à forces égales. */
    val situation: String? = null,
)

@Serializable
data class IcePlayer(
    val id: Long,
    val name: String,
    val number: Int? = null,
    val position: String = "",
    /** Secondes de punition qui restent. */
    val remaining: Int? = null,
    /** Secondes de jeu depuis son arrivée sur la glace, si la source le dit. */
    val since: Int? = null,
)

@Serializable
data class IceSide(val skaters: List<IcePlayer>, val goalie: IcePlayer?, val box: List<IcePlayer>)

/** Joueurs sur la glace et au banc des punitions au moment du relevé. */
@Serializable
data class OnIce(val home: IceSide, val away: IceSide)

/** Présence sur la glace, en secondes depuis le début de la période. */
@Serializable
data class Shift(val playerId: Long, val team: String, val period: Int, val start: Int, val end: Int)

/** Chances de gagner du visiteur, de 0 à 1; celles de l'équipe locale sont le reste. */
@Serializable
data class BetPoint(val at: Long, val away: Float)

/** `found` est faux si aucun marché n'existe pour ce match. */
@Serializable
data class GameBets(val found: Boolean = false, val points: List<BetPoint> = emptyList())

/** Contestation ayant pu mener à l'annulation d'un but. */
@Serializable
data class Challenge(val period: Period, val time: String, val reason: String)

/** Tout ce que fournit le fil des événements en un seul appel. */
@Serializable
data class GameFeed(
    val game: Game,
    val goals: List<Goal> = emptyList(),
    val penalties: List<Penalty> = emptyList(),
    val shootout: List<ShootoutAttempt> = emptyList(),
    val goalsByPeriod: List<PeriodCount> = emptyList(),
    val shotsByPeriod: List<PeriodCount> = emptyList(),
    val events: List<PlayEvent> = emptyList(),
    val challenges: List<Challenge> = emptyList(),
    val roster: List<IcePlayer> = emptyList(),
    /** Absent à l'entracte, aux tirs de barrage et une fois le match terminé. */
    val onIce: OnIce? = null,
)

@Serializable
data class SkaterLine(
    val id: Long,
    val name: String,
    val number: Int?,
    val position: String,
    val goals: Int,
    val assists: Int,
    val points: Int,
    val plusMinus: Int,
    val shots: Int,
    val hits: Int,
    val blocks: Int,
    val pim: Int,
    val toi: String,
)

@Serializable
data class GoalieLine(
    val id: Long,
    val name: String,
    val number: Int?,
    val saves: Int,
    val shotsAgainst: Int,
    val goalsAgainst: Int,
    val savePct: Double?,
    val toi: String,
    val decision: String?,
    val starter: Boolean,
)

@Serializable
data class TeamBox(val skaters: List<SkaterLine> = emptyList(), val goalies: List<GoalieLine> = emptyList())

@Serializable
data class GameBox(val phase: GamePhase, val home: TeamBox, val away: TeamBox)

@Serializable
data class TeamStat(val category: String, val home: String, val away: String)

@Serializable
data class GameRail(
    val phase: GamePhase? = null,
    val stats: List<TeamStat> = emptyList(),
    val seasonSeries: List<Game> = emptyList(),
    val referees: List<String> = emptyList(),
    val linesmen: List<String> = emptyList(),
    val homeCoach: String? = null,
    val awayCoach: String? = null,
    val homeScratches: List<String> = emptyList(),
    val awayScratches: List<String> = emptyList(),
)

@Serializable
data class Star(
    val rank: Int,
    val playerId: Long,
    val name: String,
    val team: String,
    val position: String,
    val goals: Int?,
    val assists: Int?,
    val savePct: Double?,
    val headshot: String? = null,
)

@Serializable
data class GameSummary(val game: Game, val stars: List<Star> = emptyList())

@Serializable
data class StandingRow(
    val team: Team,
    val fullName: String,
    val conference: String,
    val conferenceName: String,
    val division: String,
    val divisionName: String,
    val divisionRank: Int,
    val conferenceRank: Int,
    val leagueRank: Int,
    val wildcardRank: Int,
    val games: Int,
    val wins: Int,
    val losses: Int,
    val otLosses: Int,
    val points: Int,
    val pointPct: Double,
    val regulationWins: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val homeRecord: String,
    val roadRecord: String,
    val last10: String,
    val streakCode: String,
    val streakCount: Int,
    val clinch: String? = null,
) {
    val record get() = "$wins-$losses-$otLosses"
}

@Serializable
data class Standings(val date: String, val season: Int, val rows: List<StandingRow>)

@Serializable
data class RosterPlayer(
    val id: Long,
    val name: String,
    val number: Int?,
    val position: String,
    val shoots: String?,
    val heightCm: Int?,
    val weightKg: Int?,
    val birthDate: String?,
    val birthPlace: String?,
    val headshot: String?,
)

@Serializable
data class SkaterStats(
    val id: Long,
    val name: String,
    val position: String,
    val headshot: String?,
    val games: Int,
    val goals: Int,
    val assists: Int,
    val points: Int,
    val plusMinus: Int,
    val pim: Int,
    val ppGoals: Int,
    val shots: Int,
    val shootingPct: Double,
    val avgToiSeconds: Int,
)

@Serializable
data class GoalieStats(
    val id: Long,
    val name: String,
    val headshot: String?,
    val games: Int,
    val wins: Int,
    val losses: Int,
    val otLosses: Int,
    val gaa: Double,
    val savePct: Double,
    val shutouts: Int,
)

@Serializable
data class ClubStats(
    val season: Int,
    val type: GameType,
    val skaters: List<SkaterStats>,
    val goalies: List<GoalieStats>,
)

@Serializable
data class StatLine(
    val games: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val pim: Int = 0,
    val shots: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val otLosses: Int = 0,
    val gaa: Double? = null,
    val savePct: Double? = null,
    val shutouts: Int = 0,
)

@Serializable
data class SeasonLine(val season: Int, val team: String, val stats: StatLine)

@Serializable
data class Player(
    val id: Long,
    val name: String,
    val number: Int?,
    val position: String,
    val team: String?,
    val teamName: String?,
    val headshot: String?,
    val birthDate: String?,
    val birthPlace: String?,
    val heightCm: Int?,
    val weightKg: Int?,
    val shoots: String?,
    val draft: Draft?,
    val season: Int?,
    val seasonStats: StatLine?,
    val career: StatLine?,
    val careerPlayoffs: StatLine?,
    val seasons: List<SeasonLine>,
    val active: Boolean,
) {
    val isGoalie get() = position == "G"
}

@Serializable
data class Draft(val year: Int, val round: Int, val overall: Int, val team: String)

@Serializable
data class LogEntry(
    val gameId: Long,
    val date: String,
    val opponent: String,
    val home: Boolean,
    val goals: Int,
    val assists: Int,
    val points: Int,
    val plusMinus: Int,
    val shots: Int,
    val toi: String,
    val decision: String?,
    val savePct: Double?,
    val goalsAgainst: Int?,
    val shotsAgainst: Int?,
)

@Serializable
data class GameLog(val season: Int, val type: GameType, val entries: List<LogEntry>)

@Serializable
data class BracketSeries(
    val letter: String,
    val round: Int,
    val top: Team?,
    val bottom: Team?,
    val topSeed: String?,
    val bottomSeed: String?,
    val topWins: Int,
    val bottomWins: Int,
    val winnerId: Int? = null,
)

@Serializable
data class Bracket(val year: Int, val series: List<BracketSeries>)

@Serializable
data class NewsItem(
    val title: String,
    val source: String,
    val url: String,
    val publishedMillis: Long,
    val excerpt: String? = null,
    val english: Boolean = false,
)

@Serializable
data class Injury(
    val player: String,
    val position: String?,
    val status: String,
    val bodyPart: String?,
    val side: String?,
    val returnDate: String?,
    val updated: String?,
)

@Serializable
data class Transaction(val date: String, val description: String)

@Serializable
data class DayScores(val date: String, val previous: String?, val next: String?, val games: List<Game>)
