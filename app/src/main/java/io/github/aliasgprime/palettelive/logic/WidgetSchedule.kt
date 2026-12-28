package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Match à montrer dans le widget, ou `null` s'il doit être invisible, et prochain moment où le vérifier. */
data class WidgetWindow(val game: Game?, val nextCheck: Long?)

private const val HOUR = 3_600_000L
private const val RECHECK = HOUR / 2

/**
 * Le widget n'est visible que les jours de match : de midi, heure du téléphone, jusqu'à la fin du match.
 * Un match qui commence avant 13 h est montré une heure d'avance.
 */
fun widgetWindow(games: List<Game>, now: Long, zone: ZoneId = ZoneId.systemDefault()): WidgetWindow {
    val candidates = games.filter { it.phase.isLive || it.phase.isAhead }.sortedBy { it.startMillis }
    val shown = candidates.filter { now >= shownFrom(it, zone) && now < shownUntil(it, zone) }
    val game = shown.firstOrNull { it.phase.isLive } ?: shown.firstOrNull()
    val nextCheck = when {
        game == null -> candidates.map { shownFrom(it, zone) }.filter { it > now }.minOrNull()
        game.phase.isAhead && game.timeTbd -> shownUntil(game, zone)
        // Le suivi en direct retire normalement le widget; sinon, on revérifie si le match est fini.
        else -> maxOf(now, game.startMillis) + RECHECK
    }
    return WidgetWindow(game, nextCheck)
}

private fun day(game: Game, zone: ZoneId): LocalDate {
    val planned = if (game.timeTbd) runCatching { LocalDate.parse(game.date) }.getOrNull() else null
    return planned ?: Instant.ofEpochMilli(game.startMillis).atZone(zone).toLocalDate()
}

private fun shownFrom(game: Game, zone: ZoneId): Long {
    val noon = day(game, zone).atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
    return if (game.timeTbd) noon else minOf(noon, game.startMillis - HOUR)
}

/** Limites de sûreté, au cas où la fin du match ne nous parviendrait pas. */
private fun shownUntil(game: Game, zone: ZoneId): Long = when {
    game.phase.isLive -> game.startMillis + 12 * HOUR
    game.timeTbd -> day(game, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    else -> game.startMillis + 4 * HOUR
}
