package io.github.aliasgprime.palettelive

import android.app.Application
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.store.SettingsStore
import io.github.aliasgprime.palettelive.live.SimulationRun
import io.github.aliasgprime.palettelive.logic.ZoneTime
import io.github.aliasgprime.palettelive.logic.zoneTime
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.Labels
import io.github.aliasgprime.palettelive.ui.components.Ice
import io.github.aliasgprime.palettelive.ui.components.kindColor
import io.github.aliasgprime.palettelive.ui.components.looksAlike
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RinkMapTest {
    private val labels = Labels(ApplicationProvider.getApplicationContext<Application>().resources)

    /** Chaque équipe tire presque toujours dans la zone adverse, quelle que soit la période. */
    @Test
    fun visitorsAlwaysDefendOnTheLeft() {
        for (id in listOf(Fixtures.OT_GAME, Fixtures.SO_GAME, Fixtures.LIVE_GAME)) {
            val feed = Fixtures.feed(id)
            val home = feed.game.home.team.abbrev
            val shots = feed.events.filter { it.spot != null && it.kind in setOf("goal", "shot-on-goal") }
            assertTrue(shots.size > 10)
            for (period in shots.map { it.period }.distinct()) {
                val inPeriod = shots.filter { it.period == period && abs(it.spot!!.x) > 25 }
                val right = inPeriod.count { (it.spot!!.x < 0) == (it.team == home) }
                assertTrue("$id $period : $right sur ${inPeriod.size}", right >= inPeriod.size * 0.8)
            }
        }
    }

    @Test
    fun everyLocatedEventHasTeamAndShootoutIsLeftOut() {
        val overtime = Fixtures.feed(Fixtures.OT_GAME).events.filter { it.spot != null }
        assertEquals(224, overtime.size)
        assertTrue(overtime.all { it.team != null })
        val shootout = Fixtures.feed(Fixtures.SO_GAME).events
        assertTrue(shootout.any { it.period.type == PeriodType.SO })
        assertTrue(shootout.none { it.period.type == PeriodType.SO && it.spot != null })
    }

    /** Valeurs calculées à part, par l'outil qui a servi à comparer l'estimation aux moyennes officielles. */
    @Test
    fun zoneTimeMatchesReferenceCalculation() {
        assertEquals(ZoneTime(40, 19, 41), zoneTime(Fixtures.feed(Fixtures.OT_GAME).events))
        assertEquals(ZoneTime(42, 20, 38), zoneTime(Fixtures.feed(Fixtures.SO_GAME).events))
        assertEquals(ZoneTime(44, 24, 32), zoneTime(Fixtures.feed(Fixtures.LIVE_GAME).events))
    }

    @Test
    fun zoneTimeWaitsForEnoughPlay() {
        assertNull(zoneTime(emptyList()))
        assertNull(zoneTime(Fixtures.feed(Fixtures.FUTURE_GAME).events))
        val source = Fixtures.feed(Fixtures.OT_GAME)
        fun after(seconds: Long) = SimulationRun(source, 1, false, 0).feed(seconds * 1000)
        assertNull(zoneTime(after(60 + 120).events))
        assertNotNull(zoneTime(after(60 + 600).events))
        val points = listOf(120L, 600L, 1200L).map { t -> after(60 + t).events.count { it.spot != null } }
        assertEquals("les points s'ajoutent au fil du match", points.sorted().distinct(), points)
    }

    @Test
    fun everyCategoryHasItsOwnColor() {
        val kinds = listOf("goal", "shot-on-goal", "missed-shot", "blocked-shot", "faceoff", "hit", "giveaway", "takeaway", "penalty")
        assertEquals(kinds.size, kinds.map(::kindColor).toSet().size)
        val seen = Fixtures.feed(Fixtures.OT_GAME).events.filter { it.spot != null }.map { it.kind }.toSet()
        assertTrue("catégorie sans couleur : ${seen - kinds.toSet()}", kinds.containsAll(seen))
    }

    @Test
    fun chosenColorsAreKeptAndCanBeReset() = runBlocking {
        val store = SettingsStore(ApplicationProvider.getApplicationContext<Application>())
        val yellow = 0xFFE8C000.toInt()
        store.setKindColor("hit", 0xFF123456.toInt())
        store.setKindColor("hit", yellow)
        store.setKindColor("penalty", yellow)
        assertEquals(mapOf("hit" to yellow, "penalty" to yellow), store.current().kindColors)
        assertEquals(Color(yellow), kindColor("hit", store.current().kindColors))
        store.setKindColor("penalty", null)
        assertEquals(mapOf("hit" to yellow), store.current().kindColors)
        assertEquals(kindColor("penalty"), kindColor("penalty", store.current().kindColors))
        store.setKindColor("hit", null)
    }

    @Test
    fun similarColorsAreReported() {
        assertTrue(looksAlike(kindColor("hit"), kindColor("penalty")))
        assertTrue(looksAlike(Color.White, Ice))
        assertFalse(looksAlike(Color(0xFFE8C000), kindColor("penalty")))
        assertFalse(looksAlike(kindColor("goal"), kindColor("takeaway")))
    }

    @Test
    fun detailsAreWrittenInFrench() {
        val feed = Fixtures.feed(Fixtures.OT_GAME)
        val shot = feed.events.first { it.kind == "shot-on-goal" }
        assertTrue(labels.eventDetail(shot, feed.goals).contains("arrêté par"))
        val goals = feed.events.filter { it.kind == "goal" }
        assertTrue(goals.all { labels.eventDetail(it, feed.goals).isNotBlank() })
        val kinds = feed.events.filter { it.spot != null }.map { it.kind }.toSet()
        assertTrue(kinds.none { labels.eventGroup(it) == labels.event("inconnu") })
    }
}
