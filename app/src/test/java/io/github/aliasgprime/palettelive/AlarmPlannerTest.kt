package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.logic.AlarmPlanner
import io.github.aliasgprime.palettelive.model.*
import org.junit.Assert.*
import org.junit.Test

class AlarmPlannerTest {
    private val on = Settings(alertsEnabled = true)
    private val start = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute

    private fun game(id: Long, start: Long, phase: GamePhase = GamePhase.UPCOMING, tbd: Boolean = false) = Game(
        id = id, season = 20262027, type = GameType.REGULAR, date = "2027-01-15", startMillis = start, timeTbd = tbd,
        phase = phase, home = Side(Team(abbrev = "MTL")), away = Side(Team(abbrev = "TOR")),
    )

    private val games = listOf(game(1, start), game(2, start + 48 * hour))

    @Test
    fun plansReminderAndTrackingBeforeNextGame() {
        val plan = AlarmPlanner.plan(games, on, start - 5 * hour)
        assertEquals(1L, plan.reminder?.game?.id)
        assertEquals(start - 30 * minute, plan.reminder?.atMillis)
        assertEquals(start - 5 * minute, plan.tracking?.atMillis)
    }

    @Test
    fun nothingWhenAlertsAreOff() {
        val plan = AlarmPlanner.plan(games, Settings(), start - hour)
        assertNull(plan.reminder)
        assertNull(plan.tracking)
        assertNotNull("le widget suffit à justifier le suivi", AlarmPlanner.plan(games, Settings(), start - hour, true).tracking)
    }

    @Test
    fun movedGameMovesAlarmsAndAllowsNewReminder() {
        val reminded = on.copy(lastReminder = AlarmPlanner.reminderKey(games[0]))
        assertEquals("déjà rappelé : on passe au suivant", 2L, AlarmPlanner.plan(games, reminded, start - 20 * minute).reminder?.game?.id)
        val moved = listOf(game(1, start + 2 * hour), games[1])
        val plan = AlarmPlanner.plan(moved, reminded, start - 20 * minute)
        assertEquals(1L, plan.reminder?.game?.id)
        assertEquals(start + 90 * minute, plan.reminder?.atMillis)
        assertEquals(start + 115 * minute, plan.tracking?.atMillis)
    }

    @Test
    fun lateReminderFiresNowButNeverAfterStart() {
        assertEquals(start - 10 * minute, AlarmPlanner.plan(games, on, start - 10 * minute).reminder?.atMillis)
        assertEquals(2L, AlarmPlanner.plan(games, on, start + minute).reminder?.game?.id)
    }

    @Test
    fun gameInProgressIsTrackedNowEvenAfterManyOvertimes() {
        val live = listOf(game(1, start, GamePhase.LIVE), games[1])
        val now = start + 7 * hour
        assertEquals(now, AlarmPlanner.plan(live, on, now).tracking?.atMillis)
        assertEquals(1L, AlarmPlanner.plan(live, on, now).tracking?.game?.id)
        assertEquals("suivi arrêté par l'utilisateur", 2L, AlarmPlanner.plan(live, on.copy(stoppedGame = 1), now).tracking?.game?.id)
    }

    @Test
    fun skipsPostponedCancelledAndUnscheduledGames() {
        for (phase in listOf(GamePhase.POSTPONED, GamePhase.CANCELLED, GamePhase.FINAL)) {
            val plan = AlarmPlanner.plan(listOf(game(1, start, phase), games[1]), on, start - hour)
            assertEquals(2L, plan.reminder?.game?.id)
            assertEquals(2L, plan.tracking?.game?.id)
        }
        val plan = AlarmPlanner.plan(listOf(game(1, start, tbd = true)), on, start - hour)
        assertNull(plan.reminder)
    }
}
