package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

/**
 * Statistiques d'équipe à un moment du match, recalculées à partir des événements. La LNH ne publie que le total du
 * moment présent : une simulation en a besoin pour ne pas dévoiler la suite. Mêmes catégories et même écriture que la source.
 */
fun teamStats(feed: GameFeed): List<TeamStat> {
    val home = feed.game.home.team.abbrev
    val away = feed.game.away.team.abbrev
    val events = feed.events.filter { it.period.type != PeriodType.SO }
    fun count(team: String, vararg kinds: String) = events.count { it.team == team && it.kind in kinds }
    fun stat(category: String, value: (team: String, other: String) -> Any) =
        TeamStat(category, home = "${value(home, away)}", away = "${value(away, home)}")

    // Deux punitions de même durée au même instant s'annulent : aucune ne donne d'avantage numérique.
    fun chances(team: String, other: String): Int {
        fun at(of: String) = feed.penalties.filter { it.team == of && it.minutes in listOf(2, 4, 5) }
            .groupingBy { Triple(it.period, it.time, it.minutes) }.eachCount()
        val mine = at(team)
        return at(other).entries.sumOf { (key, n) -> (n - (mine[key] ?: 0)).coerceAtLeast(0) }
    }
    val faceoffs = events.count { it.kind == "faceoff" }
    return listOfNotNull(
        stat("sog") { team, _ -> count(team, "shot-on-goal", "goal") },
        if (faceoffs == 0) null else stat("faceoffWinningPctg") { team, _ -> count(team, "faceoff").toDouble() / faceoffs },
        stat("powerPlay") { team, other ->
            "${feed.goals.count { it.team == team && it.strength == Strength.POWER_PLAY }}/${chances(team, other)}"
        },
        stat("pim") { team, _ -> feed.penalties.filter { it.team == team }.sumOf { it.minutes } },
        stat("hits") { team, _ -> count(team, "hit") },
        // Un tir bloqué est inscrit au nom du tireur; celui qu'arrête un coéquipier ne compte pas.
        stat("blockedShots") { _, other -> events.count { it.kind == "blocked-shot" && it.team == other && it.reason == "blocked" } },
        stat("giveaways") { team, _ -> count(team, "giveaway") },
        stat("takeaways") { team, _ -> count(team, "takeaway") },
    )
}

/** Avantage numérique après le dernier événement connu, d'après le nombre de joueurs que la source y attache. */
fun powerPlayAt(feed: GameFeed, period: Period, second: Int): PowerPlay? {
    val code = feed.events.lastOrNull { it.situation != null }?.situation ?: return null
    if (code.length != 4 || code.any { !it.isDigit() }) return null
    val (awayGoalie, awaySkaters, homeSkaters, homeGoalie) = code.map { it.digitToInt() }
    if (awaySkaters + homeSkaters <= 2) return null
    // Un gardien retiré ajoute un patineur sans créer d'avantage numérique.
    val away = awaySkaters - if (awayGoalie == 0) 1 else 0
    val home = homeSkaters - if (homeGoalie == 0) 1 else 0
    if (away == home) return null
    val homeAhead = home > away
    val short = if (homeAhead) feed.game.away.team.abbrev else feed.game.home.team.abbrev
    fun clock(p: Period, s: Int) = (p.number - 1) * 1200 + s
    val now = clock(period, second)
    val left = feed.penalties.filter { it.team == short && it.minutes in listOf(2, 4, 5) }
        .map { clock(it.period, AlertEngine.seconds(it.time)) + it.minutes * 60 - now }
        .filter { it > 0 }
    // La punition a pris fin depuis le dernier événement.
    if (left.isEmpty()) return null
    return PowerPlay(
        team = if (homeAhead) feed.game.home.team.abbrev else feed.game.away.team.abbrev,
        own = maxOf(home, away),
        other = minOf(home, away),
        // Avec plusieurs punitions en cours, on ne devine pas laquelle finit d'abord.
        remaining = left.singleOrNull()?.let(GameSimulation::clockText),
    )
}
