package io.github.aliasgprime.palettelive.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.aliasgprime.palettelive.AppContainer
import io.github.aliasgprime.palettelive.data.Loaded
import io.github.aliasgprime.palettelive.data.Resource
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.model.Game
import kotlinx.coroutines.delay

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("Conteneur absent") }
val LocalSettings = staticCompositionLocalOf { Settings() }
val LocalLabels = staticCompositionLocalOf<Labels> { error("Libellés absents") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigation absente") }
val LocalSpoilers = staticCompositionLocalOf { SpoilerSession() }

interface Navigator {
    fun game(id: Long)
    fun player(id: Long)
    fun team(abbrev: String)
    fun open(route: Any)
    fun back()
    fun web(url: String)
}

/** Sections affichées malgré le mode sans score, jusqu'à la fermeture de l'application. */
class SpoilerSession {
    private val shown = mutableStateMapOf<String, Boolean>()
    fun isShown(section: String) = shown[section] == true
    fun show(section: String) { shown[section] = true }
}

/** Suit une ressource tant que l'écran est visible. Le réseau n'est sollicité que si elle est périmée. */
@Composable
fun <T : Any> Resource<T>.collect(): Loaded<T> {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(this, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                refresh()
                delay(CHECK_INTERVAL)
            }
        }
    }
    val value by state.collectAsStateWithLifecycle()
    return value
}

/** Match simulé à montrer parmi les vrais, ou `null` sans simulation. */
@Composable
fun simulatedGame(): Game? {
    val repository = LocalContainer.current.repository
    val run = repository.simulation.collectAsStateWithLifecycle().value ?: return null
    return key(run) { repository.feed(run.gameId).collect() }.data?.game
}

/** Simple vérification de la fraîcheur en mémoire : le réseau n'est sollicité que si la donnée est périmée. */
private const val CHECK_INTERVAL = 1_000L

/** Heure courante, rafraîchie tant que l'écran est visible. */
@Composable
fun rememberNow(periodMillis: Long = 15_000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, periodMillis) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(periodMillis)
            }
        }
    }
    return now
}

fun Settings.hides(game: Game): Boolean = hides(game.id, game.startMillis)
