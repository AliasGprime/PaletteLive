package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.live.SimulationRun
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.components.newPoints
import org.junit.Assert.*
import org.junit.Test

class OnIceTest {
    /** Relevé pris en direct le 26 décembre 2026 pendant une punition aux Canadiens. */
    @Test
    fun liveFeedGivesPlayersAndPenaltyBox() {
        val feed = Fixtures.feed("live-ice-play-by-play")
        val ice = feed.onIce!!
        val mine = if (feed.game.home.team.abbrev == MY_TEAM) ice.home else ice.away
        val other = if (mine === ice.home) ice.away else ice.home
        assertEquals(listOf(4, 5), listOf(mine.skaters.size, other.skaters.size))
        assertNotNull(mine.goalie)
        assertEquals(listOf(8476981L to 108), mine.box.map { it.id to it.remaining })
        assertTrue(other.box.isEmpty())
        assertTrue((mine.skaters + other.skaters).all { it.name.isNotBlank() && it.number != null })
        // Le calcul à partir du fil donne la même chose que la LNH, à quelques secondes près.
        val computed = penaltyBox(feed, MY_TEAM, feed.game.period!!, 1200 - feed.game.clock!!.seconds)
        assertEquals(listOf(8476981L), computed.map { it.id })
        assertEquals(108.0, computed.single().remaining!!.toDouble(), 5.0)
    }

    /** La LNH a vidé le banc de Toronto alors que l'équipe jouait encore à quatre. */
    @Test
    fun emptyBoxIsCompletedFromThePlays() {
        val feed = Fixtures.feed("live-bench-play-by-play")
        val ice = feed.onIce!!
        val short = if (feed.game.home.team.abbrev == "TOR") ice.home else ice.away
        assertEquals(4, short.skaters.size)
        assertEquals(listOf(8478458L), short.box.map { it.id })
        assertTrue(short.box.single().remaining!! in 1..120)
    }

    @Test
    fun noPlayersOutsideOfPlay() {
        assertNull(Fixtures.feed(Fixtures.OT_GAME).onIce)
        assertNull(Fixtures.feed(Fixtures.LIVE_GAME).onIce)
    }

    @Test
    fun simulationFollowsTheOfficialShifts() {
        val source = Fixtures.feed(Fixtures.OT_GAME)
        assertTrue(Fixtures.shifts.size > 600)
        val run = SimulationRun(source, 1, false, 0, Fixtures.shifts)
        var live = 0
        var complete = 0
        var short = 0
        for (second in 0..5_000 step 3) {
            val feed = run.feed(second * 1000L)
            if (feed.game.phase != GamePhase.LIVE) {
                assertNull(feed.onIce)
                continue
            }
            live++
            val ice = feed.onIce ?: continue
            for (side in listOf(ice.home, ice.away)) {
                assertTrue("$second", side.skaters.size in 3..6)
                assertTrue("$second", side.box.size <= 1)
            }
            val pp = feed.game.powerPlay
            if (pp == null) {
                if (ice.home.skaters.size == ice.away.skaters.size) complete++
            } else {
                val down = if (pp.team == feed.game.home.team.abbrev) ice.away else ice.home
                assertEquals("$second", pp.remaining, GameSimulation.clockText(down.box.single().remaining!!))
                assertTrue("$second", down.box.single().id !in down.skaters.map { it.id })
                short++
            }
        }
        assertTrue("$live $complete $short", complete > live * 0.8 && short > 50)
    }

    @Test
    fun powerPlayGoalEndsTheMinor() {
        val feed = Fixtures.feed(Fixtures.OT_GAME)
        val second = feed.penalties.first().period
        // Punition à 6:43, but de Columbus en avantage numérique à 8:39.
        assertEquals(1, penaltyBox(feed, MY_TEAM, second, 518).size)
        assertEquals(0, penaltyBox(feed, MY_TEAM, second, 519).size)
    }

    @Test
    fun onlyNewPointsRipple() {
        val events = Fixtures.feed(Fixtures.OT_GAME).events
        assertTrue(newPoints(null, events).isEmpty())
        val known = events.dropLast(2).map { it.eventId }.toSet()
        assertEquals(events.takeLast(2), newPoints(known, events))
        assertTrue(newPoints(events.map { it.eventId }.toSet(), events).isEmpty())
        // Après une longue absence, seuls les derniers points ondulent.
        assertEquals(events.takeLast(12), newPoints(emptySet(), events))
    }
}
