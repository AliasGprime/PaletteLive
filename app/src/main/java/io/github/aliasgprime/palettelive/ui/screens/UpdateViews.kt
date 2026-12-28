package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aliasgprime.palettelive.BuildConfig
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.other.AppUpdate
import io.github.aliasgprime.palettelive.data.other.InstallState
import io.github.aliasgprime.palettelive.data.other.REPOSITORY_URL
import io.github.aliasgprime.palettelive.data.other.UpdateChecker
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.Panel
import kotlinx.coroutines.launch

/** Version plus récente que celle installée, si on en a trouvé une. */
fun availableUpdate(settings: Settings): AppUpdate? {
    val version = settings.updateVersion ?: return null
    val url = settings.updateUrl ?: return null
    return AppUpdate(version, url, settings.updateSha256).takeIf { UpdateChecker.compare(version, BuildConfig.VERSION_NAME) > 0 }
}

/** Bouton d'installation, avancement et erreur. */
@Composable
fun UpdateAction(update: AppUpdate) {
    val installer = LocalContainer.current.installer
    val navigator = LocalNavigator.current
    val state by installer.state.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val s = state) {
            is InstallState.Downloading -> {
                Text(stringResource(R.string.update_downloading, s.percent))
                LinearProgressIndicator(progress = { s.percent / 100f }, Modifier.fillMaxWidth())
            }
            else -> {
                if (s == InstallState.Failed) Text(stringResource(R.string.update_download_failed), color = MaterialTheme.colorScheme.error)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (update.url.endsWith(".apk")) installer.install(update) else navigator.web(update.url)
                    }) { Text(stringResource(if (s == InstallState.Failed) R.string.retry else R.string.update_install)) }
                    if (s == InstallState.Failed) {
                        TextButton(onClick = { navigator.web("$REPOSITORY_URL/releases/latest") }) {
                            Text(stringResource(R.string.update_browser))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun UpdateBanner(update: AppUpdate) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_available, update.version), style = MaterialTheme.typography.titleMedium)
            UpdateAction(update)
        }
    }
}

/** Proposition à l'ouverture. « Plus tard » la fait taire une journée; le bandeau, lui, reste. */
@Composable
fun UpdateProposal() {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val update = availableUpdate(settings) ?: return
    if (settings.updatePostponed == update.version && System.currentTimeMillis() - settings.updatePostponedAt in 0 until DAY) return
    fun later() {
        scope.launch { container.settings.postponeUpdate(update.version, System.currentTimeMillis()) }
    }
    AlertDialog(
        onDismissRequest = ::later,
        title = { Text(stringResource(R.string.update_available, update.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.update_text))
                UpdateAction(update)
            }
        },
        confirmButton = { TextButton(onClick = ::later) { Text(stringResource(R.string.update_later)) } },
    )
}

private const val DAY = 24 * 3_600_000L
