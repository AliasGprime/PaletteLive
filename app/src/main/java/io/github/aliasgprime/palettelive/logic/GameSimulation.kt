package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*

/**
 * Rejoue un match terminé. `at` reconstruit le relevé que l'API aurait fourni après un certain
 * nombre de secondes de jeu, à partir des vrais événements du match.
 */
class GameSimulation(
    private val source: GameFeed,
    private val refusedGoal: Boolean,
    /** Durée d'affichage du but refusé, en secondes de jeu. À grande vitesse, il faut l'allonger pour qu'un relevé le voie. */
    private val refusedVisible: Int = REFUSED_VISIBLE_SECONDS,
    private val shifts: List<Shift> = emptyList(),
) {

    private sealed interface Segment {
        val length: Int
        data class Before(override val length: Int) : Segment
        data class Play(val period: Period, override val length: Int, val full: Int) : Segment
        data class Break(val after: Period, override val length: Int) : Segment
        data class Shootout(val period: Period, override val length: Int) : Segment
    }

    private val periods: List<Period> = source.events.map { it.period }.distinct().sortedBy { it.number }

    private val segments: List<Segment> = buildList {
        add(Segment.Before(PREGAME_SECONDS))
        periods.forEachIndexed { index, period ->
            if (period.type == PeriodType.SO) {
                add(Segment.Shootout(period, SHOOTOUT_SECONDS))
            } else {
                val full = fullLength(period)
                val end = if (index == periods.lastIndex && period.type == PeriodType.OT) {
                    source.events.filter { it.period == period }.maxOf { AlertEngine.seconds(it.time) }
                } else {
                    full
                }
                add(Segment.Play(period, end.coerceAtLeast(1), full))
            }
            val next = periods.getOrNull(index + 1)
            if (next != null && next.type != PeriodType.SO) add(Segment.Break(period, INTERMISSION_SECONDS))
        }
    }

    val totalSeconds: Int = segments.sumOf { it.length }

    /** But fictif de l'adversaire, compté puis annulé, au milieu de la première période. */
    private val refused: Goal? = if (!refusedGoal || periods.isEmpty()) null else buildRefusedGoal()

    /** Un vrai but, ou la fin de la période, met fin à l'affichage du but refusé. */
    private fun refusedWindow(time: Int, goals: List<Int>): Int =
        minOf(refusedVisible, (goals.filter { it > time }.minOrNull() ?: 1200) - time)

    private val refusedEnd: Int? = refused?.let { fake ->
        val time = AlertEngine.seconds(fake.time)
        time + refusedWindow(time, source.goals.filter { it.period == fake.period }.map { AlertEngine.seconds(it.time) })
    }

    private fun buildRefusedGoal(): Goal {
        val first = periods.first()
        val taken = source.goals.filter { it.period == first }.map { AlertEngine.seconds(it.time) }
        // Le moment qui laisse le but affiché le plus longtemps avant un vrai but, puis le plus loin des autres.
        val time = (180..1080 step 30).maxWith(
            compareBy({ t -> refusedWindow(t, taken) }, { t -> taken.minOfOrNull { kotlin.math.abs(it - t) } ?: 1200 }),
        )
        val opponent = source.game.opponentOf(MY_TEAM).team.abbrev
        val before = source.goals.filter { it.period == first && AlertEngine.seconds(it.time) <= time }
        val home = before.count { it.team == source.game.home.team.abbrev }
        val away = before.size - home
        val opponentHome = source.game.home.team.abbrev == opponent
        return Goal(
            eventId = REFUSED_EVENT_ID,
            period = first,
            time = clockText(time),
            team = opponent,
            scorerId = null,
            scorer = null,
            scorerTotal = null,
            homeScore = home + if (opponentHome) 1 else 0,
            awayScore = away + if (opponentHome) 0 else 1,
        )
    }

    fun at(elapsed: Int): GameFeed {
        var rest = elapsed.coerceAtLeast(0)
        for (segment in segments) {
            if (rest < segment.length) return snapshot(segment, rest)
            rest -= segment.length
        }
        return source
    }

    private fun snapshot(segment: Segment, second: Int): GameFeed = when (segment) {
        is Segment.Before -> build(GamePhase.PREGAME, periods.firstOrNull(), 0, null) { false }
        is Segment.Play -> build(
            GamePhase.LIVE,
            segment.period,
            segment.full - second,
            second to segment.period,
        ) { it.first.number < segment.period.number || (it.first == segment.period && it.second <= second) }
        is Segment.Break -> build(
            GamePhase.INTERMISSION,
            segment.after,
            segment.length - second,
            null,
        ) { it.first.number <= segment.after.number }
        is Segment.Shootout -> build(GamePhase.LIVE, segment.period, 0, null) { it.first.number < segment.period.number }
            .let { feed ->
                val shown = source.shootout.size * second / segment.length
                feed.copy(shootout = source.shootout.take(shown))
            }
    }

    private fun build(
        phase: GamePhase,
        period: Period?,
        remaining: Int,
        playing: Pair<Int, Period>?,
        visible: (Pair<Period, Int>) -> Boolean,
    ): GameFeed {
        fun seen(p: Period, time: String) = visible(p to AlertEngine.seconds(time))
        var goals = source.goals.filter { seen(it.period, it.time) }
        val fake = refused
        val showFake = fake != null && playing != null && playing.second == fake.period &&
            playing.first in AlertEngine.seconds(fake.time) until refusedEnd!!
        if (showFake && goals.none { it.period == fake.period && AlertEngine.seconds(it.time) > AlertEngine.seconds(fake.time) }) {
            goals = goals + fake
        }
        val events = source.events.filter { seen(it.period, it.time) && it.kind != "game-end" }
        val homeAbbrev = source.game.home.team.abbrev
        fun count(list: List<PeriodCount>) = list.filter { visible(it.period to 0) }
        val shots = count(source.shotsByPeriod).map { full ->
            val inPeriod = events.filter { it.period == full.period && (it.kind == "shot-on-goal" || it.kind == "goal") }
            PeriodCount(full.period, inPeriod.count { it.team == homeAbbrev }, inPeriod.count { it.team != homeAbbrev })
        }
        val byPeriod = count(source.goalsByPeriod).map { full ->
            val inPeriod = goals.filter { it.period == full.period }
            PeriodCount(full.period, inPeriod.count { it.team == homeAbbrev }, inPeriod.count { it.team != homeAbbrev })
        }
        val pregame = phase == GamePhase.PREGAME
        fun side(side: Side, shotCount: Int) = side.copy(
            score = if (pregame) null else goals.count { it.team == side.team.abbrev },
            shots = if (pregame) null else shotCount,
        )
        val fakeEnd = refusedEnd
        val challenge = if (fake != null && !pregame && fakeEnd != null &&
            (playing == null || playing.second != fake.period || playing.first >= fakeEnd)
        ) {
            listOf(Challenge(fake.period, fake.time, "chlg-hm-off-side"))
        } else {
            emptyList()
        }
        val feed = source.copy(
            game = source.game.copy(
                phase = phase,
                home = side(source.game.home, shots.sumOf { it.home }),
                away = side(source.game.away, shots.sumOf { it.away }),
                period = period,
                clock = if (pregame) null else Clock(clockText(remaining), remaining, phase == GamePhase.LIVE),
                endedIn = null,
            ),
            goals = goals,
            penalties = source.penalties.filter { seen(it.period, it.time) },
            shootout = emptyList(),
            goalsByPeriod = byPeriod,
            shotsByPeriod = shots,
            events = events,
            challenges = challenge,
        )
        if (phase != GamePhase.LIVE || playing == null) return feed
        return feed.copy(
            game = feed.game.copy(powerPlay = powerPlayAt(feed, playing.second, playing.first)),
            onIce = onIceAt(feed, shifts, playing.second, playing.first),
        )
    }

    companion object {
        const val REFUSED_EVENT_ID = 999_999
        const val REFUSED_VISIBLE_SECONDS = 150
        private const val PREGAME_SECONDS = 60
        private const val INTERMISSION_SECONDS = 300
        private const val SHOOTOUT_SECONDS = 240

        fun clockText(seconds: Int): String = "%02d:%02d".format(java.util.Locale.ROOT, seconds / 60, seconds % 60)
    }

    private fun fullLength(period: Period): Int =
        if (period.type == PeriodType.OT && source.game.type != GameType.PLAYOFF) 300 else 1200
}
