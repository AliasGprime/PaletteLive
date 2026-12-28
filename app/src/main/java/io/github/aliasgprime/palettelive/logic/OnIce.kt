package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

private fun clock(period: Period, second: Int) = (period.number - 1) * 1200 + second

/** Ailiers et centre d'abord, puis les défenseurs. */
fun List<IcePlayer>.inIceOrder(): List<IcePlayer> =
    sortedWith(compareBy({ "LCRD".indexOf(it.position).let { i -> if (i < 0) 9 else i } }, { it.number ?: 100 }))

/**
 * Joueurs d'une équipe au banc des punitions, d'après le fil du match. Un but en avantage numérique met fin à la
 * punition mineure qui achevait la première, ou à la première moitié d'une double mineure.
 */
fun penaltyBox(feed: GameFeed, team: String, period: Period, second: Int): List<IcePlayer> {
    class Term(val penalty: Penalty, val start: Int, var end: Int, val offset: Boolean)

    fun start(p: Penalty) = clock(p.period, AlertEngine.seconds(p.time))
    val counted = feed.penalties.filter { it.minutes in listOf(2, 4, 5) }
    val terms = counted.filter { it.team == team }.map { p ->
        // Deux punitions semblables au même instant s'annulent : un but n'y change rien.
        val offset = counted.any { it.team != team && it.minutes == p.minutes && start(it) == start(p) }
        Term(p, start(p), start(p) + p.minutes * 60, offset)
    }
    for (goal in feed.goals.filter { it.team != team && it.strength == Strength.POWER_PLAY }) {
        val at = clock(goal.period, AlertEngine.seconds(goal.time))
        val ended = terms.filter { it.start < at && it.end > at && it.penalty.minutes != 5 && !it.offset }.minByOrNull { it.end } ?: continue
        ended.end = if (ended.end - at > 120) at + 120 else at
    }
    val now = clock(period, second)
    return terms.filter { it.start <= now && it.end > now }.sortedBy { it.end }.map { term ->
        val known = feed.roster.firstOrNull { it.id == term.penalty.boxId }
        (known ?: IcePlayer(term.penalty.boxId ?: 0, term.penalty.player.orEmpty())).copy(remaining = term.end - now)
    }
}

/** Joueurs sur la glace à un moment d'un match terminé, d'après le relevé officiel des présences. */
fun onIceAt(feed: GameFeed, shifts: List<Shift>, period: Period, second: Int): OnIce? {
    if (period.type == PeriodType.SO) return null
    val players = feed.roster.associateBy { it.id }
    fun side(team: String): IceSide {
        val on = shifts.filter { it.team == team && it.period == period.number && second in it.start until it.end }
            .mapNotNull { players[it.playerId] }.distinct()
        return IceSide(
            skaters = on.filter { it.position != "G" }.inIceOrder(),
            goalie = on.firstOrNull { it.position == "G" },
            box = penaltyBox(feed, team, period, second),
        )
    }
    return OnIce(home = side(feed.game.home.team.abbrev), away = side(feed.game.away.team.abbrev))
        .takeIf { it.home.skaters.isNotEmpty() && it.away.skaters.isNotEmpty() }
}

/**
 * En direct, la LNH vide parfois le banc des punitions trop tôt. Si une équipe a moins de patineurs que l'autre, on le
 * complète d'après le fil du match.
 */
fun OnIce.withMissingBox(feed: GameFeed): OnIce {
    val game = feed.game
    val period = game.period ?: return this
    val left = game.clock?.seconds ?: return this
    val full = if (period.type == PeriodType.OT && game.type != GameType.PLAYOFF) 300 else 1200
    // Un gardien retiré ajoute un patineur.
    fun strength(side: IceSide) = side.skaters.size - if (side.goalie == null) 1 else 0
    fun fix(side: IceSide, other: IceSide, team: String) =
        if (side.box.isNotEmpty() || strength(side) >= strength(other)) side else side.copy(box = penaltyBox(feed, team, period, full - left))
    return copy(home = fix(home, away, game.home.team.abbrev), away = fix(away, home, game.away.team.abbrev))
}
