package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*
import kotlinx.serialization.Serializable

/** But déjà vu par le suivi. `key` reste stable pendant tout le match. */
@Serializable
data class KnownGoal(
    val key: String,
    val goal: Goal,
    val cancelled: Boolean = false,
    /** Nombre de relevés consécutifs sans ce but. */
    val missing: Int = 0,
)

/** Mémoire du suivi d'un match, enregistrée après chaque relevé. */
@Serializable
data class TrackState(
    val gameId: Long,
    val started: Boolean = false,
    val goals: List<KnownGoal> = emptyList(),
    /** Résultat annoncé, sous la forme « visiteur-local-période ». */
    val finalSignature: String? = null,
)

enum class CancelReason { OFFSIDE, GOALIE_INTERFERENCE, OTHER }

sealed interface AlertAction {
    data class Started(val game: Game) : AlertAction
    data class GoalScored(val key: String, val goal: Goal, val game: Game) : AlertAction
    /** But annulé, puis finalement accordé. */
    data class GoalReinstated(val key: String, val goal: Goal, val game: Game) : AlertAction
    /** Marqueur, passeurs ou score corrigés : la notification est remplacée en silence. */
    data class GoalCorrected(val key: String, val goal: Goal, val game: Game) : AlertAction
    data class GoalCancelled(val key: String, val goal: Goal, val game: Game, val reason: CancelReason) : AlertAction
    data class Final(val game: Game, val corrected: Boolean) : AlertAction
}

/**
 * Compare un relevé au dernier état connu et décide quoi annoncer. Fonction pure : rejouer le même
 * relevé ne produit aucune nouvelle alerte, même après un redémarrage de l'application.
 */
object AlertEngine {

    fun step(previous: TrackState?, feed: GameFeed): Pair<TrackState, List<AlertAction>> {
        val game = feed.game
        // Sans état préalable en plein match, on part des buts existants plutôt que de tous les annoncer.
        if (previous == null && (game.phase.isLive || game.phase == GamePhase.FINAL)) {
            val baseline = TrackState(
                gameId = game.id,
                started = true,
                goals = feed.goals.map { KnownGoal(keyOf(it), it) },
                finalSignature = if (game.phase == GamePhase.FINAL) signature(game) else null,
            )
            return baseline to emptyList()
        }

        var state = previous ?: TrackState(game.id)
        val actions = mutableListOf<AlertAction>()

        val underway = game.phase.isLive || game.phase == GamePhase.FINAL
        if (!state.started && underway) {
            if (game.phase.isLive) actions += AlertAction.Started(game)
            state = state.copy(started = true)
        }
        if (underway) state = state.copy(goals = reconcile(state.goals, feed, actions))

        if (game.phase == GamePhase.FINAL) {
            val signature = signature(game)
            if (state.finalSignature != signature) {
                actions += AlertAction.Final(game, corrected = state.finalSignature != null)
                state = state.copy(finalSignature = signature)
            }
        }
        return state to actions
    }

    private fun reconcile(known: List<KnownGoal>, feed: GameFeed, actions: MutableList<AlertAction>): List<KnownGoal> {
        val game = feed.game
        val result = known.toMutableList()
        val matched = mutableSetOf<Int>()

        // D'abord les numéros d'événement identiques, puis les buts renumérotés ou dont l'heure a bougé.
        val pairs = mutableMapOf<Goal, Int>()
        for (goal in feed.goals) {
            known.indices.firstOrNull { it !in matched && known[it].goal.eventId == goal.eventId }
                ?.let { pairs[goal] = it; matched += it }
        }
        for (goal in feed.goals) {
            if (goal in pairs) continue
            known.indices.firstOrNull { it !in matched && looksLikeSameGoal(known[it].goal, goal) }
                ?.let { pairs[goal] = it; matched += it }
        }

        for (goal in feed.goals) {
            val index = pairs[goal]
            if (index == null) {
                if (!isOfficial(goal, feed)) continue
                val entry = KnownGoal(uniqueKey(goal, result), goal)
                result += entry
                matched += result.lastIndex
                actions += AlertAction.GoalScored(entry.key, goal, game)
                continue
            }
            val old = result[index]
            result[index] = old.copy(goal = goal, cancelled = false, missing = 0)
            when {
                old.cancelled -> actions += AlertAction.GoalReinstated(old.key, goal, game)
                announced(old.goal) != announced(goal) -> actions += AlertAction.GoalCorrected(old.key, goal, game)
            }
        }

        // Le score officiel confirme tout de suite une annulation. Sinon, on attend un second relevé,
        // au cas où une réponse serait incomplète.
        for (i in result.indices) {
            val entry = result[i]
            if (i in matched || entry.cancelled) continue
            val missing = entry.missing + 1
            val official = game.side(entry.goal.team)?.score
            val listed = feed.goals.count { it.team == entry.goal.team }
            val confirmed = official != null && game.period?.type != PeriodType.SO && official <= listed
            if (confirmed || missing >= 2) {
                result[i] = entry.copy(cancelled = true, missing = missing)
                actions += AlertAction.GoalCancelled(entry.key, entry.goal, game, reason(entry.goal, feed))
            } else {
                result[i] = entry.copy(missing = missing)
            }
        }
        return result
    }

    /**
     * L'API publie parfois une ébauche de but, sans marqueur et avant de changer le score, puis la
     * retire au relevé suivant. On attend que le score ou le marqueur la confirme.
     */
    private fun isOfficial(goal: Goal, feed: GameFeed): Boolean {
        if (goal.scorer != null) return true
        val official = feed.game.side(goal.team)?.score ?: return false
        return official >= feed.goals.count { it.team == goal.team }
    }

    /** Même équipe, même période, à quelques secondes près. */
    private fun looksLikeSameGoal(a: Goal, b: Goal): Boolean =
        a.team == b.team && a.period.number == b.period.number &&
            kotlin.math.abs(seconds(a.time) - seconds(b.time)) <= SAME_GOAL_SECONDS

    private fun reason(goal: Goal, feed: GameFeed): CancelReason {
        val challenge = feed.challenges.filter {
            it.period.number == goal.period.number && seconds(it.time) >= seconds(goal.time) - 2 &&
                seconds(it.time) - seconds(goal.time) <= 60
        }.minByOrNull { kotlin.math.abs(seconds(it.time) - seconds(goal.time)) }
        val text = challenge?.reason.orEmpty()
        return when {
            "off-side" in text || "offside" in text -> CancelReason.OFFSIDE
            "interference" in text -> CancelReason.GOALIE_INTERFERENCE
            else -> CancelReason.OTHER
        }
    }

    private fun announced(g: Goal) = listOf(g.team, g.scorer, g.assists.map { it.name }, g.homeScore, g.awayScore)

    private fun keyOf(goal: Goal) = goal.eventId.toString()

    private fun uniqueKey(goal: Goal, known: List<KnownGoal>): String {
        val base = keyOf(goal)
        return if (known.none { it.key == base }) base else "$base-${known.size}"
    }

    private fun signature(game: Game) = "${game.away.score}-${game.home.score}-${game.endedIn}"

    fun seconds(time: String): Int {
        val parts = time.split(':')
        return (parts.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (parts.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    private const val SAME_GOAL_SECONDS = 15
}
