package io.github.aliasgprime.palettelive

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.other.EspnApi
import io.github.aliasgprime.palettelive.data.other.NewsFeeds
import io.github.aliasgprime.palettelive.data.other.PolymarketApi
import io.github.aliasgprime.palettelive.data.store.AppDatabase
import io.github.aliasgprime.palettelive.live.SIMULATION_SPEEDS
import io.github.aliasgprime.palettelive.live.SimulationRun
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SimulationTest {
    private val source = Fixtures.feed(Fixtures.OT_GAME)

    /** Les chiffres recalculés doivent être ceux que la LNH a publiés pour les mêmes matchs. */
    @Test
    fun teamStatsMatchTheOfficialOnes() = runBlocking {
        for (id in listOf(Fixtures.OT_GAME, Fixtures.SO_GAME)) {
            val official = Fixtures.api.rail(id).stats.associateBy { it.category }
            for (stat in teamStats(Fixtures.feed(id))) {
                val expected = official.getValue(stat.category)
                if (stat.category == "faceoffWinningPctg") {
                    assertEquals(expected.home.toDouble(), stat.home.toDouble(), 0.0001)
                    assertEquals(expected.away.toDouble(), stat.away.toDouble(), 0.0001)
                } else {
                    assertEquals("$id", expected, stat)
                }
            }
        }
    }

    @Test
    fun powerPlaysAppearAndEnd() {
        val run = SimulationRun(source, 1, false, 0)
        fun at(period: Int, second: Int) = run.feed((60 + (period - 1) * 1500 + second) * 1000L).game.powerPlay
        // Punition à MTL à 6:43 de la deuxième, but de CBJ en avantage numérique à 8:39.
        assertNull(at(2, 300))
        val during = at(2, 480)!!
        assertEquals(listOf("CBJ", 5, 4), listOf(during.team, during.own, during.other))
        assertEquals("00:43", during.remaining)
        assertNull(at(2, 580))
    }

    @Test
    fun powerPlayNeverOutlivesThePenalty() {
        fun clock(period: Period, time: String) = (period.number - 1) * 1200 + AlertEngine.seconds(time)
        var seen = 0
        for (id in listOf(Fixtures.OT_GAME, Fixtures.SO_GAME)) {
            val run = SimulationRun(Fixtures.feed(id), 1, false, 0)
            for (second in 0..5_000 step 7) {
                val feed = run.feed(second * 1000L)
                val pp = feed.game.powerPlay ?: continue
                val full = if (feed.game.period!!.type == PeriodType.OT) 300 else 1200
                val now = (feed.game.period.number - 1) * 1200 + full - feed.game.clock!!.seconds
                assertTrue("$id à $second", feed.penalties.any { it.team != pp.team && clock(it.period, it.time) + it.minutes * 60 > now })
                seen++
            }
        }
        assertTrue(seen > 20)
    }

    @Test
    fun simulatedGameTakesItsPlaceUnlessARealOneIsLive() {
        val games = runBlocking { Fixtures.api.schedule(MY_TEAM) }
        val real = games.single { it.phase.isLive }
        val quiet = games.filter { it.id != real.id }
        val now = real.startMillis + 3_600_000
        fun simulated(elapsed: Long) = SimulationRun(source, 60, false, now - elapsed).feed(now).game
        for (seconds in listOf(0L, 30L, 65L)) {
            val game = simulated(seconds * 1000 + 1)
            assertTrue(game.phase != GamePhase.FINAL)
            assertEquals(game.id, (heroState(withSimulation(quiet, game, now), now) as HeroState.Live).game.id)
        }
        assertEquals(-Fixtures.OT_GAME, splitSchedule(withSimulation(quiet, simulated(30_000), now), now).live.single().id)
        assertEquals(real.id, (heroState(withSimulation(games, simulated(30_000), now), now) as HeroState.Live).game.id)
        val over = simulated(120_000)
        assertEquals(GamePhase.FINAL, over.phase)
        assertEquals(over.id, (heroState(withSimulation(quiet, over, now), now) as HeroState.Result).game.id)
    }

    /** À toutes les vitesses, un relevé par seconde et demie voit le but refusé, puis son annulation. */
    @Test
    fun refusedGoalIsSeenAtEverySpeed() {
        // Buts à 7:23 et 8:09 : à grande vitesse, un vrai but pouvait cacher le but refusé.
        val first = source.goals.first()
        val busy = source.copy(goals = listOf("07:23", "08:09").mapIndexed { i, t -> first.copy(eventId = 900 + i, time = t) } + source.goals.drop(1))
        for (source in listOf(source, busy, Fixtures.feed(Fixtures.SO_GAME))) for (speed in listOf(SIMULATION_SPEEDS.first, 7, 60, 143, SIMULATION_SPEEDS.last)) {
            for (offset in listOf(0L, 400L, 900L)) {
                val run = SimulationRun(source, speed, true, 0)
                val feeds = (0..(1400 / speed + 5)).map { run.feed(it * 1500L + offset) }
                assertTrue("×$speed", feeds.any { f -> f.goals.any { it.eventId == GameSimulation.REFUSED_EVENT_ID } })
                assertTrue("×$speed", feeds.last().goals.none { it.eventId == GameSimulation.REFUSED_EVENT_ID })
            }
        }
    }

    @Test
    fun stoppingFreezesTheGameAndClearsTheState() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        var now = 0L
        val espn = EspnApi(Fixtures.fetcher)
        val repository = Repository(Fixtures.api, NewsFeeds(Fixtures.fetcher), espn, espn, PolymarketApi(Fixtures.fetcher), db.dao()) { now }
        val first = SimulationRun(source, 60, false, 0)
        repository.simulate(first)
        assertSame(first, repository.simulation.value)
        val second = SimulationRun(source, 30, false, 0)
        repository.simulate(second)
        repository.endSimulation(first)
        assertSame("la fin d'une ancienne simulation ne touche pas la nouvelle", second, repository.simulation.value)
        now = 20_000
        repository.endSimulation()
        assertNull(repository.simulation.value)
        val frozen = repository.feed(second.gameId).refresh(force = true).data
        now = 60_000
        assertEquals(frozen, repository.feed(second.gameId).refresh(force = true).data)
        assertTrue(frozen!!.game.phase.isLive)
        db.close()
    }
}
