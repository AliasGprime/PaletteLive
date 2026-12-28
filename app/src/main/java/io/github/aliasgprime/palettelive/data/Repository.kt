package io.github.aliasgprime.palettelive.data

import io.github.aliasgprime.palettelive.data.nhl.NhlApi
import io.github.aliasgprime.palettelive.data.other.BetSource
import io.github.aliasgprime.palettelive.data.other.EspnApi
import io.github.aliasgprime.palettelive.data.other.InjurySource
import io.github.aliasgprime.palettelive.data.other.NewsFeeds
import io.github.aliasgprime.palettelive.data.other.TransactionSource
import io.github.aliasgprime.palettelive.data.store.AppDao
import io.github.aliasgprime.palettelive.live.SimulationRun
import io.github.aliasgprime.palettelive.model.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** Point d'accès unique aux données. Chaque ressource est indépendante et mise en cache. */
class Repository(
    private val nhl: NhlApi,
    private val news: NewsFeeds,
    private val injuries: InjurySource,
    private val transactions: TransactionSource,
    private val bets: BetSource,
    private val dao: AppDao,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** L'API de la LNH n'est jamais relue automatiquement plus d'une fois toutes les 20 secondes. */
    private val nhlPacer = Pacer(LIVE_INTERVAL, clock)

    private val resources = ConcurrentHashMap<String, Resource<*>>()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> resource(
        key: String,
        source: Source,
        serializer: KSerializer<T>,
        ttl: (T) -> Long,
        fetch: suspend () -> T,
    ): Resource<T> = resources.getOrPut(key) { 
        Resource(key, source, serializer, dao, clock, ttl, nhlPacer.takeIf { source == Source.NHL }, fetch = fetch)
    } as Resource<T>

    private fun <T : Any> nhl(key: String, s: KSerializer<T>, ttl: Long, fetch: suspend () -> T) =
        resource(key, Source.NHL, s, { ttl }, fetch)

    fun schedule(team: String = MY_TEAM): Resource<List<Game>> =
        resource("schedule/$team", Source.NHL, ListSerializer(Game.serializer()), { games ->
            val now = clock()
            val nearGame = games.any { now - it.startMillis in -HOUR..(5 * HOUR) && it.phase != GamePhase.FINAL }
            if (nearGame) 3.minutes.inWholeMilliseconds else 30.minutes.inWholeMilliseconds
        }) { nhl.schedule(team) }

    fun standings() = nhl("standings", Standings.serializer(), 30.minutes.inWholeMilliseconds) { nhl.standings() }

    fun scores(date: String?): Resource<DayScores> =
        resource("scores/${date ?: "now"}", Source.NHL, DayScores.serializer(), { day ->
            when {
                day.games.any { it.phase.isLive } -> 25.seconds.inWholeMilliseconds
                date != null && day.games.isNotEmpty() && day.games.all { it.phase == GamePhase.FINAL } -> 1.days.inWholeMilliseconds
                else -> 5.minutes.inWholeMilliseconds
            }
        }) { nhl.scores(date) }

    /** Un match terminé ne change plus : on ne le recharge pas. */
    private fun gameTtl(phase: GamePhase?) = when {
        phase == GamePhase.FINAL -> Long.MAX_VALUE
        phase != null && phase.isLive -> 2.minutes.inWholeMilliseconds
        else -> 10.minutes.inWholeMilliseconds
    }

    /** Le fil, lui, porte le score en direct : c'est lui qu'on relit le plus souvent. */
    private fun feedTtl(game: Game): Long = when (game.phase) {
        GamePhase.LIVE -> LIVE_INTERVAL
        GamePhase.INTERMISSION -> if ((game.clock?.seconds ?: 0) > 90) 60.seconds.inWholeMilliseconds else LIVE_INTERVAL
        GamePhase.PREGAME -> 30.seconds.inWholeMilliseconds
        GamePhase.UPCOMING -> if (game.startMillis - clock() < 15 * 60_000) 60.seconds.inWholeMilliseconds else gameTtl(game.phase)
        else -> gameTtl(game.phase)
    }

    private val _simulation = MutableStateFlow<SimulationRun?>(null)

    /** Match simulé en cours, s'il y en a un. Il ne touche ni le réseau ni la base de données. */
    val simulation: StateFlow<SimulationRun?> = _simulation

    /** Dernière simulation, gardée après la fin pour que son écran reste lisible. */
    @Volatile
    private var lastRun: SimulationRun? = null
    private var simulatedFeed: Resource<GameFeed>? = null

    /** Avec `run`, n'arrête que cette simulation : une autre a pu commencer entre-temps. */
    fun endSimulation(run: SimulationRun? = _simulation.value) {
        if (run != null && _simulation.compareAndSet(run, null)) run.stop(clock())
    }

    fun simulate(run: SimulationRun) {
        lastRun = run
        simulatedFeed = Resource(
            "simulation", Source.NHL, GameFeed.serializer(), dao, clock,
            ttl = { if (it.game.phase == GamePhase.FINAL) Long.MAX_VALUE else 1_000 }, persist = false,
        ) { run.feed(clock()) }
        _simulation.value = run
    }

    /** Un numéro négatif désigne le match simulé. */
    fun feed(gameId: Long): Resource<GameFeed> = if (gameId < 0) {
        simulatedFeed?.takeIf { lastRun?.gameId == gameId } ?: Resource(
            "simulation", Source.NHL, GameFeed.serializer(), dao, clock, { 0 }, persist = false,
        ) { throw java.io.FileNotFoundException("Simulation terminée") }
    } else {
        realFeed(gameId)
    }

    private fun realFeed(gameId: Long) =
        // « feed4 » : les fils enregistrés avant la version 1.9 n'ont pas la formation des équipes.
        resource("feed4/$gameId", Source.NHL, GameFeed.serializer(), { feedTtl(it.game) }) { nhl.feed(gameId) }

    /** Présences d'un match terminé. */
    fun shifts(gameId: Long) =
        resource("shifts/$gameId", Source.NHL, ListSerializer(Shift.serializer()), {
            if (it.isEmpty()) 10.minutes.inWholeMilliseconds else Long.MAX_VALUE
        }) { nhl.shifts(gameId) }

    fun box(gameId: Long) =
        resource("box/$gameId", Source.NHL, GameBox.serializer(), { gameTtl(it.phase) }) { nhl.box(gameId) }

    fun rail(gameId: Long) =
        resource("rail/$gameId", Source.NHL, GameRail.serializer(), { gameTtl(it.phase) }) { nhl.rail(gameId) }

    fun summary(gameId: Long) =
        resource("summary/$gameId", Source.NHL, GameSummary.serializer(), {
            // Les étoiles sont parfois publiées quelques minutes après la fin.
            if (it.game.phase == GamePhase.FINAL && it.stars.isEmpty()) 5.minutes.inWholeMilliseconds else gameTtl(it.game.phase)
        }) { nhl.summary(gameId) }

    fun roster(team: String = MY_TEAM) =
        nhl("roster/$team", ListSerializer(RosterPlayer.serializer()), 6.hours.inWholeMilliseconds) { nhl.roster(team) }

    fun prospects(team: String = MY_TEAM) =
        nhl("prospects/$team", ListSerializer(RosterPlayer.serializer()), 1.days.inWholeMilliseconds) { nhl.prospects(team) }

    fun clubStats(team: String = MY_TEAM) =
        nhl("stats/$team", ClubStats.serializer(), 1.hours.inWholeMilliseconds) { nhl.clubStats(team) }

    fun player(id: Long) = nhl("player/$id", Player.serializer(), 3.hours.inWholeMilliseconds) { nhl.player(id) }

    fun gameLog(id: Long) = nhl("log/$id", GameLog.serializer(), 3.hours.inWholeMilliseconds) { nhl.gameLog(id) }

    fun bracket(year: Int) =
        nhl("bracket/$year", Bracket.serializer(), 1.hours.inWholeMilliseconds) { nhl.bracket(year) }

    /** Paris sur un match : relus toutes les 30 secondes en direct, seulement si la section est à l'écran. */
    fun bets(game: Game): Resource<GameBets> {
        val over = game.phase == GamePhase.FINAL
        return resource(if (over) "bets-final/${game.id}" else "bets/${game.id}", Source.BETS, GameBets.serializer(), {
            val last = it.points.lastOrNull()?.away
            when {
                !it.found -> if (over) 1.days.inWholeMilliseconds else 5.minutes.inWholeMilliseconds
                !over -> 30.seconds.inWholeMilliseconds
                last != null && (last <= 0.01f || last >= 0.99f) -> Long.MAX_VALUE
                else -> 10.minutes.inWholeMilliseconds
            }
        }) { bets.bets(game) }
    }

    fun news() = resource("news", Source.NEWS, ListSerializer(NewsItem.serializer()), { 20.minutes.inWholeMilliseconds }) {
        news.latest(roster().cached().orEmpty().map { it.name })
    }

    fun injuries() = resource("injuries", Source.INJURIES, ListSerializer(Injury.serializer()), { 3.hours.inWholeMilliseconds }) {
        injuries.injuries(EspnApi.CANADIENS)
    }

    fun transactions() =
        resource("transactions", Source.TRANSACTIONS, ListSerializer(Transaction.serializer()), { 6.hours.inWholeMilliseconds }) {
            transactions.transactions(EspnApi.CANADIENS)
        }

    suspend fun sourceStatuses() = dao.sourceStatuses()

    /** Retire les documents d'une ancienne saison. */
    suspend fun prune() {
        dao.deleteDocumentsOlderThan(clock() - 200.days.inWholeMilliseconds)
        dao.deleteTrackedGamesOlderThan(clock() - 30.days.inWholeMilliseconds)
    }

    private companion object {
        const val HOUR = 3_600_000L
        const val LIVE_INTERVAL = 20_000L
    }
}
