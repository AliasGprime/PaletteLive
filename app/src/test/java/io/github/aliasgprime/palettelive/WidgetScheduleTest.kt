package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.logic.widgetWindow
import io.github.aliasgprime.palettelive.model.*
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetScheduleTest {
    private val zone = ZoneId.of("America/Toronto")
    private val minute = 60_000L

    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun game(id: Long, start: String, phase: GamePhase = GamePhase.UPCOMING, tbd: Boolean = false) = Game(
        id = id, season = 20262027, type = GameType.REGULAR, date = start.take(10), startMillis = at(start), timeTbd = tbd,
        phase = phase, home = Side(Team(abbrev = "MTL")), away = Side(Team(abbrev = "TOR")),
    )

    private fun window(now: String, vararg games: Game) = widgetWindow(games.toList(), at(now), zone)

    private val evening = game(2, "2027-01-15T19:00")

    @Test
    fun invisibleWithoutGameThenAppearsAtNoon() {
        val yesterday = window("2027-01-14T15:00", evening)
        assertNull(yesterday.game)
        assertEquals(at("2027-01-15T12:00"), yesterday.nextCheck)
        assertNull(window("2027-01-15T11:59", evening).game)
        assertEquals(2L, window("2027-01-15T12:00", evening).game?.id)
        assertEquals(2L, window("2027-01-15T18:59", evening).game?.id)
    }

    @Test
    fun staysDuringGameEvenAfterMidnightThenDisappears() {
        val live = window("2027-01-16T01:30", game(1, "2027-01-15T22:00", GamePhase.LIVE), game(2, "2027-01-16T19:00"))
        assertEquals(1L, live.game?.id)
        assertEquals("revérifié si le suivi est arrêté", at("2027-01-16T02:00"), live.nextCheck)
        val over = window("2027-01-16T01:30", game(1, "2027-01-15T22:00", GamePhase.FINAL), game(2, "2027-01-16T19:00"))
        assertNull(over.game)
        assertEquals(at("2027-01-16T12:00"), over.nextCheck)
    }

    @Test
    fun earlyGameAppearsOneHourBefore() {
        val early = game(1, "2027-01-15T12:30")
        assertNull(window("2027-01-15T11:29", early).game)
        assertEquals(1L, window("2027-01-15T11:30", early).game?.id)
    }

    @Test
    fun postponedGameIsNeverShown() {
        val none = window("2027-01-15T14:00", game(1, "2027-01-15T19:00", GamePhase.POSTPONED))
        assertNull(none.game)
        assertNull(none.nextCheck)
    }

    @Test
    fun gameWithoutTimeFollowsItsDate() {
        // L'heure provisoire de la source peut tomber la veille au soir, heure de Montréal.
        val tbd = game(1, "2027-01-15T19:00", tbd = true).copy(startMillis = at("2027-01-14T23:00"))
        assertNull(window("2027-01-14T23:30", tbd).game)
        val shown = window("2027-01-15T12:00", tbd)
        assertEquals(1L, shown.game?.id)
        assertEquals(at("2027-01-16T00:00"), shown.nextCheck)
    }

    @Test
    fun staleScheduleDoesNotKeepWidgetForever() {
        assertEquals(2L, window("2027-01-15T19:10", evening).game?.id)
        assertEquals(at("2027-01-15T19:10") + 30 * minute, window("2027-01-15T19:10", evening).nextCheck)
        assertNull(window("2027-01-15T23:00", evening).game)
    }
}
