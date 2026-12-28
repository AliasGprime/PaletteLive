package io.github.aliasgprime.palettelive.data.nhl

import io.github.aliasgprime.palettelive.logic.AlertEngine
import io.github.aliasgprime.palettelive.logic.inIceOrder
import io.github.aliasgprime.palettelive.logic.withMissingBox
import io.github.aliasgprime.palettelive.model.*
import java.time.Instant
import java.util.Locale

/** Convertit les réponses de la LNH en modèles de l'application. Fonctions pures. */
object NhlMapper {

    fun phase(state: String, schedule: String, clock: ClockDto?): GamePhase = when {
        schedule == "PPD" -> GamePhase.POSTPONED
        schedule == "CNCL" -> GamePhase.CANCELLED
        schedule == "SUSP" -> GamePhase.SUSPENDED
        state == "OVER" || state == "FINAL" || state == "OFF" -> GamePhase.FINAL
        state == "LIVE" || state == "CRIT" ->
            if (clock?.inIntermission == true) GamePhase.INTERMISSION else GamePhase.LIVE
        state == "PRE" -> GamePhase.PREGAME
        else -> GamePhase.UPCOMING
    }

    fun periodType(raw: String?): PeriodType = when (raw) {
        "OT" -> PeriodType.OT
        "SO" -> PeriodType.SO
        else -> PeriodType.REG
    }

    private fun PeriodDto.toModel() = Period(number, periodType(periodType), maxRegulationPeriods)

    fun team(dto: TeamDto) = Team(
        id = dto.id,
        abbrev = dto.abbrev,
        name = (dto.commonName ?: dto.name)?.text?.ifBlank { null } ?: dto.abbrev,
        place = dto.placeName?.text.orEmpty(),
        logo = dto.logo,
        darkLogo = dto.darkLogo,
    )

    private fun side(dto: TeamDto) = Side(team(dto), dto.score, dto.sog, dto.record)

    fun parseInstant(raw: String): Long = runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(0L)

    fun game(dto: GameDto): Game {
        val phase = phase(dto.gameState, dto.gameScheduleState, dto.clock)
        // Avant un match, l'API peut envoyer 0-0 : ce n'est pas encore un score.
        val played = phase.isLive || phase == GamePhase.FINAL || phase == GamePhase.SUSPENDED
        val home = side(dto.homeTeam).let { if (played) it else it.copy(score = null, shots = null) }
        val away = side(dto.awayTeam).let { if (played) it else it.copy(score = null, shots = null) }
        return Game(
            id = dto.id,
            season = dto.season,
            type = GameType.of(dto.gameType),
            date = dto.gameDate,
            startMillis = parseInstant(dto.startTimeUTC),
            timeTbd = dto.gameScheduleState == "TBD",
            venue = dto.venue?.text?.ifBlank { null },
            phase = phase,
            home = home,
            away = away,
            period = dto.periodDescriptor?.takeIf { it.number > 0 }?.toModel(),
            clock = dto.clock?.let { Clock(it.timeRemaining, it.secondsRemaining, it.running) },
            endedIn = if (phase == GamePhase.FINAL) {
                periodType(dto.gameOutcome?.lastPeriodType ?: dto.periodDescriptor?.periodType)
            } else {
                null
            },
            broadcasts = dto.tvBroadcasts.filter { it.network.isNotBlank() }
                .map { Broadcast(it.network, it.countryCode) }.distinct(),
            powerPlay = dto.situation?.let { powerPlay(it) },
            series = dto.seriesStatus?.let { s ->
                val homeIsTop = s.topSeedTeamAbbrev == dto.homeTeam.abbrev
                SeriesStatus(
                    round = s.round,
                    homeWins = if (homeIsTop) s.topSeedWins else s.bottomSeedWins,
                    awayWins = if (homeIsTop) s.bottomSeedWins else s.topSeedWins,
                    gameNumber = s.gameNumberOfSeries,
                    needed = s.neededToWin,
                )
            },
        )
    }

    private fun powerPlay(s: SituationDto): PowerPlay? {
        val home = s.homeTeam ?: return null
        val away = s.awayTeam ?: return null
        return when {
            "PP" in home.situationDescriptions -> PowerPlay(home.abbrev, home.strength, away.strength, s.timeRemaining)
            "PP" in away.situationDescriptions -> PowerPlay(away.abbrev, away.strength, home.strength, s.timeRemaining)
            else -> null
        }
    }

    fun schedule(dto: ClubScheduleDto): List<Game> = dto.games.map(::game).sortedBy { it.startMillis }

    /**
     * Force numérique lors d'un but. `code` : gardien visiteur, patineurs visiteurs, patineurs
     * locaux, gardien local. Un sixième patineur qui remplace un gardien ne compte pas.
     */
    fun strength(code: String?, scoringTeamIsHome: Boolean): Pair<Strength, Boolean> {
        if (code == null || code.length != 4 || code.any { !it.isDigit() }) return Strength.EVEN to false
        val (awayGoalie, awaySkaters, homeSkaters, homeGoalie) = code.map { it.digitToInt() }
        val emptyNet = if (scoringTeamIsHome) awayGoalie == 0 else homeGoalie == 0
        if (awaySkaters + homeSkaters <= 2) return Strength.PENALTY_SHOT to false
        val away = awaySkaters - if (awayGoalie == 0) 1 else 0
        val home = homeSkaters - if (homeGoalie == 0) 1 else 0
        val diff = if (scoringTeamIsHome) home - away else away - home
        val strength = when {
            diff > 0 -> Strength.POWER_PLAY
            diff < 0 -> Strength.SHORT_HANDED
            else -> Strength.EVEN
        }
        return strength to emptyNet
    }

    fun feed(gameDto: GameDto, pbp: PlayByPlayDto): GameFeed {
        val game = game(gameDto)
        val names = pbp.rosterSpots.associate { it.playerId to shortName(it.firstName.text, it.lastName.text) }
        val homeId = gameDto.homeTeam.id
        fun abbrevOf(teamId: Int?) = when (teamId) {
            null -> null
            homeId -> gameDto.homeTeam.abbrev
            else -> gameDto.awayTeam.abbrev
        }
        fun name(id: Long?) = id?.let { names[it] }

        val plays = pbp.plays.sortedBy { it.sortOrder }
        val goals = mutableListOf<Goal>()
        val penalties = mutableListOf<Penalty>()
        val shootout = mutableListOf<ShootoutAttempt>()
        val events = mutableListOf<PlayEvent>()
        val challenges = mutableListOf<Challenge>()
        val shots = linkedMapOf<Period, IntArray>()
        val periodGoals = linkedMapOf<Period, IntArray>()

        for (play in plays) {
            val period = play.periodDescriptor.toModel()
            val d = play.details ?: PlayDetailsDto()
            val team = abbrevOf(d.eventOwnerTeamId)
            val isHome = d.eventOwnerTeamId == homeId
            val inShootout = period.type == PeriodType.SO
            if (!inShootout) {
                shots.getOrPut(period) { IntArray(2) }
                periodGoals.getOrPut(period) { IntArray(2) }
            }
            when (play.typeDescKey) {
                "goal" -> if (inShootout) {
                    shootout += ShootoutAttempt(team.orEmpty(), name(d.scoringPlayerId), true)
                } else {
                    val (strength, emptyNet) = strength(play.situationCode, isHome)
                    goals += Goal(
                        eventId = play.eventId,
                        period = period,
                        time = play.timeInPeriod,
                        team = team.orEmpty(),
                        scorerId = d.scoringPlayerId,
                        scorer = name(d.scoringPlayerId),
                        scorerTotal = d.scoringPlayerTotal,
                        assists = listOfNotNull(
                            d.assist1PlayerId?.let { id -> name(id)?.let { Assist(id, it, d.assist1PlayerTotal) } },
                            d.assist2PlayerId?.let { id -> name(id)?.let { Assist(id, it, d.assist2PlayerTotal) } },
                        ),
                        homeScore = d.homeScore ?: 0,
                        awayScore = d.awayScore ?: 0,
                        strength = strength,
                        emptyNet = emptyNet,
                    )
                    shots.getValue(period)[if (isHome) 0 else 1]++
                    periodGoals.getValue(period)[if (isHome) 0 else 1]++
                }
                "shot-on-goal", "missed-shot", "failed-shot-attempt" -> if (inShootout) {
                    shootout += ShootoutAttempt(team.orEmpty(), name(d.shootingPlayerId), false)
                } else if (play.typeDescKey == "shot-on-goal") {
                    shots.getValue(period)[if (isHome) 0 else 1]++
                }
                "penalty" -> penalties += Penalty(
                    eventId = play.eventId,
                    period = period,
                    time = play.timeInPeriod,
                    team = team.orEmpty(),
                    player = name(d.committedByPlayerId ?: d.servedByPlayerId),
                    drawnBy = name(d.drawnByPlayerId),
                    minutes = d.duration ?: 0,
                    descKey = d.descKey.orEmpty(),
                    typeCode = d.typeCode.orEmpty(),
                    boxId = d.servedByPlayerId ?: d.committedByPlayerId,
                )
                "stoppage" -> listOfNotNull(d.reason, d.secondaryReason)
                    .firstOrNull { it.startsWith("chlg") || it.startsWith("video-review") }
                    ?.let { challenges += Challenge(period, play.timeInPeriod, it) }
            }
            events += PlayEvent(
                eventId = play.eventId,
                period = period,
                time = play.timeInPeriod,
                kind = play.typeDescKey,
                team = team,
                player = name(
                    d.scoringPlayerId ?: d.shootingPlayerId ?: d.hittingPlayerId ?: d.winningPlayerId
                        ?: d.committedByPlayerId ?: d.playerId,
                ),
                otherPlayer = name(d.blockingPlayerId ?: d.hitteePlayerId ?: d.losingPlayerId ?: d.drawnByPlayerId),
                reason = d.descKey ?: d.reason,
                spot = if (inShootout) null else spot(play.homeTeamDefendingSide, d.xCoord, d.yCoord),
                shotType = d.shotType,
                goalie = name(d.goalieInNetId),
                situation = play.situationCode,
            )
        }
        val feed = GameFeed(
            game = game,
            goals = goals,
            penalties = penalties,
            shootout = shootout,
            goalsByPeriod = periodGoals.map { (p, c) -> PeriodCount(p, c[0], c[1]) },
            shotsByPeriod = shots.map { (p, c) -> PeriodCount(p, c[0], c[1]) },
            events = events,
            challenges = challenges,
            roster = pbp.rosterSpots.map { IcePlayer(it.playerId, names.getValue(it.playerId), it.sweaterNumber, it.positionCode) },
        )
        return feed.copy(onIce = onIce(game, pbp.summary?.iceSurface)?.withMissingBox(feed))
    }

    private fun onIce(game: Game, dto: IceSurfaceDto?): OnIce? {
        if (dto == null || game.phase != GamePhase.LIVE || game.period?.type == PeriodType.SO) return null
        fun player(p: IcePlayerDto) = IcePlayer(p.playerId, p.name.text, p.sweaterNumber, p.positionCode, p.secondsRemaining)
        fun side(s: IceSideDto) = IceSide(
            skaters = (s.forwards + s.defensemen).map(::player).inIceOrder(),
            goalie = s.goalies.firstOrNull()?.let(::player),
            box = s.penaltyBox.map(::player),
        )
        return OnIce(side(dto.homeTeam), side(dto.awayTeam)).takeIf { it.home.skaters.isNotEmpty() && it.away.skaters.isNotEmpty() }
    }

    /** Le relevé mêle aux présences des repères pour les buts; seul le code 517 désigne une présence. */
    fun shifts(dto: ShiftChartDto): List<Shift> = dto.data.filter { it.typeCode == 517 && ':' in it.startTime && ':' in it.endTime }
        .map { Shift(it.playerId, it.teamAbbrev, it.period, AlertEngine.seconds(it.startTime), AlertEngine.seconds(it.endTime)) }

    private fun spot(homeSide: String?, x: Float?, y: Float?): Spot? = when {
        x == null || y == null -> null
        homeSide == "right" -> Spot(x, y)
        homeSide == "left" -> Spot(-x, -y)
        else -> null
    }

    fun shortName(first: String, last: String): String =
        if (first.isBlank()) last else "${first.first()}. $last"

    fun box(game: GameDto, dto: BoxscoreDto): GameBox {
        fun map(t: TeamBoxDto) = TeamBox(
            skaters = (t.forwards + t.defense).map {
                SkaterLine(
                    it.playerId, it.name.text, it.sweaterNumber, it.position, it.goals, it.assists, it.points,
                    it.plusMinus, it.sog, it.hits, it.blockedShots, it.pim, it.toi,
                )
            },
            goalies = t.goalies.map {
                GoalieLine(
                    it.playerId, it.name.text, it.sweaterNumber, it.saves, it.shotsAgainst, it.goalsAgainst,
                    it.savePctg, it.toi, it.decision, it.starter,
                )
            },
        )
        return GameBox(
            phase(game.gameState, game.gameScheduleState, game.clock),
            map(dto.playerByGameStats.homeTeam),
            map(dto.playerByGameStats.awayTeam),
        )
    }

    fun rail(dto: RightRailDto, gameId: Long) = GameRail(
        phase = dto.seasonSeries.firstOrNull { it.id == gameId }
            ?.let { phase(it.gameState, it.gameScheduleState, it.clock) },
        stats = dto.teamGameStats.mapNotNull {
            val home = it.homeValue?.content ?: return@mapNotNull null
            val away = it.awayValue?.content ?: return@mapNotNull null
            // En direct, l'API donne parfois un compte impossible, comme « 0/-1 ». On attend la valeur corrigée.
            if ("-" in home || "-" in away) return@mapNotNull null
            TeamStat(it.category, home, away)
        },
        seasonSeries = dto.seasonSeries.map(::game),
        referees = dto.gameInfo?.referees.orEmpty().map { it.fullName.text },
        linesmen = dto.gameInfo?.linesmen.orEmpty().map { it.fullName.text },
        homeCoach = dto.gameInfo?.homeTeam?.headCoach?.text,
        awayCoach = dto.gameInfo?.awayTeam?.headCoach?.text,
        homeScratches = dto.gameInfo?.homeTeam?.scratches.orEmpty().map { shortName(it.firstName.text, it.lastName.text) },
        awayScratches = dto.gameInfo?.awayTeam?.scratches.orEmpty().map { shortName(it.firstName.text, it.lastName.text) },
    )

    fun summary(game: GameDto, landing: LandingDto) = GameSummary(
        game = game(game),
        stars = landing.summary?.threeStars.orEmpty().map {
            Star(
                it.star, it.playerId, it.name.text, it.teamAbbrev.text, it.position, it.goals, it.assists,
                it.savePctg, it.headshot,
            )
        },
    )

    fun standings(dto: StandingsDto): Standings = Standings(
        date = dto.standings.firstOrNull()?.date.orEmpty(),
        season = dto.standings.firstOrNull()?.seasonId ?: 0,
        rows = dto.standings.map {
            StandingRow(
                team = Team(
                    abbrev = it.teamAbbrev.text,
                    name = it.teamCommonName.text,
                    place = it.placeName.text,
                    logo = it.teamLogo,
                    darkLogo = it.teamLogoDark,
                ),
                fullName = it.teamName.text,
                conference = it.conferenceAbbrev,
                conferenceName = it.conferenceName,
                division = it.divisionAbbrev,
                divisionName = it.divisionName,
                divisionRank = it.divisionSequence,
                conferenceRank = it.conferenceSequence,
                leagueRank = it.leagueSequence,
                wildcardRank = it.wildcardSequence,
                games = it.gamesPlayed,
                wins = it.wins,
                losses = it.losses,
                otLosses = it.otLosses,
                points = it.points,
                pointPct = it.pointPctg,
                regulationWins = it.regulationWins,
                goalsFor = it.goalFor,
                goalsAgainst = it.goalAgainst,
                homeRecord = "${it.homeWins}-${it.homeLosses}-${it.homeOtLosses}",
                roadRecord = "${it.roadWins}-${it.roadLosses}-${it.roadOtLosses}",
                last10 = "${it.l10Wins}-${it.l10Losses}-${it.l10OtLosses}",
                streakCode = it.streakCode,
                streakCount = it.streakCount,
                clinch = it.clinchIndicator,
            )
        },
    )

    private fun birthPlace(city: LText?, country: String?): String? {
        val parts = listOfNotNull(city?.text?.ifBlank { null }, country?.let(::countryName))
        return parts.joinToString(", ").ifBlank { null }
    }

    private val iso3 by lazy {
        Locale.getISOCountries().associateBy { runCatching { Locale.Builder().setRegion(it).build().isO3Country }.getOrDefault(it) }
    }

    private fun countryName(code: String): String {
        val iso2 = iso3[code] ?: return code
        return Locale.Builder().setRegion(iso2).build().getDisplayCountry(Locale.CANADA_FRENCH)
    }

    private fun rosterPlayer(it: RosterPlayerDto) = RosterPlayer(
        id = it.id,
        name = "${it.firstName.text} ${it.lastName.text}".trim(),
        number = it.sweaterNumber,
        position = it.positionCode,
        shoots = it.shootsCatches,
        heightCm = it.heightInCentimeters,
        weightKg = it.weightInKilograms,
        birthDate = it.birthDate,
        birthPlace = birthPlace(it.birthCity, it.birthCountry),
        headshot = it.headshot,
    )

    fun roster(dto: RosterDto): List<RosterPlayer> =
        (dto.forwards + dto.defensemen + dto.goalies).map(::rosterPlayer)

    fun clubStats(dto: ClubStatsDto) = ClubStats(
        season = dto.season.toIntOrNull() ?: 0,
        type = GameType.of(dto.gameType),
        skaters = dto.skaters.map {
            SkaterStats(
                it.playerId, "${it.firstName.text} ${it.lastName.text}", it.positionCode, it.headshot, it.gamesPlayed,
                it.goals, it.assists, it.points, it.plusMinus, it.penaltyMinutes, it.powerPlayGoals, it.shots,
                it.shootingPctg, it.avgTimeOnIcePerGame.toInt(),
            )
        },
        goalies = dto.goalies.map {
            GoalieStats(
                it.playerId, "${it.firstName.text} ${it.lastName.text}", it.headshot, it.gamesPlayed, it.wins,
                it.losses, it.overtimeLosses, it.goalsAgainstAverage, it.savePercentage, it.shutouts,
            )
        },
    )

    private fun line(s: PlayerStatsDto) = StatLine(
        s.gamesPlayed, s.goals, s.assists, s.points, s.plusMinus, s.pim, s.shots, s.wins, s.losses, s.otLosses,
        s.goalsAgainstAvg, s.savePctg, s.shutouts,
    )

    fun player(dto: PlayerDto) = Player(
        id = dto.playerId,
        name = "${dto.firstName.text} ${dto.lastName.text}".trim(),
        number = dto.sweaterNumber,
        position = dto.position,
        team = dto.currentTeamAbbrev,
        teamName = dto.fullTeamName?.text,
        headshot = dto.headshot,
        birthDate = dto.birthDate,
        birthPlace = birthPlace(dto.birthCity, dto.birthCountry),
        heightCm = dto.heightInCentimeters,
        weightKg = dto.weightInKilograms,
        shoots = dto.shootsCatches,
        draft = dto.draftDetails?.takeIf { it.year > 0 }?.let { Draft(it.year, it.round, it.overallPick, it.teamAbbrev) },
        season = dto.featuredStats?.season,
        seasonStats = dto.featuredStats?.regularSeason?.subSeason?.let(::line),
        career = dto.careerTotals?.regularSeason?.let(::line),
        careerPlayoffs = dto.careerTotals?.playoffs?.let(::line),
        seasons = dto.seasonTotals
            .filter { it.leagueAbbrev == "NHL" && it.gameTypeId == GameType.REGULAR.code }
            .sortedWith(compareByDescending<SeasonTotalDto> { it.season }.thenByDescending { it.sequence })
            .map {
                SeasonLine(
                    it.season,
                    (it.teamCommonName ?: it.teamName)?.text.orEmpty(),
                    StatLine(
                        it.gamesPlayed, it.goals, it.assists, it.points, it.plusMinus, it.pim, it.shots, it.wins,
                        it.losses, it.otLosses, it.goalsAgainstAvg, it.savePctg, it.shutouts,
                    ),
                )
            },
        active = dto.isActive,
    )

    fun gameLog(dto: GameLogDto) = GameLog(
        season = dto.seasonId,
        type = GameType.of(dto.gameTypeId),
        entries = dto.gameLog.map {
            LogEntry(
                it.gameId, it.gameDate, it.opponentAbbrev, it.homeRoadFlag == "H", it.goals, it.assists, it.points,
                it.plusMinus, it.shots, it.toi, it.decision, it.savePctg, it.goalsAgainst, it.shotsAgainst,
            )
        }.sortedByDescending { it.date },
    )

    fun bracket(year: Int, dto: BracketDto) = Bracket(
        year,
        dto.series.map {
            BracketSeries(
                letter = it.seriesLetter,
                round = it.playoffRound,
                top = it.topSeedTeam?.takeIf { t -> t.abbrev.isNotBlank() }?.let(::team),
                bottom = it.bottomSeedTeam?.takeIf { t -> t.abbrev.isNotBlank() }?.let(::team),
                topSeed = it.topSeedRankAbbrev,
                bottomSeed = it.bottomSeedRankAbbrev,
                topWins = it.topSeedWins,
                bottomWins = it.bottomSeedWins,
                winnerId = it.winningTeamId,
            )
        },
    )
}
