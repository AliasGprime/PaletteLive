package io.github.aliasgprime.palettelive.data.nhl

import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Réglages communs : champs inconnus ignorés, valeurs nulles remplacées par le défaut. */
val TolerantJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
    isLenient = true
}

/** Fournit le fil d'un match. Le simulateur en offre une version locale. */
fun interface FeedSource {
    suspend fun feed(gameId: Long): GameFeed
}

/** Accès à l'API web de la LNH (`api-web.nhle.com/v1`). Voir docs/SOURCES.md. */
class NhlApi(private val fetcher: TextFetcher, private val base: String = BASE) : FeedSource {

    private suspend fun <A, R> call(path: String, a: KSerializer<A>, map: (A) -> R): R {
        val body = fetcher.get("$base/$path")
        return withContext(Dispatchers.Default) { map(TolerantJson.decodeFromString(a, body)) }
    }

    private suspend fun <A, B, R> call(path: String, a: KSerializer<A>, b: KSerializer<B>, map: (A, B) -> R): R {
        val body = fetcher.get("$base/$path")
        return withContext(Dispatchers.Default) {
            map(TolerantJson.decodeFromString(a, body), TolerantJson.decodeFromString(b, body))
        }
    }

    suspend fun schedule(team: String): List<Game> {
        val dto = call("club-schedule-season/$team/now", ClubScheduleDto.serializer()) { it }
        // Entre deux saisons, le nouveau calendrier peut être vide : on garde alors le précédent.
        val previous = dto.previousSeason
        if (dto.games.isEmpty() && previous != null) {
            return call("club-schedule-season/$team/$previous", ClubScheduleDto.serializer(), NhlMapper::schedule)
        }
        return NhlMapper.schedule(dto)
    }

    suspend fun scores(date: String?): DayScores =
        call("score/${date ?: "now"}", ScoreDto.serializer()) { dto ->
            DayScores(dto.currentDate, dto.prevDate, dto.nextDate, dto.games.map(NhlMapper::game))
        }

    override suspend fun feed(gameId: Long): GameFeed =
        call(feedPath(gameId), GameDto.serializer(), PlayByPlayDto.serializer(), NhlMapper::feed)

    private fun feedPath(gameId: Long) = "gamecenter/$gameId/play-by-play"

    /** Délai avant que la LNH renouvelle le dernier fil reçu. */
    fun feedRenewal(gameId: Long): Long? = fetcher.remainingMillis("$base/${feedPath(gameId)}")

    /** Relevé officiel des présences, sur l'autre service de la LNH. Sert aux simulations. */
    suspend fun shifts(gameId: Long): List<Shift> {
        val body = fetcher.get("$SHIFTS?cayenneExp=gameId=$gameId")
        return withContext(Dispatchers.Default) { NhlMapper.shifts(TolerantJson.decodeFromString(ShiftChartDto.serializer(), body)) }
    }

    suspend fun box(gameId: Long): GameBox =
        call("gamecenter/$gameId/boxscore", GameDto.serializer(), BoxscoreDto.serializer(), NhlMapper::box)

    suspend fun rail(gameId: Long): GameRail =
        call("gamecenter/$gameId/right-rail", RightRailDto.serializer()) { NhlMapper.rail(it, gameId) }

    suspend fun summary(gameId: Long): GameSummary =
        call("gamecenter/$gameId/landing", GameDto.serializer(), LandingDto.serializer(), NhlMapper::summary)

    suspend fun standings(): Standings = call("standings/now", StandingsDto.serializer(), NhlMapper::standings)

    suspend fun roster(team: String): List<RosterPlayer> =
        call("roster/$team/current", RosterDto.serializer(), NhlMapper::roster)

    suspend fun prospects(team: String): List<RosterPlayer> =
        call("prospects/$team", RosterDto.serializer(), NhlMapper::roster)

    suspend fun clubStats(team: String): ClubStats =
        call("club-stats/$team/now", ClubStatsDto.serializer(), NhlMapper::clubStats)

    suspend fun player(id: Long): Player = call("player/$id/landing", PlayerDto.serializer(), NhlMapper::player)

    suspend fun gameLog(id: Long): GameLog =
        call("player/$id/game-log/now", GameLogDto.serializer(), NhlMapper::gameLog)

    suspend fun bracket(year: Int): Bracket =
        call("playoff-bracket/$year", BracketDto.serializer()) { NhlMapper.bracket(year, it) }

    companion object {
        const val BASE = "https://api-web.nhle.com/v1"
        const val SHIFTS = "https://api.nhle.com/stats/rest/en/shiftcharts"
    }
}
