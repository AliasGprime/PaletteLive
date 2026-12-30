package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.logic.ClockTicker
import io.github.aliasgprime.palettelive.model.*
import org.junit.Assert.*
import org.junit.Test

class ClockTickerTest {
    private val base = Fixtures.feed(Fixtures.LIVE_GAME).game
    private fun live(left: Int, running: Boolean = true, phase: GamePhase = GamePhase.LIVE) =
        base.copy(phase = phase, clock = Clock("%02d:%02d".format(left / 60, left % 60), left, running))

    private fun ClockTicker.text(game: Game, seconds: Int) = at(game, seconds * 1000L).clock!!.remaining

    @Test
    fun runsEverySecondBetweenReadings() {
        val ticker = ClockTicker()
        assertEquals(listOf("10:01", "10:00", "09:59"), (0..2).map { ticker.text(live(601), it) })
    }

    @Test
    fun stoppedClockIsShownAsIs() {
        val ticker = ClockTicker()
        ticker.text(live(600), 15)
        // Arrêt de jeu : on se replace tout de suite sur le temps officiel, même s'il remonte.
        assertEquals("09:52", ticker.text(live(592, running = false), 0))
        assertEquals("09:52", ticker.text(live(592, running = false), 12))
    }

    @Test
    fun smallGapsNeverMakeTimeGoBack() {
        val ticker = ClockTicker()
        assertEquals("09:40", ticker.text(live(600), 20))
        assertEquals("09:40", ticker.text(live(583), 0))
        assertEquals("09:40", ticker.text(live(583), 3))
        assertEquals("09:39", ticker.text(live(583), 4))
        // Un vrai écart, après un arrêt manqué, se corrige.
        assertEquals("09:50", ticker.text(live(590), 0))
        // Une nouvelle période repart à neuf.
        assertEquals("20:00", ticker.text(live(1200).copy(period = base.period!!.copy(number = 2)), 0))
    }

    @Test
    fun neverGuessesTooFar() {
        assertEquals("09:15", ClockTicker().text(live(600), 300))
        assertEquals("la fin de période vient toujours de la LNH", "00:01", ClockTicker().text(live(5), 30))
        assertEquals("00:00", ClockTicker().text(live(0), 10))
        // Montre du téléphone en retard sur la lecture.
        assertEquals("10:00", ClockTicker().text(live(600), -5))
    }

    @Test
    fun intermissionAndPowerPlayFollow() {
        assertEquals("04:00", ClockTicker().text(live(285, running = false, phase = GamePhase.INTERMISSION), 45))
        val pp = live(600).copy(powerPlay = PowerPlay("MTL", 5, 4, "01:10"))
        assertEquals("01:00", ClockTicker().at(pp, 10_000).powerPlay!!.remaining)
        assertEquals("00:00", ClockTicker().at(pp.copy(powerPlay = pp.powerPlay!!.copy(remaining = "00:05")), 10_000).powerPlay!!.remaining)
        assertNull(ClockTicker().at(pp.copy(powerPlay = pp.powerPlay!!.copy(remaining = null)), 10_000).powerPlay!!.remaining)
    }

    @Test
    fun simulationAndFinishedGamesAreUntouched() {
        val simulated = live(600).copy(id = -5)
        assertSame(simulated, ClockTicker().at(simulated, 10_000))
        val over = live(100, phase = GamePhase.FINAL)
        assertSame(over, ClockTicker().at(over, 10_000))
    }
}
