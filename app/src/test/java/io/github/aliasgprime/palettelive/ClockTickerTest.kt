package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.logic.ClockTicker
import io.github.aliasgprime.palettelive.logic.FeedOrder
import io.github.aliasgprime.palettelive.logic.datedClock
import io.github.aliasgprime.palettelive.logic.runningClock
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
    fun widgetClockHasTheSameRules() {
        val at = 1_000_000L
        assertEquals(at + 600_000, runningClock(live(600), at, at + 5_000, null).deadline)
        // Un petit écart garde l'échéance affichée; un vrai la replace.
        assertEquals(at + 600_000, runningClock(live(583), at + 20_000, at + 20_000, at + 600_000).deadline)
        assertEquals(at + 610_000, runningClock(live(590), at + 20_000, at + 20_000, at + 600_000).deadline)
        assertEquals(at + 595_000, runningClock(live(575), at + 20_000, at + 20_000, at + 600_000).deadline)
        // Arrêt de jeu : le temps officiel, immobile.
        val stopped = runningClock(live(592, running = false), at, at, at + 600_000)
        assertNull(stopped.deadline)
        assertEquals("09:52", stopped.game.clock!!.remaining)
        assertNotNull(runningClock(live(285, running = false, phase = GamePhase.INTERMISSION), at, at + 60_000, null).deadline)
    }

    @Test
    fun widgetClockStopsBeforeZeroAndWithoutNews() {
        val at = 1_000_000L
        val end = runningClock(live(12), at, at + 10_000, null)
        assertNull(end.deadline)
        assertEquals("00:01", end.game.clock!!.remaining)
        val silent = runningClock(live(600), at, at + 200_000, null)
        assertNull(silent.deadline)
        assertEquals("09:15", silent.game.clock!!.remaining)
        assertEquals("00:01", runningClock(live(30), at, at + 200_000, null).game.clock!!.remaining)
        assertNull(runningClock(live(600).copy(id = -5), at, at, null).deadline)
        assertNull(runningClock(live(0), at, at, null).deadline)
        assertNull(runningClock(live(300).copy(period = base.period!!.copy(type = PeriodType.SO)), at, at, null).deadline)
        assertNull(runningClock(live(100, phase = GamePhase.FINAL), at, at, null).deadline)
    }

    @Test
    fun sameReadingReceivedTwiceDoesNotRestartTheClock() {
        val feed = Fixtures.feed(Fixtures.LIVE_GAME)
        val first = datedClock(null, feed.copy(game = live(45)), 1_000_000)
        assertEquals(1_000_000L, first.game.clock!!.since)
        // Vu en vrai : 00:45 reçu de nouveau 20 s plus tard faisait remonter le widget de 00:25 à 00:44.
        val again = datedClock(first, feed.copy(game = live(45)), 1_020_000)
        assertEquals(1_000_000L, again.game.clock!!.since)
        val end = runningClock(first.game, 1_000_000, 1_000_000, null).deadline
        assertEquals(end, runningClock(again.game, again.game.clock!!.since!!, 1_020_000, end).deadline)
        // Un nouveau temps, un arrêt ou une autre période repart de maintenant.
        assertEquals(1_020_000L, datedClock(first, feed.copy(game = live(44)), 1_020_000).game.clock!!.since)
        assertEquals(1_020_000L, datedClock(first, feed.copy(game = live(45, running = false)), 1_020_000).game.clock!!.since)
        val next = live(45).copy(period = base.period!!.copy(number = 3))
        assertEquals(1_020_000L, datedClock(first, feed.copy(game = next), 1_020_000).game.clock!!.since)
    }

    @Test
    fun olderCopyDuringIntermissionIsIgnored() {
        val feed = Fixtures.feed(Fixtures.LIVE_GAME)
        fun pause(left: Int) = feed.copy(game = live(left, running = false, phase = GamePhase.INTERMISSION))
        val order = FeedOrder()
        // Vu en vrai : 09:15, puis une copie d'une minute plus tôt.
        assertEquals(555, order.choose(pause(555), pause(615), 0).game.clock!!.seconds)
        assertEquals(535, order.choose(pause(555), pause(535), 10_000).game.clock!!.seconds)
        // Si l'écart persiste, c'est une vraie correction.
        assertEquals(535, order.choose(pause(535), pause(600), 20_000).game.clock!!.seconds)
        assertEquals(600, order.choose(pause(535), pause(600), 66_000).game.clock!!.seconds)
    }

    @Test
    fun simulationAndFinishedGamesAreUntouched() {
        val simulated = live(600).copy(id = -5)
        assertSame(simulated, ClockTicker().at(simulated, 10_000))
        val over = live(100, phase = GamePhase.FINAL)
        assertSame(over, ClockTicker().at(over, 10_000))
    }
}
