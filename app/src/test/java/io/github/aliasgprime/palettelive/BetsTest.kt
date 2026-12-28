package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.other.PolymarketApi
import io.github.aliasgprime.palettelive.logic.untilDecided
import io.github.aliasgprime.palettelive.logic.visibleBets
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Vraies réponses de Polymarket pour Toronto à Montréal, le 26 décembre 2026 (3 à 2 pour Montréal en prolongation). */
class BetsTest {
    private val game = Fixtures.feed(Fixtures.LIVE_GAME).game
    private val event = Fixtures.text("polymarket-event.json")
    private val history = Fixtures.text("polymarket-history.json")
    private val slug = "nhl-tor-mon-2026-12-26"

    @Test
    fun readsTheMarketOfTheGame() = runBlocking {
        val urls = mutableListOf<String>()
        val api = PolymarketApi(TextFetcher { url -> urls += url; if ("/events" in url) event else history })
        val bets = api.bets(game)
        api.bets(game)
        assertTrue(bets.found)
        assertTrue(bets.points.size > 150)
        // Le marché n'est cherché qu'une fois.
        assertEquals(listOf(1, 2), listOf(urls.count { "slug=$slug" in it }, urls.count { "/v2/prices-history" in it }))
        // Le visiteur a perdu.
        assertEquals(0.0f, bets.points.last().away, 0.01f)
        assertEquals(0.445f, bets.points.first().away, 0.001f)
    }

    @Test
    fun noMarketMeansNothingToShow() = runBlocking {
        assertEquals(GameBets(found = false), PolymarketApi(TextFetcher { "[]" }).bets(game))
        // Une réponse où les équipes seraient inversées est refusée.
        assertNull(PolymarketApi.parseToken(event.replace(slug, "nhl-mon-tor-2026-12-26"), "nhl-mon-tor-2026-12-26"))
        assertNotNull(PolymarketApi.parseToken(event, slug))
    }

    @Test
    fun usesThePolymarketTeamCodes() {
        fun slug(away: String, home: String) = PolymarketApi.slug(
            game.copy(date = "2026-12-31", away = game.away.copy(team = Team(abbrev = away)), home = game.home.copy(team = Team(abbrev = home))),
        )
        assertEquals("nhl-mon-tb-2026-12-31", slug("MTL", "TBL"))
        assertEquals("nhl-las-sj-2026-12-31", slug("VGK", "SJS"))
        assertEquals("nhl-cal-utah-2026-12-31", slug("CGY", "UTA"))
        assertEquals("nhl-nj-lak-2026-12-31", slug("NJD", "LAK"))
    }

    @Test
    fun curveStopsWhenTheWinnerIsKnownAndRespectsTheDelay() {
        val points = PolymarketApi.parseHistory(history).points
        val shown = untilDecided(points)
        assertTrue(shown.size < points.size)
        assertEquals(1, shown.count { it.away <= 0.01f })
        val now = points[100].at
        assertEquals(points, visibleBets(points, now, 0))
        assertTrue(visibleBets(points, now, 60).all { it.at <= now - 60_000 })
    }
}
