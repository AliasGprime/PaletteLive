package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.live.SimulationRun
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LiveStateTest {
    private val source = Fixtures.feed(Fixtures.OT_GAME)
    private fun run(refused: Boolean = false) = SimulationRun(source, 1, refused, 0, Fixtures.shifts)

    /** Première période : une minute d'attente, puis le jeu. */
    private fun SimulationRun.at(second: Int) = feed((60 + second) * 1000L)

    @Test
    fun goaliesMatchTheOfficialBox() = runBlocking {
        val box = Fixtures.api.box(Fixtures.OT_GAME)
        for ((team, side) in listOf(source.game.home.team.abbrev to box.home, source.game.away.team.abbrev to box.away)) {
            val official = side.goalies.filter { it.shotsAgainst > 0 }.map { GoalieDuel(it.name, it.saves, it.shotsAgainst) }
            assertEquals(official, goaliesOf(source, team))
        }
    }

    @Test
    fun goalieAppearsBeforeTheFirstShot() {
        val feed = run().at(1)
        for (side in listOf(feed.game.home, feed.game.away)) assertEquals(1, goaliesOf(feed, side.team.abbrev).size)
    }

    @Test
    fun lastPlayAndItsAge() {
        for (second in 5..1190 step 37) {
            val feed = run().at(second)
            val play = lastPlay(feed)!!
            assertTrue(AlertEngine.seconds(play.time) <= second)
            assertEquals(second - AlertEngine.seconds(play.time), secondsSince(feed, play.period, play.time))
        }
    }

    @Test
    fun momentumCountsAttemptsOfTheLastFiveMinutes() {
        assertNull(momentum(run().at(100)))
        val live = momentum(run().at(900))!!
        val expected = source.events.count {
            it.period.number == 1 && it.team == MY_TEAM && AlertEngine.seconds(it.time) in 601..900 &&
                it.kind in setOf("goal", "shot-on-goal", "missed-shot", "blocked-shot", "failed-shot-attempt")
        }
        assertEquals(900, live.times.last())
        assertEquals(expected, (if (source.game.home.team.abbrev == MY_TEAM) live.home else live.away).last())
        val whole = momentum(source)!!
        assertTrue(whole.times.first() < 30 && whole.times.last() > 3600)
        assertEquals(whole.times.size, whole.home.size)
    }

    @Test
    fun goalIsFreshOnlyOnce() {
        val goal = source.goals.first()
        val at = AlertEngine.seconds(goal.time)
        assertEquals(1, goal.period.number)
        val before = run().at(at - 5).goals.map { it.eventId }.toSet()
        val feed = run().at(at + 3)
        assertEquals(goal.eventId, freshGoal(before, feed, 180)?.eventId)
        assertNull(freshGoal(before + goal.eventId, feed, 180))
        // Page ouverte tout de suite après le but, puis longtemps après.
        assertEquals(goal.eventId, freshGoal(null, feed, 180)?.eventId)
        assertNull(freshGoal(null, source, 180))
        assertEquals(source.goals.last().eventId, freshGoal(source.goals.dropLast(1).map { it.eventId }.toSet(), source, 180)?.eventId)
    }

    /** Avec un relevé aux vingt secondes, comme en direct, l'estimation reste près du temps exact. */
    @Test
    fun trackedIceTimeIsCloseToTheOfficialOne() {
        val run = run()
        val tracker = IceTracker()
        val errors = mutableListOf<Int>()
        for (second in 10..1190 step 20) {
            val feed = run.at(second)
            val exact = (feed.onIce!!.home.skaters + feed.onIce.away.skaters).associate { it.id to it.since!! }
            for ((id, seconds) in tracker.update(feed)) errors += kotlin.math.abs(seconds - exact.getValue(id))
        }
        assertTrue("${errors.size}", errors.size > 300)
        val close = errors.count { it <= 12 }.toDouble() / errors.size
        assertTrue("$close", close > 0.9)
    }

    @Test
    fun trackerForgetsAtTheBreak() {
        val tracker = IceTracker()
        assertTrue(tracker.update(run().at(600)).isEmpty())
        assertTrue(tracker.update(run().at(1250)).isEmpty())
    }
}
