package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.model.*

/** Prochains rendez-vous de l'application avec le calendrier. */
data class AlarmPlan(val reminder: At? = null, val tracking: At? = null) {
    data class At(val game: Game, val atMillis: Long)
}

/** Décide quand rappeler un match et quand commencer à le suivre. Fonction pure. */
object AlarmPlanner {
    /** Le suivi s'ouvre un peu avant l'heure prévue, pour ne rien manquer du début. */
    const val TRACKING_LEAD = 5 * 60_000L

    /** Au-delà, le match est forcément terminé, même après plusieurs prolongations. */
    const val LONGEST_GAME = 10 * 3_600_000L

    fun plan(games: List<Game>, settings: Settings, now: Long, trackForWidget: Boolean = false): AlarmPlan {
        val mine = games.filter { !it.timeTbd }.sortedBy { it.startMillis }
        val reminder = if (!settings.alertsEnabled || !settings.reminder) {
            null
        } else {
            val lead = settings.reminderMinutes * 60_000L
            // Un rappel manqué (téléphone éteint) part en retard, tant que le match n'a pas commencé.
            mine.firstOrNull { it.phase.isAhead && it.startMillis > now && reminderKey(it) != settings.lastReminder }
                ?.let { AlarmPlan.At(it, maxOf(it.startMillis - lead, now)) }
        }
        val tracking = if (!settings.wantsLiveTracking && !trackForWidget) {
            null
        } else {
            mine.firstOrNull { isTrackable(it, settings, now) }
                ?.let { AlarmPlan.At(it, maxOf(it.startMillis - TRACKING_LEAD, now)) }
        }
        return AlarmPlan(reminder, tracking)
    }

    /** Un match déplacé redonne droit à un rappel. */
    fun reminderKey(game: Game) = "${game.id}@${game.startMillis}"

    private fun isTrackable(game: Game, settings: Settings, now: Long) =
        (game.phase.isAhead || game.phase.isLive) &&
            game.startMillis + LONGEST_GAME > now &&
            game.id != settings.stoppedGame
}
