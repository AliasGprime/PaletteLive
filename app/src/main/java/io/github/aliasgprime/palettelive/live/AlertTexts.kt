package io.github.aliasgprime.palettelive.live

import android.content.res.Resources
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.logic.AlertAction
import io.github.aliasgprime.palettelive.logic.CancelReason
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.Labels

/** Une alerte prête à afficher. Deux alertes de même `tag` se remplacent. */
data class AlertContent(
    val channel: AlertChannel,
    val tag: String,
    val title: String,
    val text: String,
    val gameId: Long,
    val sound: Sound = Sound.NORMAL,
) {
    enum class Sound {
        /** Sonne une fois, jamais de nouveau si elle est déjà affichée. */
        NORMAL,
        /** Remplace la précédente et sonne de nouveau : but refusé ou accordé après coup. */
        AGAIN,
        /** Remplace la précédente en silence, seulement si elle est encore affichée. */
        SILENT_UPDATE,
    }
}

/** Transforme les décisions du moteur d'alertes en textes, selon les réglages. */
class AlertTexts(private val res: Resources, private val labels: Labels) {

    fun of(action: AlertAction, settings: Settings): AlertContent? {
        if (!settings.alertsEnabled) return null
        return when (action) {
            is AlertAction.Started -> started(action.game).takeIf { settings.gameStart }
            is AlertAction.GoalScored -> goal(action.key, action.goal, action.game, settings, AlertContent.Sound.NORMAL)
            is AlertAction.GoalReinstated -> goal(action.key, action.goal, action.game, settings, AlertContent.Sound.AGAIN)
            is AlertAction.GoalCorrected -> goal(action.key, action.goal, action.game, settings, AlertContent.Sound.SILENT_UPDATE)
            is AlertAction.GoalCancelled -> cancelled(action, settings)
            is AlertAction.Final -> final(action, settings)
        }
    }

    fun reminder(game: Game): AlertContent = AlertContent(
        channel = AlertChannel.REMINDER,
        tag = "rappel-${game.id}",
        title = res.getString(R.string.alert_reminder_title, labels.time(game.startMillis)),
        text = listOfNotNull(matchup(game), labels.broadcasts(game)).joinToString("\n"),
        gameId = game.id,
    )

    /** Android a refusé le suivi en arrière-plan : on invite à ouvrir l'application. */
    fun trackingBlocked(game: Game): AlertContent = AlertContent(
        channel = AlertChannel.START,
        tag = "debut-${game.id}",
        title = res.getString(R.string.alert_blocked_title),
        text = res.getString(R.string.alert_blocked_text, matchup(game)),
        gameId = game.id,
    )

    fun matchup(game: Game): String {
        val home = game.home.team
        val away = game.away.team
        return res.getString(
            if (game.isHome(MY_TEAM)) R.string.alert_matchup_home else R.string.alert_matchup_away,
            labels.withArticle(MY_TEAM, game.side(MY_TEAM)?.team?.name ?: home.name).replaceFirstChar(Char::titlecase),
            game.opponentOf(MY_TEAM).team.let { labels.withArticle(it.abbrev, it.name) },
        ).takeIf { game.involves(MY_TEAM) } ?: "${away.name} – ${home.name}"
    }

    private fun started(game: Game) = AlertContent(
        channel = AlertChannel.START,
        tag = "debut-${game.id}",
        title = res.getString(R.string.alert_start_title),
        text = listOfNotNull(matchup(game), labels.broadcasts(game)).joinToString("\n"),
        gameId = game.id,
    )

    private fun goalChannel(goal: Goal) = if (goal.team == MY_TEAM) AlertChannel.MY_GOAL else AlertChannel.OPPONENT_GOAL

    private fun wantsGoal(goal: Goal, game: Game, settings: Settings) =
        !settings.hides(game.id, game.startMillis) && if (goal.team == MY_TEAM) settings.myGoals else settings.opponentGoals

    private fun goal(key: String, goal: Goal, game: Game, settings: Settings, sound: AlertContent.Sound): AlertContent? {
        if (!wantsGoal(goal, game, settings)) return null
        val mine = goal.team == MY_TEAM
        val team = game.side(goal.team)?.team ?: Team(abbrev = goal.team)
        val assists = goal.assists.takeIf { it.isNotEmpty() }?.let { res.getString(R.string.alert_goal_assists, labels.assists(goal)) }
            ?: labels.assists(goal).ifBlank { null }
        return AlertContent(
            channel = goalChannel(goal),
            tag = goalTag(game, key),
            title = res.getString(
                if (mine) R.string.alert_goal_mine else R.string.alert_goal_other,
                labels.ofTeam(team.abbrev, team.name),
                score(game, goal.homeScore, goal.awayScore),
            ),
            text = listOfNotNull(
                labels.scorer(goal),
                assists,
                listOfNotNull(
                    if (goal.time.isBlank()) labels.period(goal.period) else res.getString(R.string.alert_goal_when, labels.period(goal.period), goal.time),
                    labels.goalNote(goal),
                )
                    .joinToString(" · "),
            ).joinToString("\n"),
            gameId = game.id,
            sound = sound,
        )
    }

    private fun cancelled(action: AlertAction.GoalCancelled, settings: Settings): AlertContent? {
        val game = action.game
        val goal = action.goal
        if (!wantsGoal(goal, game, settings)) return null
        val team = game.side(goal.team)?.team ?: Team(abbrev = goal.team)
        val reason = when (action.reason) {
            CancelReason.OFFSIDE -> R.string.alert_cancel_offside
            CancelReason.GOALIE_INTERFERENCE -> R.string.alert_cancel_interference
            CancelReason.OTHER -> R.string.alert_cancel_other
        }
        return AlertContent(
            channel = goalChannel(goal),
            tag = goalTag(game, action.key),
            title = res.getString(R.string.alert_cancel_title, score(game, game.home.score ?: 0, game.away.score ?: 0)),
            text = res.getString(reason, labels.ofTeam(team.abbrev, team.name)),
            gameId = game.id,
            sound = AlertContent.Sound.AGAIN,
        )
    }

    private fun final(action: AlertAction.Final, settings: Settings): AlertContent? {
        if (!settings.finalResult) return null
        val game = action.game
        val tag = "final-${game.id}"
        if (settings.hides(game.id, game.startMillis)) {
            return AlertContent(
                AlertChannel.FINAL, tag, res.getString(R.string.alert_final_hidden_title),
                res.getString(R.string.alert_final_hidden_text, matchup(game)), game.id,
            )
        }
        val score = score(game, game.home.score ?: 0, game.away.score ?: 0)
        val title = when {
            action.corrected -> res.getString(R.string.alert_final_corrected, score)
            game.outcomeFor(MY_TEAM) == Outcome.WIN -> res.getString(R.string.alert_final_win, score)
            game.outcomeFor(MY_TEAM) != null -> res.getString(R.string.alert_final_loss, score)
            else -> res.getString(R.string.alert_final_other, score)
        }
        return AlertContent(
            AlertChannel.FINAL, tag, title,
            res.getString(R.string.alert_final_text, labels.state(game), game.away.team.name, game.home.team.name), game.id,
            if (action.corrected) AlertContent.Sound.AGAIN else AlertContent.Sound.NORMAL,
        )
    }

    /** « MTL 2, TOR 1 » : l'équipe suivie d'abord. */
    private fun score(game: Game, home: Int, away: Int): String {
        val mineIsHome = !game.involves(MY_TEAM) || game.isHome(MY_TEAM)
        val first = if (mineIsHome) game.home to home else game.away to away
        val second = if (mineIsHome) game.away to away else game.home to home
        return res.getString(R.string.alert_score, first.first.team.abbrev, first.second, second.first.team.abbrev, second.second)
    }

    companion object {
        fun goalTag(game: Game, key: String) = "but-${game.id}-$key"
    }
}
