package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.data.nhl.*
import io.github.aliasgprime.palettelive.logic.*
import org.junit.Assert.*
import org.junit.Test

class PlayoffsTest {
    private fun bracket(year: Int) = NhlMapper.bracket(
        year, TolerantJson.decodeFromString(BracketDto.serializer(), Fixtures.text("playoff-bracket-$year.json")),
    )

    @Test
    fun finishedPlayoffs() {
        val bracket = bracket(2026)
        val rounds = playoffRounds(bracket)
        assertEquals(listOf(4, 3, 2, 1), rounds.map { it.number })
        assertEquals(listOf(1, 2, 4, 8), rounds.map { it.series.size })
        assertTrue(bracket.series.all { it.winnerId == it.top?.id || it.winnerId == it.bottom?.id })
        assertFalse(isProjection(bracket, emptyList()))
        assertEquals(3, currentSeries(bracket)?.round)
    }

    @Test
    fun midSeasonBracketIsAProjection() {
        val schedule = NhlMapper.schedule(
            TolerantJson.decodeFromString(ClubScheduleDto.serializer(), Fixtures.text("club-schedule.json")),
        )
        val bracket = bracket(2027)
        assertTrue(isProjection(bracket, schedule))
        assertFalse("Saison terminée : le tableau est officiel", isProjection(bracket, emptyList()))
        assertEquals(8, playoffRounds(bracket).last().series.size)
        assertEquals("OTT", currentSeries(bracket)?.top?.abbrev)
    }

    @Test
    fun year() = assertEquals(2027, playoffYear(20262027))
}
