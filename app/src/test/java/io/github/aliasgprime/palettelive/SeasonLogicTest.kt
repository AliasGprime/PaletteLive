package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SeasonLogicTest {
    private val games = runBlocking { Fixtures.api.schedule("MTL") }
    private val standings = runBlocking { Fixtures.api.standings() }

    @Test
    fun pointsProgressMatchesStandings() {
        val progress = pointsProgress(games)
        val row = standings.rows.single { it.team.abbrev == "MTL" }
        assertEquals(row.games, progress.size)
        assertEquals(row.points, progress.last().total)
    }

    @Test
    fun scheduleIsSplitAroundToday() {
        val next = games.first { it.phase.isAhead }
        val split = splitSchedule(games, next.startMillis - 3_600_000)
        assertEquals(games.size, split.live.size + split.past.size + split.upcoming.size)
        assertEquals(next, split.upcoming.first())
        assertEquals(split.past.sortedByDescending { it.startMillis }, split.past)
        assertEquals(split.upcoming.sortedBy { it.startMillis }, split.upcoming)
        assertTrue(split.past.none { it.phase.isAhead })
        // Un match reporté suit sa date; un état périmé ne reste pas « à venir ».
        val postponed = next.copy(phase = GamePhase.POSTPONED)
        assertEquals(listOf(postponed), splitSchedule(listOf(postponed), next.startMillis + 1).past)
        assertEquals(listOf(postponed), splitSchedule(listOf(postponed), next.startMillis - 1).upcoming)
        assertEquals(listOf(next), splitSchedule(listOf(next), next.startMillis + 13 * 3_600_000).past)
        val live = next.copy(phase = GamePhase.LIVE)
        assertEquals(listOf(live), splitSchedule(listOf(live), next.startMillis + 3_600_000).live)
    }

    @Test
    fun seasonLengthComesFromSchedule() = assertEquals(84, regularSeasonLength(games))

    @Test
    fun raceForEveryTeam() {
        for (row in standings.rows) {
            val race = playoffRace(standings, 84, row.team.abbrev)!!
            assertEquals(row.wildcardRank <= 2, race.inPlayoffs)
            assertEquals(row.conference, race.rival.conference)
            assertEquals(if (race.inPlayoffs) 3 else 2, race.rival.wildcardRank)
            assertTrue(race.gap >= 0)
            assertEquals(84 - row.games, race.remaining)
        }
        assertEquals(16, standings.rows.count { it.wildcardRank <= 2 })
    }

    @Test
    fun raceValues() {
        val montreal = playoffRace(standings, 84)!!
        val rival = standings.rows.single { it.conference == "E" && it.wildcardRank == if (montreal.inPlayoffs) 3 else 2 }
        assertEquals(kotlin.math.abs(montreal.row.points - rival.points), montreal.gap)
        assertEquals(Math.round(montreal.row.points * 84.0 / montreal.row.games).toInt(), montreal.projectedPoints)
        assertNull(playoffRace(standings, null)!!.remaining)
        assertNull(playoffRace(standings, 84, "XXX"))
    }

    @Test
    fun wildcardTableHasThreePerDivision() {
        val tables = wildcardTables(standings)
        assertEquals("Eastern", tables.first().conference)
        assertEquals("Atlantic", tables.first().divisions.first().first)
        tables.forEach { t ->
            assertEquals(listOf(3, 3), t.divisions.map { it.second.size })
            assertEquals(10, t.wildcards.size)
        }
    }

    @Test
    fun heroFollowsTheMoment() {
        val live = games.single { it.phase.isLive }
        assertTrue(heroState(games, live.startMillis + 3_600_000) is HeroState.Live)
        val before = games.map { if (it.id == live.id) it.copy(phase = GamePhase.UPCOMING) else it }
        val noon = Instant.parse("2026-12-26T17:00:00Z").toEpochMilli()
        assertEquals(live.id, (heroState(before, noon) as HeroState.Upcoming).game.id)
        val morningAfter = Instant.parse("2026-12-23T13:00:00Z").toEpochMilli()
        assertEquals(Fixtures.OT_GAME, (heroState(before, morningAfter) as HeroState.Result).game.id)
        val over = games.filter { it.phase == GamePhase.FINAL }
        val summer = Instant.parse("2027-07-10T13:00:00Z").toEpochMilli()
        val pause = heroState(over, summer) as HeroState.Break
        assertNull(pause.next)
        assertEquals(Fixtures.OT_GAME, pause.last?.id)
        assertTrue(heroState(emptyList(), summer) is HeroState.Break)
    }

    @Test
    fun bracketSeries() = runBlocking {
        val last = currentSeries(Fixtures.api.bracket(2026))!!
        assertEquals("M", last.letter)
        assertEquals(1, last.bottomWins)
        assertFalse(isProjection(Fixtures.api.bracket(2026), emptyList()))
    }
}
