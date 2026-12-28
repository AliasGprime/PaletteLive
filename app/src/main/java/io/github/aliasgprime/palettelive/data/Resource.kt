package io.github.aliasgprime.palettelive.data

import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import io.github.aliasgprime.palettelive.data.store.AppDao
import io.github.aliasgprime.palettelive.data.store.DocumentEntity
import io.github.aliasgprime.palettelive.data.store.SourceStatusEntity
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer

enum class LoadError { OFFLINE, SERVER, FORMAT }

enum class Source { NHL, NEWS, INJURIES, TRANSACTIONS, BETS }

data class Loaded<T>(
    val data: T? = null,
    val fetchedAt: Long? = null,
    val loading: Boolean = false,
    val error: LoadError? = null,
)

fun loadErrorOf(e: Exception): LoadError = when (e) {
    is HttpStatusException -> LoadError.SERVER
    is IOException -> LoadError.OFFLINE
    else -> LoadError.FORMAT
}

/**
 * Une donnée distante gardée localement. La dernière valeur valide reste disponible hors ligne;
 * une erreur ne l'efface jamais. Chaque ressource échoue indépendamment des autres.
 */
class Resource<T : Any>(
    private val key: String,
    private val source: Source,
    private val serializer: KSerializer<T>,
    private val dao: AppDao,
    private val clock: () -> Long,
    /** Durée de fraîcheur selon la valeur obtenue; `Long.MAX_VALUE` pour une donnée définitive. */
    private val ttl: (T) -> Long,
    /** Espace les relectures automatiques. Un premier chargement ou un geste de l'utilisateur passe tout de suite. */
    private val pacer: Pacer? = null,
    private val persist: Boolean = true,
    private val fetch: suspend () -> T,
) {
    private val _state = MutableStateFlow(Loaded<T>(loading = true))
    val state: StateFlow<Loaded<T>> = _state.asStateFlow()

    private val mutex = Mutex()
    private var restored = false
    private var failures = 0
    private var retryAt = 0L

    /** Charge la copie locale, puis la source si la copie est périmée. */
    suspend fun refresh(force: Boolean = false): Loaded<T> {
        if (!force && pacer != null && needsAutomaticReload()) pacer.awaitTurn()
        return load(force)
    }

    private suspend fun needsAutomaticReload(): Boolean = mutex.withLock {
        restore()
        val current = _state.value
        val data = current.data ?: return false
        val at = current.fetchedAt ?: return false
        val life = ttl(data)
        val now = clock()
        // Après une longue absence, les données anciennes se rechargent sans attendre leur tour.
        life != Long.MAX_VALUE && now - at in life..RECENT && now >= retryAt
    }

    private companion object {
        const val RECENT = 10 * 60_000L
    }

    private suspend fun load(force: Boolean): Loaded<T> = mutex.withLock {
        restore()
        val now = clock()
        val current = _state.value
        val fresh = current.data != null && current.fetchedAt != null && run {
            val life = ttl(current.data)
            life == Long.MAX_VALUE || now - current.fetchedAt in 0 until life
        }
        val mustWait = !force && now < retryAt
        if ((fresh && !force) || mustWait) {
            _state.update { it.copy(loading = false) }
            return _state.value
        }
        _state.update { it.copy(loading = true) }
        try {
            store(fetch())
        } catch (e: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw e
        } catch (e: Exception) {
            failures++
            retryAt = clock() + backoffMillis(failures)
            _state.update { it.copy(loading = false, error = loadErrorOf(e)) }
            recordStatus(e)
        }
        _state.value
    }

    /** Valeur obtenue par un autre chemin (suivi en direct, travail périodique). */
    suspend fun publish(value: T) = mutex.withLock { store(value) }

    suspend fun cached(): T? = mutex.withLock {
        restore()
        _state.value.data
    }

    private suspend fun store(value: T) {
        val now = clock()
        failures = 0
        retryAt = 0
        restored = true
        _state.value = Loaded(value, now)
        if (!persist) return
        dao.put(DocumentEntity(key, TolerantJson.encodeToString(serializer, value), now))
        recordStatus(null)
    }

    private suspend fun restore() {
        if (restored) return
        restored = true
        if (!persist) return
        val entity = dao.document(key) ?: return
        // Un ancien format illisible équivaut à une absence de copie locale.
        val value = runCatching { TolerantJson.decodeFromString(serializer, entity.body) }.getOrNull() ?: return
        _state.value = Loaded(value, entity.fetchedAt, loading = false)
    }

    private suspend fun recordStatus(error: Exception?) {
        if (!persist) return
        val previous = dao.sourceStatuses().firstOrNull { it.source == source.name }
        val now = clock()
        dao.put(
            SourceStatusEntity(
                source.name,
                lastSuccess = if (error == null) now else previous?.lastSuccess,
                lastFailure = if (error != null) now else previous?.lastFailure,
                lastError = if (error != null) loadErrorOf(error).name else previous?.lastError,
            ),
        )
    }
}

/** Laisse passer un seul appel automatique par intervalle, pour toute l'application. */
class Pacer(private val intervalMillis: Long, private val clock: () -> Long) {
    private val mutex = Mutex()
    private var last = Long.MIN_VALUE / 2

    suspend fun awaitTurn() = mutex.withLock {
        val wait = last + intervalMillis - clock()
        if (wait in 1..intervalMillis) delay(wait)
        last = clock()
    }
}

/** 30 s, 60 s, 2 min… jusqu'à 15 min. */
fun backoffMillis(failures: Int): Long =
    (30_000L shl (failures - 1).coerceIn(0, 5)).coerceAtMost(15 * 60_000L)
