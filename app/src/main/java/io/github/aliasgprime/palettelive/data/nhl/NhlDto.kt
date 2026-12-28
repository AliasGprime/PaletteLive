package io.github.aliasgprime.palettelive.data.nhl

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * Objets de transport de l'API web de la LNH. Tous les champs sont facultatifs : l'API n'est
 * pas documentée et peut en retirer ou en ajouter sans préavis.
 */

/** Texte par langue. L'API envoie tantôt un objet, tantôt une simple chaîne. */
@Serializable(with = LTextSerializer::class)
data class LText(val default: String? = null, val fr: String? = null) {
    val text: String get() = fr ?: default ?: ""
}

object LTextSerializer : KSerializer<LText> {
    private val map = MapSerializer(String.serializer(), String.serializer())
    override val descriptor: SerialDescriptor = map.descriptor

    override fun serialize(encoder: Encoder, value: LText) = map.serialize(
        encoder,
        buildMap {
            value.default?.let { put("default", it) }
            value.fr?.let { put("fr", it) }
        },
    )

    override fun deserialize(decoder: Decoder): LText {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        return when (element) {
            is JsonNull -> LText()
            is JsonPrimitive -> LText(default = element.contentOrNull)
            is JsonObject -> LText(
                default = (element["default"] as? JsonPrimitive)?.contentOrNull,
                fr = (element["fr"] as? JsonPrimitive)?.contentOrNull,
            )
            else -> LText()
        }
    }
}

@Serializable
data class PeriodDto(val number: Int = 0, val periodType: String = "REG", val maxRegulationPeriods: Int = 3)

@Serializable
data class ClockDto(
    val timeRemaining: String = "",
    val secondsRemaining: Int = 0,
    val running: Boolean = false,
    val inIntermission: Boolean = false,
)

@Serializable
data class BroadcastDto(val network: String = "", val countryCode: String = "")

@Serializable
data class TeamDto(
    val id: Int = 0,
    val abbrev: String = "",
    val commonName: LText? = null,
    val name: LText? = null,
    val placeName: LText? = null,
    val logo: String? = null,
    val darkLogo: String? = null,
    val score: Int? = null,
    val sog: Int? = null,
    val record: String? = null,
)

@Serializable
data class SituationSideDto(
    val abbrev: String = "",
    val situationDescriptions: List<String> = emptyList(),
    val strength: Int = 0,
)

@Serializable
data class SituationDto(
    val homeTeam: SituationSideDto? = null,
    val awayTeam: SituationSideDto? = null,
    val timeRemaining: String? = null,
)

@Serializable
data class OutcomeDto(val lastPeriodType: String? = null)

@Serializable
data class SeriesStatusDto(
    val round: Int = 0,
    val gameNumberOfSeries: Int? = null,
    val neededToWin: Int = 4,
    val topSeedTeamAbbrev: String? = null,
    val topSeedWins: Int = 0,
    val bottomSeedWins: Int = 0,
)

/** Forme commune à tous les points d'accès qui décrivent un match. */
@Serializable
data class GameDto(
    val id: Long = 0,
    val season: Int = 0,
    val gameType: Int = 0,
    val gameDate: String = "",
    val startTimeUTC: String = "",
    val venue: LText? = null,
    val gameState: String = "",
    val gameScheduleState: String = "OK",
    val homeTeam: TeamDto = TeamDto(),
    val awayTeam: TeamDto = TeamDto(),
    val periodDescriptor: PeriodDto? = null,
    val clock: ClockDto? = null,
    val gameOutcome: OutcomeDto? = null,
    val tvBroadcasts: List<BroadcastDto> = emptyList(),
    val situation: SituationDto? = null,
    val seriesStatus: SeriesStatusDto? = null,
)

@Serializable
data class ClubScheduleDto(
    val previousSeason: Int? = null,
    val currentSeason: Int? = null,
    val games: List<GameDto> = emptyList(),
)

@Serializable
data class ScoreDto(
    val prevDate: String? = null,
    val currentDate: String = "",
    val nextDate: String? = null,
    val games: List<GameDto> = emptyList(),
)

@Serializable
data class PlayDetailsDto(
    val eventOwnerTeamId: Int? = null,
    val scoringPlayerId: Long? = null,
    val scoringPlayerTotal: Int? = null,
    val assist1PlayerId: Long? = null,
    val assist1PlayerTotal: Int? = null,
    val assist2PlayerId: Long? = null,
    val assist2PlayerTotal: Int? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val shootingPlayerId: Long? = null,
    val goalieInNetId: Long? = null,
    val blockingPlayerId: Long? = null,
    val hittingPlayerId: Long? = null,
    val hitteePlayerId: Long? = null,
    val winningPlayerId: Long? = null,
    val losingPlayerId: Long? = null,
    val playerId: Long? = null,
    val committedByPlayerId: Long? = null,
    val servedByPlayerId: Long? = null,
    val drawnByPlayerId: Long? = null,
    val descKey: String? = null,
    val typeCode: String? = null,
    val duration: Int? = null,
    val reason: String? = null,
    val secondaryReason: String? = null,
    val xCoord: Float? = null,
    val yCoord: Float? = null,
    val shotType: String? = null,
)

@Serializable
data class PlayDto(
    val eventId: Int = 0,
    val periodDescriptor: PeriodDto = PeriodDto(),
    val timeInPeriod: String = "",
    val situationCode: String? = null,
    val homeTeamDefendingSide: String? = null,
    val typeDescKey: String = "",
    val sortOrder: Int = 0,
    val details: PlayDetailsDto? = null,
)

@Serializable
data class RosterSpotDto(
    val teamId: Int = 0,
    val playerId: Long = 0,
    val firstName: LText = LText(),
    val lastName: LText = LText(),
    val sweaterNumber: Int? = null,
    val positionCode: String = "",
)

@Serializable
data class IcePlayerDto(
    val playerId: Long = 0,
    val name: LText = LText(),
    val sweaterNumber: Int? = null,
    val positionCode: String = "",
    val secondsRemaining: Int? = null,
)

@Serializable
data class IceSideDto(
    val forwards: List<IcePlayerDto> = emptyList(),
    val defensemen: List<IcePlayerDto> = emptyList(),
    val goalies: List<IcePlayerDto> = emptyList(),
    val penaltyBox: List<IcePlayerDto> = emptyList(),
)

@Serializable
data class IceSurfaceDto(val homeTeam: IceSideDto = IceSideDto(), val awayTeam: IceSideDto = IceSideDto())

@Serializable
data class FeedSummaryDto(val iceSurface: IceSurfaceDto? = null)

@Serializable
data class ShiftDto(
    val playerId: Long = 0,
    val teamAbbrev: String = "",
    val period: Int = 0,
    val startTime: String = "",
    val endTime: String = "",
    val typeCode: Int = 0,
)

@Serializable
data class ShiftChartDto(val data: List<ShiftDto> = emptyList())

@Serializable
data class PlayByPlayDto(
    val plays: List<PlayDto> = emptyList(),
    val rosterSpots: List<RosterSpotDto> = emptyList(),
    val summary: FeedSummaryDto? = null,
)

@Serializable
data class SkaterLineDto(
    val playerId: Long = 0,
    val sweaterNumber: Int? = null,
    val name: LText = LText(),
    val position: String = "",
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val pim: Int = 0,
    val hits: Int = 0,
    val sog: Int = 0,
    val blockedShots: Int = 0,
    val toi: String = "",
)

@Serializable
data class GoalieLineDto(
    val playerId: Long = 0,
    val sweaterNumber: Int? = null,
    val name: LText = LText(),
    val savePctg: Double? = null,
    val goalsAgainst: Int = 0,
    val shotsAgainst: Int = 0,
    val saves: Int = 0,
    val toi: String = "",
    val starter: Boolean = false,
    val decision: String? = null,
)

@Serializable
data class TeamBoxDto(
    val forwards: List<SkaterLineDto> = emptyList(),
    val defense: List<SkaterLineDto> = emptyList(),
    val goalies: List<GoalieLineDto> = emptyList(),
)

@Serializable
data class PlayerByGameDto(val homeTeam: TeamBoxDto = TeamBoxDto(), val awayTeam: TeamBoxDto = TeamBoxDto())

@Serializable
data class BoxscoreDto(val playerByGameStats: PlayerByGameDto = PlayerByGameDto())

@Serializable
data class TeamStatDto(
    val category: String = "",
    val awayValue: kotlinx.serialization.json.JsonPrimitive? = null,
    val homeValue: kotlinx.serialization.json.JsonPrimitive? = null,
)

@Serializable
data class OfficialDto(val fullName: LText = LText())

@Serializable
data class ScratchDto(val firstName: LText = LText(), val lastName: LText = LText())

@Serializable
data class RailTeamDto(val headCoach: LText? = null, val scratches: List<ScratchDto> = emptyList())

@Serializable
data class GameInfoDto(
    val referees: List<OfficialDto> = emptyList(),
    val linesmen: List<OfficialDto> = emptyList(),
    val homeTeam: RailTeamDto? = null,
    val awayTeam: RailTeamDto? = null,
)

@Serializable
data class RightRailDto(
    val seasonSeries: List<GameDto> = emptyList(),
    val gameInfo: GameInfoDto? = null,
    val teamGameStats: List<TeamStatDto> = emptyList(),
)

@Serializable
data class StarDto(
    val star: Int = 0,
    val playerId: Long = 0,
    val teamAbbrev: LText = LText(),
    val headshot: String? = null,
    val name: LText = LText(),
    val position: String = "",
    val goals: Int? = null,
    val assists: Int? = null,
    val savePctg: Double? = null,
)

@Serializable
data class LandingSummaryDto(val threeStars: List<StarDto> = emptyList())

@Serializable
data class LandingDto(val summary: LandingSummaryDto? = null)

@Serializable
data class StandingDto(
    val teamAbbrev: LText = LText(),
    val teamName: LText = LText(),
    val teamCommonName: LText = LText(),
    val placeName: LText = LText(),
    val teamLogo: String? = null,
    val teamLogoDark: String? = null,
    val conferenceAbbrev: String = "",
    val conferenceName: String = "",
    val divisionAbbrev: String = "",
    val divisionName: String = "",
    val divisionSequence: Int = 0,
    val conferenceSequence: Int = 0,
    val leagueSequence: Int = 0,
    val wildcardSequence: Int = 0,
    val gamesPlayed: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val otLosses: Int = 0,
    val points: Int = 0,
    val pointPctg: Double = 0.0,
    val regulationWins: Int = 0,
    val goalFor: Int = 0,
    val goalAgainst: Int = 0,
    val homeWins: Int = 0,
    val homeLosses: Int = 0,
    val homeOtLosses: Int = 0,
    val roadWins: Int = 0,
    val roadLosses: Int = 0,
    val roadOtLosses: Int = 0,
    val l10Wins: Int = 0,
    val l10Losses: Int = 0,
    val l10OtLosses: Int = 0,
    val streakCode: String = "",
    val streakCount: Int = 0,
    val clinchIndicator: String? = null,
    val seasonId: Int = 0,
    val date: String = "",
)

@Serializable
data class StandingsDto(val standings: List<StandingDto> = emptyList())

@Serializable
data class RosterPlayerDto(
    val id: Long = 0,
    val headshot: String? = null,
    val firstName: LText = LText(),
    val lastName: LText = LText(),
    val sweaterNumber: Int? = null,
    val positionCode: String = "",
    val shootsCatches: String? = null,
    val heightInCentimeters: Int? = null,
    val weightInKilograms: Int? = null,
    val birthDate: String? = null,
    val birthCity: LText? = null,
    val birthCountry: String? = null,
)

@Serializable
data class RosterDto(
    val forwards: List<RosterPlayerDto> = emptyList(),
    val defensemen: List<RosterPlayerDto> = emptyList(),
    val goalies: List<RosterPlayerDto> = emptyList(),
)

@Serializable
data class SkaterStatsDto(
    val playerId: Long = 0,
    val headshot: String? = null,
    val firstName: LText = LText(),
    val lastName: LText = LText(),
    val positionCode: String = "",
    val gamesPlayed: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val penaltyMinutes: Int = 0,
    val powerPlayGoals: Int = 0,
    val shots: Int = 0,
    val shootingPctg: Double = 0.0,
    val avgTimeOnIcePerGame: Double = 0.0,
)

@Serializable
data class GoalieStatsDto(
    val playerId: Long = 0,
    val headshot: String? = null,
    val firstName: LText = LText(),
    val lastName: LText = LText(),
    val gamesPlayed: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val overtimeLosses: Int = 0,
    val goalsAgainstAverage: Double = 0.0,
    val savePercentage: Double = 0.0,
    val shutouts: Int = 0,
)

@Serializable
data class ClubStatsDto(
    val season: String = "0",
    val gameType: Int = 2,
    val skaters: List<SkaterStatsDto> = emptyList(),
    val goalies: List<GoalieStatsDto> = emptyList(),
)

@Serializable
data class PlayerStatsDto(
    val gamesPlayed: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val pim: Int = 0,
    val shots: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val otLosses: Int = 0,
    val goalsAgainstAvg: Double? = null,
    val savePctg: Double? = null,
    val shutouts: Int = 0,
)

@Serializable
data class SeasonTotalDto(
    val season: Int = 0,
    val gameTypeId: Int = 0,
    val leagueAbbrev: String = "",
    val teamName: LText? = null,
    val teamCommonName: LText? = null,
    val sequence: Long = 0,
    val gamesPlayed: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val pim: Int = 0,
    val shots: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val otLosses: Int = 0,
    val goalsAgainstAvg: Double? = null,
    val savePctg: Double? = null,
    val shutouts: Int = 0,
)

@Serializable
data class DraftDto(
    val year: Int = 0,
    val teamAbbrev: String = "",
    val round: Int = 0,
    val overallPick: Int = 0,
)

@Serializable
data class FeaturedSeasonDto(val subSeason: PlayerStatsDto? = null)

@Serializable
data class FeaturedDto(val season: Int? = null, val regularSeason: FeaturedSeasonDto? = null)

@Serializable
data class CareerDto(val regularSeason: PlayerStatsDto? = null, val playoffs: PlayerStatsDto? = null)

@Serializable
data class PlayerDto(
    val playerId: Long = 0,
    val isActive: Boolean = false,
    val currentTeamAbbrev: String? = null,
    val fullTeamName: LText? = null,
    val firstName: LText = LText(),
    val lastName: LText = LText(),
    val sweaterNumber: Int? = null,
    val position: String = "",
    val headshot: String? = null,
    val heightInCentimeters: Int? = null,
    val weightInKilograms: Int? = null,
    val birthDate: String? = null,
    val birthCity: LText? = null,
    val birthCountry: String? = null,
    val shootsCatches: String? = null,
    val draftDetails: DraftDto? = null,
    val featuredStats: FeaturedDto? = null,
    val careerTotals: CareerDto? = null,
    val seasonTotals: List<SeasonTotalDto> = emptyList(),
)

@Serializable
data class LogEntryDto(
    val gameId: Long = 0,
    val homeRoadFlag: String = "",
    val gameDate: String = "",
    val opponentAbbrev: String = "",
    val goals: Int = 0,
    val assists: Int = 0,
    val points: Int = 0,
    val plusMinus: Int = 0,
    val shots: Int = 0,
    val toi: String = "",
    val decision: String? = null,
    val savePctg: Double? = null,
    val goalsAgainst: Int? = null,
    val shotsAgainst: Int? = null,
)

@Serializable
data class GameLogDto(
    val seasonId: Int = 0,
    val gameTypeId: Int = 2,
    val gameLog: List<LogEntryDto> = emptyList(),
)

@Serializable
data class SeriesDto(
    val seriesLetter: String = "",
    val playoffRound: Int = 0,
    val topSeedRankAbbrev: String? = null,
    val bottomSeedRankAbbrev: String? = null,
    val topSeedWins: Int = 0,
    val bottomSeedWins: Int = 0,
    val winningTeamId: Int? = null,
    val topSeedTeam: TeamDto? = null,
    val bottomSeedTeam: TeamDto? = null,
)

@Serializable
data class BracketDto(val series: List<SeriesDto> = emptyList())
