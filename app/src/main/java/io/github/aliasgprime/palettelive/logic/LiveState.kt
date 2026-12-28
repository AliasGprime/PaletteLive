package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

fun Game.periodLength(): Int = if (period?.type == PeriodType.OT && type != GameType.PLAYOFF) 300 else 1200

private fun clock(period: Period, time: String) = (period.number - 1) * 1200 + AlertEngine.seconds(time)

/** Secondes de jeu depuis le début du match, sans les tirs de barrage. */
fun playClock(feed: GameFeed): Int? {
    val game = feed.game
    val period = game.period
    if (game.phase == GamePhase.LIVE && period != null && period.type != PeriodType.SO) {
        val left = game.clock?.seconds ?: return null
        return (period.number - 1) * 1200 + game.periodLength() - left
    }
    if (game.phase == GamePhase.INTERMISSION && period != null) return period.number * 1200
    return feed.events.lastOrNull { it.period.type != PeriodType.SO }?.let { clock(it.period, it.time) }
}

/** Secondes de jeu écoulées depuis un événement. */
fun secondsSince(feed: GameFeed, period: Period, time: String): Int? =
    playClock(feed)?.let { (it - clock(period, time)).coerceAtLeast(0) }

private val PLAYS = setOf(
    "goal", "shot-on-goal", "missed-shot", "blocked-shot", "failed-shot-attempt", "hit", "faceoff", "penalty",
    "delayed-penalty", "giveaway", "takeaway", "stoppage", "period-start", "period-end",
)

fun lastPlay(feed: GameFeed): PlayEvent? = feed.events.lastOrNull { it.kind in PLAYS }

/** Tirs tentés par équipe dans les cinq minutes qui précèdent chaque instant `times`, en secondes de jeu. */
data class Momentum(val times: List<Int>, val away: List<Int>, val home: List<Int>)

const val MOMENTUM_WINDOW = 300
private const val MOMENTUM_STEP = 30
private const val MOMENTUM_LIVE_SPAN = 1200
private val ATTEMPTS = setOf("goal", "shot-on-goal", "missed-shot", "blocked-shot", "failed-shot-attempt")

/** Les vingt dernières minutes d'un match en cours, ou tout le match une fois terminé. `null` avant deux minutes de jeu. */
fun momentum(feed: GameFeed): Momentum? {
    val end = playClock(feed) ?: return null
    if (end < 120) return null
    val attempts = feed.events.filter { it.kind in ATTEMPTS && it.period.type != PeriodType.SO }
        .map { clock(it.period, it.time) to it.team }
    val start = if (feed.game.phase.isLive) (end - MOMENTUM_LIVE_SPAN).coerceAtLeast(0) else 0
    val times = (end downTo start step MOMENTUM_STEP).toList().reversed()
    fun counts(team: String) = times.map { t -> attempts.count { (at, by) -> by == team && at <= t && at > t - MOMENTUM_WINDOW } }
    return Momentum(times, counts(feed.game.away.team.abbrev), counts(feed.game.home.team.abbrev))
}

data class GoalieDuel(val name: String, val saves: Int, val shots: Int) {
    val savePct: Double? get() = if (shots == 0) null else saves.toDouble() / shots
}

/** Gardiens utilisés par une équipe, dans l'ordre. Un but dans un filet désert n'est au compte de personne. */
fun goaliesOf(feed: GameFeed, team: String): List<GoalieDuel> {
    val faced = feed.events.filter {
        it.period.type != PeriodType.SO && it.team != null && it.team != team && it.goalie != null && (it.kind == "shot-on-goal" || it.kind == "goal")
    }
    val lines = faced.groupBy { it.goalie!! }.map { (name, shots) -> GoalieDuel(name, shots.count { it.kind != "goal" }, shots.size) }
    val side = if (feed.game.home.team.abbrev == team) feed.onIce?.home else feed.onIce?.away
    val now = side?.goalie?.name?.takeIf { name -> lines.none { it.name == name } } ?: return lines
    return lines + GoalieDuel(now, 0, 0)
}

/** But à mettre en évidence : tout juste apparu, ou marqué depuis moins d'une minute de jeu à l'ouverture de la page. */
fun freshGoal(known: Set<Int>?, feed: GameFeed, tolerance: Int): Goal? {
    val goal = feed.goals.lastOrNull() ?: return null
    if (known != null && goal.eventId in known) return null
    if (feed.game.phase == GamePhase.FINAL) return goal.takeIf { known != null }
    if (!feed.game.phase.isLive) return null
    val age = secondsSince(feed, goal.period, goal.time) ?: return null
    return goal.takeIf { age <= if (known == null) 60 else tolerance }
}

/**
 * Temps de présence approximatif en direct. La LNH dit qui est sur la glace, mais pas depuis quand : on le déduit du
 * moment où un joueur apparaît entre deux relevés. Rien n'est donné pour ceux qui y étaient déjà au premier relevé.
 */
class IceTracker {
    private var last: Int? = null
    private val since = HashMap<Long, Int?>()

    fun update(feed: GameFeed): Map<Long, Int> {
        val ice = feed.onIce
        val now = playClock(feed)
        if (ice == null || now == null) {
            last = null
            since.clear()
            return emptyMap()
        }
        if (last.let { it != null && now < it - 5 }) {
            last = null
            since.clear()
        }
        val before = last
        val periodStart = (feed.game.period!!.number - 1) * 1200
        val on = (ice.home.skaters + ice.away.skaters).map { it.id }
        since.keys.retainAll(on.toSet())
        for (id in on) if (id !in since) {
            since[id] = when {
                before == null -> periodStart.takeIf { now - periodStart <= 30 }
                now - before > 60 -> null
                else -> (before + now) / 2
            }
        }
        last = maxOf(now, before ?: now)
        return since.mapNotNull { (id, from) -> from?.let { id to (now - it).coerceAtLeast(0) } }.toMap()
    }
}
