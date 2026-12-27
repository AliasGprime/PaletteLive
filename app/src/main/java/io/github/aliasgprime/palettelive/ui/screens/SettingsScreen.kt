package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.BuildConfig
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.LoadError
import io.github.aliasgprime.palettelive.data.Source
import io.github.aliasgprime.palettelive.data.other.REPOSITORY_URL
import io.github.aliasgprime.palettelive.data.other.UpdateChecker
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.data.store.SourceStatusEntity
import io.github.aliasgprime.palettelive.data.store.ThemeMode
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(alerts: @Composable () -> Unit, simulator: @Composable () -> Unit) {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val store = container.settings

    RefreshableList(refreshing = false, onRefresh = {}) {
        if (hasUpdate(settings)) item(key = "maj") { UpdateBanner() }
        item(key = "alertes") { alerts() }
        item(key = "sans-score") {
            Panel {
                SwitchRow(
                    stringResource(R.string.hide_scores),
                    settings.hideScores,
                    { scope.launch { store.setHideScores(it) } },
                    stringResource(R.string.hide_scores_detail),
                )
            }
        }
        item(key = "apparence") {
            Column {
                SectionTitle(stringResource(R.string.appearance))
                Panel {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
                        ChoiceRow(
                            listOf(
                                ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                                ThemeMode.LIGHT to stringResource(R.string.theme_light),
                                ThemeMode.DARK to stringResource(R.string.theme_dark),
                            ),
                            settings.theme,
                            { scope.launch { store.setTheme(it) } },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchRow(
                        stringResource(R.string.images),
                        settings.images,
                        { scope.launch { store.setImages(it) } },
                        stringResource(R.string.images_detail),
                    )
                }
            }
        }
        item(key = "simulateur") { simulator() }
        item(key = "sources") { SourcesPanel() }
        item(key = "a-propos") { AboutPanel() }
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, detail: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Une version plus récente que celle installée a été trouvée. */
fun hasUpdate(settings: Settings): Boolean =
    settings.updateUrl != null && settings.updateVersion?.let { UpdateChecker.compare(it, BuildConfig.VERSION_NAME) > 0 } == true

@Composable
fun UpdateBanner() {
    val settings = LocalSettings.current
    val navigator = LocalNavigator.current
    val version = settings.updateVersion ?: return
    val url = settings.updateUrl ?: return
    Panel {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.update_available, version), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Button(onClick = { navigator.web(url) }) { Text(stringResource(R.string.update_download)) }
        }
    }
}

@Composable
private fun SourcesPanel() {
    val repository = LocalContainer.current.repository
    val labels = LocalLabels.current
    val statuses by produceState(emptyList<SourceStatusEntity>()) { value = repository.sourceStatuses() }
    val now = rememberNow()
    Column {
        SectionTitle(stringResource(R.string.sources))
        Panel {
            Source.entries.forEachIndexed { index, source ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val status = statuses.firstOrNull { it.source == source.name }
                val success = status?.lastSuccess
                val failure = status?.lastFailure
                val failing = failure != null && (success == null || failure > success)
                Column(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        stringResource(
                            when (source) {
                                Source.NHL -> R.string.source_nhl
                                Source.NEWS -> R.string.source_news
                                Source.INJURIES -> R.string.source_injuries
                                Source.TRANSACTIONS -> R.string.source_transactions
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val text = when {
                        status == null -> stringResource(R.string.source_unused)
                        failing && success == null -> stringResource(R.string.source_failed_never)
                        failing -> stringResource(R.string.source_failed, labels.age(success!!, now))
                        else -> stringResource(R.string.source_ok, labels.age(success ?: now, now))
                    }
                    Text(
                        text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val error = status?.lastError?.let { e -> LoadError.entries.firstOrNull { it.name == e } }
                    if (failing && error != null) Text(errorText(error), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AboutPanel() {
    val container = LocalContainer.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Int?>(null) }
    var checking by remember { mutableStateOf(false) }
    Column {
        SectionTitle(stringResource(R.string.about))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(
                    enabled = !checking,
                    onClick = {
                        checking = true
                        scope.launch {
                            result = try {
                                val update = container.updates.newerThan(BuildConfig.VERSION_NAME)
                                container.settings.setUpdate(System.currentTimeMillis(), update?.version, update?.url)
                                if (update == null) R.string.update_none else null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                R.string.update_failed
                            }
                            checking = false
                        }
                    },
                ) { Text(stringResource(R.string.update_check)) }
                result?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                OutlinedButton(onClick = { navigator.web(REPOSITORY_URL) }) { Text(stringResource(R.string.source_code)) }
                for ((title, body) in listOf(
                    R.string.legal to R.string.legal_body,
                    R.string.privacy to R.string.privacy_body,
                    R.string.licenses to R.string.licenses_body,
                )) {
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
