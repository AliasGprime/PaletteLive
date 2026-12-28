package io.github.aliasgprime.palettelive.data.other

import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.model.BetPoint
import io.github.aliasgprime.palettelive.model.Game
import io.github.aliasgprime.palettelive.model.GameBets
import io.github.aliasgprime.palettelive.model.GamePhase
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer

fun interface BetSource {
    suspend fun bets(game: Game): GameBets
}

/**
 * Données publiques de Polymarket, en lecture seule et sans clé. Un match se retrouve par son adresse, formée des codes
 * du visiteur et de l'équipe locale et de la date. Voir docs/SOURCES.md.
 */
class PolymarketApi(private val fetcher: TextFetcher) : BetSource {
    /** Le jeton d'un marché ne change jamais : on ne le cherche qu'une fois par match. */
    private val tokens = ConcurrentHashMap<Long, String>()

    override suspend fun bets(game: Game): GameBets {
        val token = tokens[game.id] ?: findToken(game)?.also { tokens[game.id] = it } ?: return GameBets(found = false)
        val start = game.startMillis / 1000 - LEAD_SECONDS
        // Sans largeur demandée, le service donne la série la plus fine qu'il a gardée.
        val end = if (game.phase == GamePhase.FINAL) "&end=${start + SPAN_SECONDS}" else ""
        val body = fetcher.get("$HISTORY?token_id=$token&start=$start$end")
        return withContext(Dispatchers.Default) { parseHistory(body) }
    }

    private suspend fun findToken(game: Game): String? {
        val slug = slug(game)
        val body = fetcher.get("$EVENTS?slug=$slug")
        return withContext(Dispatchers.Default) { parseToken(body, slug) }
    }

    @Serializable
    private data class EventDto(val slug: String = "", val markets: List<MarketDto> = emptyList(), val teams: List<TeamDto> = emptyList())

    @Serializable
    private data class TeamDto(val abbreviation: String = "", val ordering: String = "")

    /** Ces deux listes arrivent sous forme de texte JSON. */
    @Serializable
    private data class MarketDto(val sportsMarketType: String = "", val outcomes: String = "[]", val clobTokenIds: String = "[]")

    @Serializable
    private data class HistoryDto(val data: List<PriceDto> = emptyList())

    @Serializable
    private data class PriceDto(val timestamp: Long = 0, val price: Double = -1.0)

    companion object {
        private const val EVENTS = "https://gamma-api.polymarket.com/events"
        private const val HISTORY = "https://data-api.polymarket.com/v2/prices-history"
        private const val LEAD_SECONDS = 600
        private const val SPAN_SECONDS = 5 * 3600

        /** Codes de Polymarket qui diffèrent de ceux de la LNH, relevés sur les marchés de la saison. */
        private val CODES = mapOf(
            "MTL" to "mon", "TBL" to "tb", "VGK" to "las", "CGY" to "cal", "NJD" to "nj", "SJS" to "sj", "UTA" to "utah",
        )

        private fun code(abbrev: String) = CODES[abbrev] ?: abbrev.lowercase()

        fun slug(game: Game) = "nhl-${code(game.away.team.abbrev)}-${code(game.home.team.abbrev)}-${game.date}"

        /** Jeton du visiteur dans le marché du gagnant, ou `null` si ce marché n'existe pas. */
        fun parseToken(body: String, slug: String): String? {
            val event = TolerantJson.decodeFromString(ListSerializer(EventDto.serializer()), body).firstOrNull { it.slug == slug } ?: return null
            // Le visiteur vient toujours en premier; au moindre doute, mieux vaut ne rien montrer que d'inverser les équipes.
            val away = event.teams.firstOrNull { it.ordering == "away" }?.abbreviation
            if (away != null && away != slug.split('-')[1]) return null
            val market = event.markets.singleOrNull { it.sportsMarketType == "moneyline" } ?: return null
            val strings = ListSerializer(String.serializer())
            if (TolerantJson.decodeFromString(strings, market.outcomes).size != 2) return null
            return TolerantJson.decodeFromString(strings, market.clobTokenIds).takeIf { it.size == 2 }?.first()
        }

        fun parseHistory(body: String) = GameBets(
            found = true,
            points = TolerantJson.decodeFromString(HistoryDto.serializer(), body).data
                .filter { it.price in 0.0..1.0 && it.timestamp > 0 }
                .map { BetPoint(it.timestamp * 1000, it.price.toFloat()) }
                .sortedBy { it.at },
        )
    }
}
