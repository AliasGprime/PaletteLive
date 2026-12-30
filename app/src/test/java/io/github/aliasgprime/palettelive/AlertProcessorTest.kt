package io.github.aliasgprime.palettelive

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.store.AppDatabase
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.live.*
import io.github.aliasgprime.palettelive.model.GameFeed
import io.github.aliasgprime.palettelive.ui.Labels
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Le chemin complet d'une simulation : relevé, moteur, base de données, texte de l'alerte. */
@RunWith(AndroidJUnit4::class)
class AlertProcessorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val texts = AlertTexts(context.resources, Labels(context.resources))
    private val on = Settings(alertsEnabled = true)
    private val source = Fixtures.feed(Fixtures.OT_GAME)

    private class Sink : AlertSink {
        val posted = mutableListOf<AlertContent>()
        override fun post(content: AlertContent) { posted += content }
        fun tags(channel: AlertChannel) = posted.filter { it.channel == channel }.map { it.tag }
    }

    @After
    fun close() = db.close()

    /** Rejoue le match. `restart` recrée tout à chaque relevé, comme si l'application était tuée. */
    private fun replay(settings: Settings, refused: Boolean = true, restart: Boolean = true): Sink = runBlocking {
        val sink = Sink()
        val run = SimulationRun(source, 60, refused, 0)
        AlertProcessor(db.dao(), texts, sink).arm(run.gameId)
        val shared = AlertProcessor(db.dao(), texts, sink)
        for (second in 0..180) {
            val processor = if (restart) AlertProcessor(db.dao(), texts, sink) else shared
            val feed: GameFeed = run.feed(second * 1000L)
            processor.process(feed, settings)
            processor.process(feed, settings)
        }
        sink
    }

    @Test
    fun simulationSendsEveryAlertOnce() {
        val sink = replay(on)
        assertEquals(1, sink.tags(AlertChannel.START).size)
        val goals = sink.posted.filter { it.channel == AlertChannel.MY_GOAL || it.channel == AlertChannel.OPPONENT_GOAL }
        assertEquals("7 buts, 1 but refusé et son annulation", 9, goals.size)
        assertEquals("l'annulation remplace l'annonce", 8, goals.map { it.tag }.toSet().size)
        val refused = goals.filter { it.tag.endsWith("999999") }
        assertEquals(listOf(AlertContent.Sound.NORMAL, AlertContent.Sound.AGAIN), refused.map { it.sound })
        assertTrue(refused.last().title.startsWith("But refusé."))
        assertTrue(refused.last().text, "hors-jeu" in refused.last().text)
        assertEquals(1, sink.tags(AlertChannel.FINAL).size)
    }

    @Test
    fun earlyGoalIsCompletedInTheSameNotification() = runBlocking {
        val live = Fixtures.feed(Fixtures.LIVE_GAME)
        val sink = Sink()
        val processor = AlertProcessor(db.dao(), texts, sink)
        processor.arm(live.game.id)
        val before = live.goals.filter { it.team != "MTL" }
        processor.process(live.copy(goals = before), on)
        processor.process(live, on)
        val (early, full) = sink.posted.filter { it.channel == AlertChannel.MY_GOAL }
        assertEquals(early.tag, full.tag)
        assertTrue(early.title, early.title.startsWith("But des Canadiens! MTL 1"))
        assertEquals(listOf(AlertContent.Sound.NORMAL, AlertContent.Sound.SILENT_UPDATE), listOf(early.sound, full.sound))
        assertEquals("sans marqueur ni heure", 2, early.text.lines().size)
        assertFalse(early.text, early.text.trim().endsWith(","))
        assertEquals(3, full.text.lines().size)
    }

    @Test
    fun wording() {
        val sink = replay(on, refused = false)
        assertEquals("Le match commence", sink.posted.first().title)
        val mine = sink.posted.first { it.channel == AlertChannel.MY_GOAL }
        assertTrue(mine.title, Regex("But des Canadiens! MTL \\d, CBJ \\d").matches(mine.title))
        assertEquals(3, mine.text.lines().size)
        val final = sink.posted.last()
        assertEquals("Défaite. MTL 3, CBJ 4", final.title)
        assertTrue(final.text, "prol." in final.text)
        assertTrue(sink.posted.all { it.gameId == -Fixtures.OT_GAME })
    }

    @Test
    fun noScoreModeRevealsNothing() {
        val sink = replay(on.copy(hideScores = true))
        assertEquals(listOf(AlertChannel.START, AlertChannel.FINAL), sink.posted.map { it.channel })
        assertEquals("Match terminé", sink.posted.last().title)
        for (alert in sink.posted) assertFalse(alert.title + alert.text, Regex("MTL \\d|CBJ \\d|Défaite|Victoire|prol").containsMatchIn(alert.title + alert.text))
    }

    @Test
    fun eachTypeIsIndependent() {
        assertTrue(replay(on.copy(myGoals = false)).tags(AlertChannel.MY_GOAL).isEmpty())
        clear()
        assertTrue(replay(on.copy(opponentGoals = false)).tags(AlertChannel.OPPONENT_GOAL).isEmpty())
        clear()
        assertTrue(replay(on.copy(gameStart = false)).tags(AlertChannel.START).isEmpty())
        clear()
        assertTrue(replay(on.copy(finalResult = false)).tags(AlertChannel.FINAL).isEmpty())
        clear()
        assertTrue(replay(on.copy(alertsEnabled = false)).posted.isEmpty())
    }

    private fun clear() = runBlocking { db.dao().deleteTrackedGame(-Fixtures.OT_GAME) }

    @Test
    fun openingTheAppMidGameDoesNotAnnouncePastGoals() = runBlocking {
        val sink = Sink()
        val run = SimulationRun(source, 60, false, 0)
        val processor = AlertProcessor(db.dao(), texts, sink)
        processor.process(run.feed(60_000), on)
        assertTrue(sink.posted.isEmpty())
        processor.process(run.feed(300_000), on)
        assertTrue("les buts suivants sont annoncés", sink.posted.isNotEmpty())
    }
}
