package io.github.aliasgprime.palettelive.logic

import io.github.aliasgprime.palettelive.model.GameFeed
import io.github.aliasgprime.palettelive.model.isAhead
import io.github.aliasgprime.palettelive.model.isLive

/**
 * Les serveurs de la LNH renvoient parfois une copie plus ancienne du match, où un but n'existe pas encore. On garde alors
 * le dernier relevé. Si l'« ancienne » version persiste, c'est une vraie correction : on l'accepte.
 */
class FeedOrder(private val holdMillis: Long = 45_000) {
    private var heldSince: Long? = null

    @Synchronized
    fun choose(current: GameFeed?, next: GameFeed, now: Long): GameFeed {
        if (current == null || !isOlder(next, current)) {
            heldSince = null
            return next
        }
        val since = heldSince ?: now.also { heldSince = it }
        if (now - since < holdMillis) return current
        heldSince = null
        return next
    }
}

/** Vrai si tout ce que contient `next` était déjà connu, et qu'il en manque ou que l'horloge a reculé. */
fun isOlder(next: GameFeed, current: GameFeed): Boolean {
    if (next.game.id != current.game.id || !current.game.phase.isLive) return false
    if (!next.game.phase.isLive && !next.game.phase.isAhead) return false
    val known = current.events.mapTo(HashSet()) { it.eventId }
    if (next.events.any { it.eventId !in known }) return false
    if (next.events.size < current.events.size) return true
    val before = playClock(current) ?: return false
    val after = playClock(next) ?: return false
    return after < before
}
