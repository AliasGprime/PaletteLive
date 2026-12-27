package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.LogEntry
import org.junit.Assert.*
import org.junit.Test

class MovesTest {
    private fun one(text: String) = parseMoves(text).single().second

    @Test
    fun usualSentences() {
        assertEquals(
            Move(MoveKind.RECALL, listOf(MovePerson("Adam Engstrom", "D")), "Laval", "AHL"),
            one("Recalled D Adam Engstrom from Laval (AHL)."),
        )
        assertEquals(MoveKind.EMERGENCY_RECALL, one("Recalled G Jacob Fowler from Laval (AHL) on an emergency basis.")?.kind)
        assertEquals(MoveKind.INJURED, one("Placed F Chris Kreider on injured reserve.")?.kind)
        assertEquals(MoveKind.BACK_FROM_INJURY, one("Reinstated F Chris Kreider from injured reserve.")?.kind)
        assertEquals(MoveKind.BACK_FROM_INJURY, one("Reinstated F Chris Kreider from long-term injured reserve.")?.kind)
        assertEquals(4, one("Signed F Nick Suzuki to a four-year contract extension.")?.years)
        assertEquals(MoveKind.CONTRACT, one("Signed F Nick Suzuki to a seven-year contract.")?.kind)
        assertEquals("St. Louis", one("Claimed D Jean St-Pierre off waivers from St. Louis.")?.place)
    }

    @Test
    fun severalPlayersAndSentences() {
        assertEquals(
            listOf("Owen Beck", "J.T. Miller"),
            one("Loaned F Owen Beck and D J.T. Miller to Laval (AHL).")?.people?.map { it.name },
        )
        val moves = parseMoves("Recalled D Adam Engstrom from Laval (AHL). Placed F Alex Newhook on injured reserve.")
        assertEquals(listOf(MoveKind.RECALL, MoveKind.INJURED), moves.map { it.second?.kind })
    }

    @Test
    fun anythingUnusualKeepsTheOriginalText() {
        for (text in listOf(
            "Recalled D Ty Smith from his conditioning assignment with Springfield and reinstated him from injured reserve.",
            "Granted D Marcus Pettersson non-roster status.",
            "Acquired F Phillip Danault from Los Angeles in exchange for a second-round pick.",
            "Reassigned G Brandon Halverson to Syracuse (asterisk)AHL).",
        )) {
            val (original, move) = parseMoves(text).single()
            assertNull(text, move)
            assertTrue(text.startsWith(original))
        }
    }

    @Test
    fun namesMatchAcrossSources() {
        assertEquals(nameKey("Adam Engström"), nameKey("Adam Engstrom"))
        assertEquals(nameKey("Juraj Slafkovský"), nameKey("Juraj Slafkovsky"))
    }

    @Test
    fun playerProgress() {
        fun entry(date: String, points: Int, sa: Int?, ga: Int?) =
            LogEntry(1, date, "TOR", true, 0, points, points, 0, 0, "10:00", null, null, ga, sa)
        val log = listOf(entry("2026-10-03", 2, 20, 1), entry("2026-10-01", 1, null, null), entry("2026-10-02", 0, 20, 3))
        assertEquals(listOf(1, 1, 3), cumulativePoints(log).map { it.second })
        assertEquals(listOf(0.85, 0.9), runningSavePct(log).map { it.second })
    }

    @Test
    fun leadersComeFromRealStatistics() {
        val stats = io.github.aliasgprime.palettelive.data.nhl.NhlMapper.clubStats(
            io.github.aliasgprime.palettelive.data.nhl.TolerantJson.decodeFromString(
                io.github.aliasgprime.palettelive.data.nhl.ClubStatsDto.serializer(), Fixtures.text(CLUB_STATS),
            ),
        )
        val best = leaders(stats, 3, { it.points }, 0)
        assertEquals(stats.skaters.maxOf { it.points }, best.first().points)
        assertTrue(rankedGoalies(stats).isNotEmpty())
    }

    private companion object {
        const val CLUB_STATS = "club-stats.json"
    }
}
