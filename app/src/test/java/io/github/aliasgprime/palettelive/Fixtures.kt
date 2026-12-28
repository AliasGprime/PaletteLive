package io.github.aliasgprime.palettelive

import io.github.aliasgprime.palettelive.data.HttpStatusException
import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.nhl.*
import io.github.aliasgprime.palettelive.model.GameFeed
import io.github.aliasgprime.palettelive.model.Shift
import kotlinx.coroutines.runBlocking

/** Vraies réponses enregistrées le 26 décembre 2026 (voir docs/SOURCES.md). */
object Fixtures {
    const val OT_GAME = 2026020594L
    const val SO_GAME = 2026020092L
    const val LIVE_GAME = 2026020604L
    const val FUTURE_GAME = 2026020615L

    fun text(name: String): String =
        checkNotNull(javaClass.classLoader?.getResource("fixtures/$name")) { name }.readText()

    private val routes = mapOf(
        "club-schedule-season/MTL/now" to "club-schedule",
        "club-schedule-season/MTL/20252026" to "playoff-schedule",
        "score/now" to "score",
        "standings/now" to "standings",
        "roster/MTL/current" to "roster",
        "prospects/MTL" to "prospects",
        "club-stats/MTL/now" to "club-stats",
        "playoff-bracket/2026" to "playoff-bracket-2026",
        "playoff-bracket/2027" to "playoff-bracket-2027",
        "player/8480018/landing" to "player-skater",
        "player/8478470/landing" to "player-goalie",
        "player/8480018/game-log/now" to "game-log",
        "gamecenter/$OT_GAME/play-by-play" to "final-ot-play-by-play",
        "gamecenter/$OT_GAME/landing" to "final-ot-landing",
        "gamecenter/$OT_GAME/boxscore" to "final-ot-boxscore",
        "gamecenter/$OT_GAME/right-rail" to "final-ot-right-rail",
        "gamecenter/$SO_GAME/play-by-play" to "final-so-play-by-play",
        "gamecenter/$SO_GAME/landing" to "final-so-landing",
        "gamecenter/$SO_GAME/right-rail" to "final-so-right-rail",
        "gamecenter/$LIVE_GAME/play-by-play" to "live-play-by-play",
        "gamecenter/$LIVE_GAME/landing" to "live-landing",
        "gamecenter/$FUTURE_GAME/play-by-play" to "future-play-by-play",
        "gamecenter/$FUTURE_GAME/landing" to "future-landing",
        "gamecenter/$FUTURE_GAME/right-rail" to "future-right-rail",
    )

    val fetcher = TextFetcher { url ->
        if (url == "${NhlApi.SHIFTS}?cayenneExp=gameId=$OT_GAME") return@TextFetcher text("final-ot-shifts.json")
        val path = url.removePrefix(NhlApi.BASE + "/")
        routes[path]?.let { text("$it.json") } ?: throw HttpStatusException(404, url)
    }

    val api = NhlApi(fetcher)

    fun feed(id: Long): GameFeed = runBlocking { api.feed(id) }

    fun feed(name: String): GameFeed = text("$name.json").let {
        NhlMapper.feed(TolerantJson.decodeFromString(GameDto.serializer(), it), TolerantJson.decodeFromString(PlayByPlayDto.serializer(), it))
    }

    val shifts: List<Shift> by lazy { runBlocking { api.shifts(OT_GAME) } }
}
