package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.Fixtures.api
import io.github.aliasgprime.palettelive.data.nhl.ClockDto
import io.github.aliasgprime.palettelive.data.nhl.GameDto
import io.github.aliasgprime.palettelive.data.nhl.LandingDto
import io.github.aliasgprime.palettelive.data.nhl.NhlMapper
import io.github.aliasgprime.palettelive.data.nhl.PlayByPlayDto
import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class NhlParsingTest {
    @Test
    fun schedule() = runBlocking {
        val games = api.schedule("MTL")
        assertEquals(89, games.size)
        assertEquals(84, games.count { it.type == GameType.REGULAR })
        assertTrue(games.all { it.involves("MTL") && it.startMillis > 0 })
        val live = games.single { it.phase.isLive }
        assertEquals(Fixtures.LIVE_GAME, live.id)
        val ot = games.single { it.id == Fixtures.OT_GAME }
        assertEquals(PeriodType.OT, ot.endedIn)
        assertEquals(Outcome.OT_LOSS, ot.outcomeFor("MTL"))
        assertEquals(Outcome.WIN, ot.outcomeFor("CBJ"))
        assertTrue(ot.broadcasts.any { it.network == "RDS" && it.country == "CA" })
    }

    @Test
    fun namesPreferFrench() = runBlocking {
        val ottawa = api.standings().rows.single { it.team.abbrev == "OTT" }
        assertEquals("Sénateurs", ottawa.team.name)
        assertEquals("Sénateurs d'Ottawa", ottawa.fullName)
    }

    @Test
    fun overtimeGameFeedMatchesOfficialSummary() {
        val feed = Fixtures.feed(Fixtures.OT_GAME)
        assertEquals(GamePhase.FINAL, feed.game.phase)
        assertEquals(7, feed.goals.size)
        assertEquals("C. Coyle", feed.goals.last().scorer)
        assertEquals(PeriodType.OT, feed.goals.last().period.type)
        // Les tirs par période recalculés donnent le total officiel.
        assertEquals(feed.game.home.shots, feed.shotsByPeriod.sumOf { it.home })
        assertEquals(feed.game.away.shots, feed.shotsByPeriod.sumOf { it.away })
        assertEquals(3, feed.penalties.size)
        assertEquals("N. Dobson", feed.penalties.first().player)
    }

    /** La force numérique déduite du fil doit concorder avec celle du sommaire officiel. */
    @Test
    fun strengthMatchesLanding() {
        for ((id, landing) in listOf(
            Fixtures.OT_GAME to "final-ot-landing",
            Fixtures.SO_GAME to "final-so-landing",
            Fixtures.LIVE_GAME to "live-landing",
        )) {
            val official = TolerantJson.parseToJsonElement(Fixtures.text("$landing.json")).jsonObject["summary"]!!
                .jsonObject["scoring"]!!.jsonArray
                // Le but gagnant en tirs de barrage y figure, mais n'est pas un but du match.
                .filter { it.jsonObject["periodDescriptor"]!!.jsonObject["periodType"]!!.jsonPrimitive.content != "SO" }
                .flatMap { it.jsonObject["goals"]!!.jsonArray }
                .associate { it.jsonObject["eventId"]!!.jsonPrimitive.content.toInt() to it.jsonObject["strength"]!!.jsonPrimitive.content }
            val feed = Fixtures.feed(id)
            assertEquals(official.keys, feed.goals.map { it.eventId }.toSet())
            for (goal in feed.goals) {
                val expected = when (official[goal.eventId]) {
                    "pp" -> Strength.POWER_PLAY
                    "sh" -> Strength.SHORT_HANDED
                    else -> Strength.EVEN
                }
                assertEquals("but ${goal.eventId}", expected, goal.strength)
            }
        }
    }

    @Test
    fun strengthIgnoresExtraAttacker() {
        // Filet désert : le visiteur a retiré son gardien (0651), le club local marque à forces égales.
        assertEquals(Strength.EVEN to true, NhlMapper.strength("0651", scoringTeamIsHome = true))
        assertEquals(Strength.POWER_PLAY to false, NhlMapper.strength("1451", scoringTeamIsHome = true))
        assertEquals(Strength.SHORT_HANDED to false, NhlMapper.strength("1451", scoringTeamIsHome = false))
        assertEquals(Strength.EVEN to false, NhlMapper.strength("1331", scoringTeamIsHome = false))
        assertEquals(Strength.EVEN to false, NhlMapper.strength(null, scoringTeamIsHome = false))
    }

    @Test
    fun shootout() {
        val feed = Fixtures.feed(Fixtures.SO_GAME)
        assertEquals(PeriodType.SO, feed.game.endedIn)
        assertEquals(3, feed.game.away.score)
        assertEquals(4, feed.game.home.score)
        assertEquals("les buts en tirs de barrage ne sont pas des buts du match", 6, feed.goals.size)
        assertEquals(5, feed.shootout.size)
        assertEquals(3, feed.shootout.count { it.team == "MTL" && it.scored })
        assertEquals(1, feed.shootout.count { it.team == "BUF" && it.scored })
    }

    @Test
    fun liveIntermissionWithChallenge() {
        val feed = Fixtures.feed(Fixtures.LIVE_GAME)
        assertEquals(GamePhase.INTERMISSION, feed.game.phase)
        assertEquals(2, feed.goals.size)
        assertEquals("chlg-hm-off-side", feed.challenges.single().reason)
    }

    @Test
    fun futureGame() {
        val feed = Fixtures.feed(Fixtures.FUTURE_GAME)
        assertEquals(GamePhase.UPCOMING, feed.game.phase)
        assertNull(feed.game.home.score)
        assertTrue(feed.goals.isEmpty())
    }

    @Test
    fun gameStates() {
        val playing = ClockDto(inIntermission = false)
        assertEquals(GamePhase.UPCOMING, NhlMapper.phase("FUT", "OK", null))
        assertEquals(GamePhase.PREGAME, NhlMapper.phase("PRE", "OK", null))
        assertEquals(GamePhase.LIVE, NhlMapper.phase("LIVE", "OK", playing))
        assertEquals(GamePhase.LIVE, NhlMapper.phase("CRIT", "OK", playing))
        assertEquals(GamePhase.INTERMISSION, NhlMapper.phase("LIVE", "OK", ClockDto(inIntermission = true)))
        for (s in listOf("OVER", "FINAL", "OFF")) assertEquals(GamePhase.FINAL, NhlMapper.phase(s, "OK", null))
        assertEquals(GamePhase.POSTPONED, NhlMapper.phase("FUT", "PPD", null))
        assertEquals(GamePhase.CANCELLED, NhlMapper.phase("FUT", "CNCL", null))
        assertEquals(GamePhase.SUSPENDED, NhlMapper.phase("LIVE", "SUSP", playing))
        assertEquals(GamePhase.UPCOMING, NhlMapper.phase("NOUVEL_ETAT", "OK", null))
    }

    @Test
    fun boxscoreRailAndStars() = runBlocking {
        val box = api.box(Fixtures.OT_GAME)
        assertEquals(18, box.away.skaters.size)
        assertEquals("J. Fowler", box.away.goalies.single { it.starter }.name)
        val rail = api.rail(Fixtures.OT_GAME)
        assertEquals("1/1", rail.stats.single { it.category == "powerPlay" }.home)
        assertEquals("Martin St. Louis", rail.awayCoach)
        assertEquals(3, rail.seasonSeries.size)
        assertEquals(GamePhase.FINAL, rail.phase)
        val stars = api.summary(Fixtures.OT_GAME).stars
        assertEquals(listOf("I. Provorov", "C. Coyle", "J. Greaves"), stars.map { it.name })
    }

    @Test
    fun teamAndPlayers() = runBlocking {
        val roster = api.roster("MTL")
        assertEquals(23, roster.size)
        assertEquals("Québec, Canada", roster.single { it.name == "Alexandre Carrier" }.birthPlace)
        assertEquals(36, api.prospects("MTL").size)
        val stats = api.clubStats("MTL")
        assertEquals(26, stats.skaters.size)
        assertEquals(2, stats.goalies.size)
        val suzuki = api.player(8480018)
        assertEquals("Nick Suzuki", suzuki.name)
        assertEquals("Canadiens de Montréal", suzuki.teamName)
        assertEquals(35, suzuki.seasonStats?.points)
        assertEquals(511, suzuki.career?.points)
        assertEquals(8, suzuki.seasons.size)
        assertTrue(api.player(8478470).isGoalie)
        val log = api.gameLog(8480018)
        assertEquals(32, log.entries.size)
        assertEquals(35, log.entries.sumOf { it.points })
    }

    @Test
    fun bracketAndPlayoffSchedule() = runBlocking {
        val bracket = api.bracket(2026)
        assertEquals(15, bracket.series.size)
        val last = api.schedule("MTL").let { _ -> NhlMapper.schedule(TolerantJson.decodeFromString(io.github.aliasgprime.palettelive.data.nhl.ClubScheduleDto.serializer(), Fixtures.text("playoff-schedule.json"))) }.last()
        assertEquals(GameType.PLAYOFF, last.type)
        assertEquals(SeriesStatus(round = 3, homeWins = 4, awayWins = 1, gameNumber = 5), last.series)
    }

    @Test
    fun scoreboard() = runBlocking {
        val day = api.scores(null)
        assertEquals(11, day.games.size)
        val florida = day.games.first { it.home.team.abbrev == "FLA" }
        assertEquals(PowerPlay("FLA", 5, 4, "00:37"), florida.powerPlay)
    }

    @Test
    fun toleratesMissingAndUnknownFields() {
        val empty = TolerantJson.decodeFromString(GameDto.serializer(), "{}")
        assertEquals(GamePhase.UPCOMING, NhlMapper.game(empty).phase)
        val odd = """{"id":1,"gameState":"LIVE","nouveau":{"a":[1]},"venue":"Centre Bell","homeTeam":{"id":8,"abbrev":"MTL","score":null},
            "plays":[{"eventId":5,"typeDescKey":"evenement-inconnu"},{"eventId":6,"typeDescKey":"goal","details":{"eventOwnerTeamId":8}}]}"""
        val feed = NhlMapper.feed(
            TolerantJson.decodeFromString(GameDto.serializer(), odd),
            TolerantJson.decodeFromString(PlayByPlayDto.serializer(), odd),
        )
        assertEquals("Centre Bell", feed.game.venue)
        assertNull(feed.goals.single().scorer)
        assertTrue(NhlMapper.summary(empty, LandingDto()).stars.isEmpty())
    }
}
