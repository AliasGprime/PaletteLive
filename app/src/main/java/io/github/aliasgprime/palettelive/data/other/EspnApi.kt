package io.github.aliasgprime.palettelive.data.other

import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.model.Injury
import io.github.aliasgprime.palettelive.model.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

interface InjurySource {
    suspend fun injuries(espnTeam: String): List<Injury>
}

interface TransactionSource {
    suspend fun transactions(espnTeam: String): List<Transaction>
}

/**
 * Points d'accès publics d'ESPN, non documentés. Ils couvrent toute la ligue et ne se filtrent
 * pas par équipe : on ne conserve que l'équipe demandée.
 */
class EspnApi(private val fetcher: TextFetcher) : InjurySource, TransactionSource {

    override suspend fun injuries(espnTeam: String): List<Injury> {
        val body = fetcher.get("$BASE/injuries")
        return withContext(Dispatchers.Default) { parseInjuries(body, espnTeam) }
    }

    override suspend fun transactions(espnTeam: String): List<Transaction> {
        val body = fetcher.get("$BASE/transactions?limit=500")
        return withContext(Dispatchers.Default) { parseTransactions(body, espnTeam) }
    }

    @Serializable
    private data class InjuriesDto(val injuries: List<TeamInjuriesDto> = emptyList())

    @Serializable
    private data class TeamInjuriesDto(val displayName: String = "", val injuries: List<InjuryDto> = emptyList())

    @Serializable
    private data class InjuryDto(
        val status: String = "",
        val date: String? = null,
        val athlete: AthleteDto = AthleteDto(),
        val details: DetailsDto? = null,
    )

    @Serializable
    private data class AthleteDto(val displayName: String = "", val position: PositionDto? = null)

    @Serializable
    private data class PositionDto(val abbreviation: String? = null)

    @Serializable
    private data class DetailsDto(val type: String? = null, val side: String? = null, val returnDate: String? = null)

    @Serializable
    private data class TransactionsDto(val transactions: List<TransactionDto> = emptyList())

    @Serializable
    private data class TransactionDto(val date: String = "", val description: String = "", val team: TeamDto? = null)

    @Serializable
    private data class TeamDto(val displayName: String = "")

    companion object {
        const val BASE = "https://site.api.espn.com/apis/site/v2/sports/hockey/nhl"
        const val CANADIENS = "Montreal Canadiens"

        fun parseInjuries(body: String, team: String): List<Injury> =
            TolerantJson.decodeFromString(InjuriesDto.serializer(), body).injuries
                .filter { it.displayName == team }
                .flatMap { it.injuries }
                .filter { it.athlete.displayName.isNotBlank() }
                .map {
                    Injury(
                        player = it.athlete.displayName,
                        position = it.athlete.position?.abbreviation,
                        status = it.status,
                        bodyPart = it.details?.type,
                        side = it.details?.side?.takeIf { s -> s == "Left" || s == "Right" },
                        returnDate = it.details?.returnDate,
                        updated = it.date,
                    )
                }

        fun parseTransactions(body: String, team: String): List<Transaction> =
            TolerantJson.decodeFromString(TransactionsDto.serializer(), body).transactions
                .filter { it.team?.displayName == team && it.description.isNotBlank() }
                .map { Transaction(it.date.take(10), it.description) }
    }
}
