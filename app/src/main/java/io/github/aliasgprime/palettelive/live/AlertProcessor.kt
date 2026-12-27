package io.github.aliasgprime.palettelive.live

import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.data.store.AppDao
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.data.store.TrackedGameEntity
import io.github.aliasgprime.palettelive.logic.AlertEngine
import io.github.aliasgprime.palettelive.logic.TrackState
import io.github.aliasgprime.palettelive.model.GameFeed

/** Compare chaque relevé à l'état enregistré, envoie les alertes, puis enregistre le nouvel état. */
class AlertProcessor(
    private val dao: AppDao,
    private val texts: AlertTexts,
    private val sink: AlertSink,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Prépare un match qui va commencer : ses premiers buts seront annoncés même si un relevé tarde. */
    suspend fun arm(gameId: Long) {
        if (read(gameId) == null) write(TrackState(gameId))
    }

    suspend fun process(feed: GameFeed, settings: Settings) {
        val previous = read(feed.game.id)
        val (state, actions) = AlertEngine.step(previous, feed)
        // Les alertes d'abord : si l'application s'arrête ici, la suivante remplacera la même
        // notification (même étiquette) au lieu d'en ajouter une.
        actions.mapNotNull { texts.of(it, settings) }.forEach(sink::post)
        if (state != previous) write(state)
    }

    suspend fun isFinished(gameId: Long): Boolean = read(gameId)?.finalSignature != null

    suspend fun forget(gameId: Long) = dao.deleteTrackedGame(gameId)

    private suspend fun read(gameId: Long): TrackState? = dao.trackedGame(gameId)?.let {
        runCatching { TolerantJson.decodeFromString(TrackState.serializer(), it.state) }.getOrNull()
    }

    private suspend fun write(state: TrackState) =
        dao.put(TrackedGameEntity(state.gameId, TolerantJson.encodeToString(TrackState.serializer(), state), clock()))
}
