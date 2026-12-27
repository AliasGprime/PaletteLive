package io.github.aliasgprime.palettelive

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aliasgprime.palettelive.ui.AppRoot
import io.github.aliasgprime.palettelive.ui.Labels
import io.github.aliasgprime.palettelive.ui.LocalContainer
import io.github.aliasgprime.palettelive.ui.LocalLabels
import io.github.aliasgprime.palettelive.ui.LocalSettings
import io.github.aliasgprime.palettelive.ui.LocalSpoilers
import io.github.aliasgprime.palettelive.ui.SpoilerSession
import io.github.aliasgprime.palettelive.ui.theme.PaletteLiveTheme
import io.github.aliasgprime.palettelive.ui.theme.isDark

class MainActivity : ComponentActivity() {
    /** Match à ouvrir, demandé par une alerte ou par le widget. */
    private val requestedGame = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        setContent {
            val settings by container.settings.flow.collectAsStateWithLifecycle(initialValue = null)
            // Les réglages d'abord : aucun score ne doit apparaître avant de savoir s'il faut le masquer.
            val current = settings ?: return@setContent
            val dark = isDark(current.theme)
            val resources = LocalResources.current
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            CompositionLocalProvider(
                LocalContainer provides container,
                LocalSettings provides current,
                LocalLabels provides remember(resources) { Labels(resources) },
                LocalSpoilers provides remember { SpoilerSession() },
            ) {
                PaletteLiveTheme(dark) {
                    AppRoot(requestedGame.value, onGameOpened = { requestedGame.value = null }, openWeb = ::openWeb)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_GAME_ID, 0L) ?: 0L
        if (id != 0L) requestedGame.value = id
    }

    private fun openWeb(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            // Aucun navigateur installé : rien à ouvrir.
        }
    }

    companion object {
        const val EXTRA_GAME_ID = "game_id"
    }
}
