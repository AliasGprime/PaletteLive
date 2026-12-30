package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import org.junit.Assert.*
import org.junit.Test

class AlertEngineTest {
    private class Session(var state: TrackState?, private val restartEachStep: Boolean = false) {
        val actions = mutableListOf<AlertAction>()
        fun feed(feed: GameFeed) {
            val (next, out) = AlertEngine.step(state, feed)
            actions += out
            // Simule un redémarrage : l'état repasse par sa forme enregistrée.
            state = if (restartEachStep) {
                TolerantJson.decodeFromString(TrackState.serializer(), TolerantJson.encodeToString(TrackState.serializer(), next))
            } else {
                next
            }
        }
        val scored get() = actions.filterIsInstance<AlertAction.GoalScored>()
        val cancelled get() = actions.filterIsInstance<AlertAction.GoalCancelled>()
        val corrected get() = actions.filterIsInstance<AlertAction.GoalCorrected>()
        val finals get() = actions.filterIsInstance<AlertAction.Final>()
        val starts get() = actions.filterIsInstance<AlertAction.Started>()
    }

    private val source = Fixtures.feed(Fixtures.OT_GAME)

    private fun replay(source: GameFeed, refused: Boolean, step: Int, restart: Boolean): Session {
        val simulation = GameSimulation(source, refused)
        val session = Session(TrackState(source.game.id), restart)
        for (t in 0..simulation.totalSeconds + step * 3 step step) session.feed(simulation.at(t))
        return session
    }

    @Test
    fun fullReplayAnnouncesEverythingOnce() {
        for (restart in listOf(false, true)) for (step in listOf(5, 20, 60)) {
            val s = replay(source, refused = true, step = step, restart = restart)
            assertEquals(1, s.starts.size)
            assertEquals("7 vrais buts et 1 but refusé", 8, s.scored.size)
            assertEquals(8, s.scored.map { it.key }.toSet().size)
            assertEquals(1, s.cancelled.size)
            assertEquals(CancelReason.OFFSIDE, s.cancelled.single().reason)
            assertEquals(GameSimulation.REFUSED_EVENT_ID.toString(), s.cancelled.single().key)
            assertEquals(1, s.finals.size)
            assertEquals(4, s.finals.single().game.home.score)
        }
    }

    @Test
    fun shootoutReplay() {
        val so = Fixtures.feed(Fixtures.SO_GAME)
        val s = replay(so, refused = false, step = 20, restart = true)
        assertEquals(6, s.scored.size)
        assertTrue(s.cancelled.isEmpty())
        assertEquals(PeriodType.SO, s.finals.single().game.endedIn)
    }

    @Test
    fun sameSnapshotTwiceIsSilent() {
        val s = Session(TrackState(source.game.id))
        s.feed(source)
        val count = s.actions.size
        s.feed(source)
        assertEquals(count, s.actions.size)
    }

    @Test
    fun openingMidGameDoesNotFloodWithOldGoals() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(null)
        s.feed(live)
        assertTrue(s.actions.isEmpty())
        assertEquals(2, s.state!!.goals.size)
    }

    @Test
    fun armedTrackingStillAnnouncesGoalsMissedBeforeFirstSnapshot() {
        val s = Session(TrackState(Fixtures.LIVE_GAME))
        s.feed(Fixtures.feed(Fixtures.LIVE_GAME))
        assertEquals(2, s.scored.size)
    }

    @Test
    fun missingAssistsAreCorrectedNotRepeated() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val early = live.copy(goals = live.goals.map { it.copy(assists = emptyList(), scorer = null) })
        val s = Session(TrackState(live.game.id))
        s.feed(early)
        s.feed(live)
        assertEquals(2, s.scored.size)
        assertEquals(2, s.corrected.size)
        assertEquals(s.scored.map { it.key }, s.corrected.map { it.key })
    }

    @Test
    fun incompleteResponseDoesNotCancelGoal() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        // Le score officiel n'a pas bougé : la liste est simplement incomplète.
        s.feed(live.copy(goals = live.goals.dropLast(1)))
        s.feed(live)
        assertTrue(s.cancelled.isEmpty())
        assertEquals(2, s.scored.size)
    }

    @Test
    fun officialScoreDropCancelsAtSecondReadingAndGoalCanReturn() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val without = live.copy(
            goals = live.goals.dropLast(1),
            game = live.game.copy(away = live.game.away.copy(score = 0)),
        )
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        s.feed(without)
        assertTrue(s.cancelled.isEmpty())
        s.feed(without)
        assertEquals("TOR", s.cancelled.single().goal.team)
        s.feed(without)
        assertEquals(1, s.cancelled.size)
        s.feed(live)
        assertEquals("le but rétabli reprend la même notification", s.cancelled.single().key, s.actions.filterIsInstance<AlertAction.GoalReinstated>().single().key)
        assertEquals(2, s.scored.size)
    }

    @Test
    fun renumberedEventIsTheSameGoal() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        s.feed(live.copy(goals = live.goals.map { it.copy(eventId = it.eventId + 1000) }))
        assertEquals(2, s.scored.size)
        assertTrue(s.cancelled.isEmpty())
    }

    @Test
    fun correctedFinalScoreUpdatesResult() {
        val s = Session(TrackState(source.game.id))
        s.feed(source)
        s.feed(source.copy(game = source.game.copy(home = source.game.home.copy(score = 5))))
        assertEquals(listOf(false, true), s.finals.map { it.corrected })
    }

    @Test
    fun simulationEndsOnTheRealGame() {
        val simulation = GameSimulation(source, refusedGoal = true)
        assertSame(source, simulation.at(simulation.totalSeconds))
        assertEquals(GamePhase.PREGAME, simulation.at(0).game.phase)
        val mid = simulation.at(60 + 1200 + 10)
        assertEquals(GamePhase.INTERMISSION, mid.game.phase)
        assertEquals(1, mid.game.away.score)
        assertEquals(source.shotsByPeriod.first().home, mid.game.home.shots)
    }

    /**
     * Suite réellement observée le 26 décembre 2026 (CBJ à WSH) : une ébauche de but sans marqueur
     * apparaît à 11:18, disparaît, puis revient à 11:23 avec un autre numéro et le score à jour.
     */
    @Test
    fun draftGoalIsAnnouncedOnceWhenConfirmed() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id), restartEachStep = true)
        s.feed(live)
        val draft = live.goals.last().copy(eventId = 900, time = "11:18", scorer = null, assists = emptyList())
        s.feed(live.copy(goals = live.goals + draft))
        s.feed(live)
        assertEquals(2, s.scored.size)
        val scored = live.game.copy(away = live.game.away.copy(score = 2))
        val real = draft.copy(eventId = 905, time = "11:23", scorer = "C. Sillinger", awayScore = 2)
        s.feed(live.copy(game = scored, goals = live.goals + real))
        s.feed(live.copy(game = scored, goals = live.goals + real.copy(assists = listOf(Assist(1, "D. Mateychuk", 8)))))
        assertEquals(3, s.scored.size)
        assertTrue(s.cancelled.isEmpty())
        assertEquals(1, s.corrected.size)
    }

    /** Toronto passe de 1 à 2 dans le score avant que le but soit publié, comme observé le 26 décembre 2026. */
    private fun ahead(live: GameFeed, score: Int = 2) = live.copy(game = live.game.copy(away = live.game.away.copy(score = score)))

    private fun secondGoal(live: GameFeed) = live.goals.last { it.team == "TOR" }.copy(eventId = 677, time = "13:36", awayScore = 2)

    @Test
    fun scoreChangeIsAnnouncedBeforeTheGoalIsPublished() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        for (restart in listOf(false, true)) {
            val s = Session(TrackState(live.game.id), restart)
            s.feed(live)
            repeat(4) { s.feed(ahead(live)) }
            assertEquals("une seule annonce, même si le détail tarde", 3, s.scored.size)
            val early = s.scored.last()
            assertEquals(listOf("TOR", null, 2), listOf(early.goal.team, early.goal.scorer, early.goal.awayScore))
            repeat(2) { s.feed(ahead(live).copy(goals = live.goals + secondGoal(live))) }
            assertEquals("le détail ne sonne pas une seconde fois", 3, s.scored.size)
            assertEquals(early.key, s.corrected.single().key)
            assertNotNull(s.corrected.single().goal.scorer)
            assertTrue(s.cancelled.isEmpty())
        }
    }

    @Test
    fun earlyGoalIsCancelledOnlyAfterTwoReadings() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        s.feed(ahead(live))
        // Une copie plus ancienne du serveur ne doit rien annuler.
        s.feed(live)
        s.feed(ahead(live))
        assertTrue(s.cancelled.isEmpty())
        repeat(3) { s.feed(live) }
        assertEquals(s.scored.last().key, s.cancelled.single().key)
        assertEquals(3, s.scored.size)
    }

    @Test
    fun severalEarlyGoalsEachGetTheirDetail() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        s.feed(ahead(live, 3))
        assertEquals(4, s.scored.map { it.key }.toSet().size)
        val second = secondGoal(live)
        s.feed(ahead(live, 3).copy(goals = live.goals + second + second.copy(eventId = 690, time = "14:10", awayScore = 3)))
        assertEquals(4, s.scored.size)
        assertEquals(2, s.corrected.map { it.key }.toSet().size)
        assertTrue(s.cancelled.isEmpty())
    }

    @Test
    fun openingTheAppBetweenScoreAndDetailStaysSilent() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(null)
        s.feed(ahead(live))
        s.feed(ahead(live).copy(goals = live.goals + secondGoal(live)))
        assertTrue(s.scored.isEmpty())
    }

    @Test
    fun shootoutScoreIsNotAGoal() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        val feed = ahead(live)
        s.feed(feed.copy(game = feed.game.copy(period = feed.game.period!!.copy(type = PeriodType.SO))))
        assertEquals(2, s.scored.size)
    }

    /** Vécu le 29 décembre 2026 (CBJ à MTL) : le but a sonné trois fois à cause d'une ancienne copie du match. */
    @Test
    fun oldCopyNeverRingsAgain() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val scored = ahead(live).copy(goals = live.goals + secondGoal(live).copy(assists = emptyList()))
        val detailed = ahead(live).copy(goals = live.goals + secondGoal(live))
        val s = Session(TrackState(live.game.id), restartEachStep = true)
        for (feed in listOf(live, scored, detailed, live, detailed, scored, live, detailed)) s.feed(feed)
        assertEquals(3, s.scored.size)
        assertTrue(s.cancelled.isEmpty())
        assertTrue(s.actions.none { it is AlertAction.GoalReinstated })
    }

    @Test
    fun oldCopiesAreRecognized() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val old = live.copy(events = live.events.dropLast(5), goals = live.goals.dropLast(1))
        val order = FeedOrder()
        assertSame(live, order.choose(null, live, 0))
        assertSame("une ancienne copie est ignorée", live, order.choose(live, old, 20_000))
        assertSame(live, order.choose(live, live, 40_000))
        assertSame(live, order.choose(live, old, 60_000))
        assertSame(live, order.choose(live, old, 80_000))
        assertSame("si elle persiste, c'est une correction", old, order.choose(live, old, 106_000))
        // Un but retiré après révision, avec un nouvel événement : c'est bien plus récent.
        val reviewed = live.copy(goals = live.goals.dropLast(1), events = live.events.dropLast(1) + live.events.last().copy(eventId = 9_999))
        assertSame(reviewed, order.choose(live, reviewed, 120_000))
        // Le score qui change sans nouvel événement est accepté aussi.
        val score = ahead(live)
        assertSame(score, order.choose(live, score, 140_000))
        val over = old.copy(game = old.game.copy(phase = GamePhase.FINAL))
        assertSame(over, order.choose(live, over, 160_000))
    }

    @Test
    fun twoQuickGoalsAreTwoAlerts() {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val s = Session(TrackState(live.game.id))
        s.feed(live)
        val second = live.goals.last().copy(eventId = 210, time = "08:47", scorer = "W. Nylander", awayScore = 2)
        s.feed(live.copy(goals = live.goals + second))
        assertEquals(3, s.scored.map { it.key }.toSet().size)
    }
}
