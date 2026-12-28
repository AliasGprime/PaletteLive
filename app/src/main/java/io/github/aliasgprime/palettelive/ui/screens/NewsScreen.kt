package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.model.NewsItem
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.launch

/** Accueil de l'onglet Plus : chaque section s'ouvre dans sa propre page. */
@Composable
fun MoreScreen(entries: List<Triple<Int, Int, Any>>) {
    val navigator = LocalNavigator.current
    val settings = LocalSettings.current
    RefreshableList(refreshing = false, onRefresh = {}) {
        availableUpdate(settings)?.let { item(key = "maj") { UpdateBanner(it) } }
        item(key = "sections") {
            Panel {
                entries.forEachIndexed { index, (title, detail, route) ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LinkRow(stringResource(title), stringResource(detail), Modifier.padding(vertical = 4.dp), { navigator.open(route) })
                }
            }
        }
    }
}

@Composable
fun NewsScreen() {
    val resource = LocalContainer.current.repository.news()
    val news = resource.collect()
    val scope = rememberCoroutineScope()
    val reload: () -> Unit = { scope.launch { resource.refresh(force = true) } }
    val hidden = LocalSettings.current.hideScores && !LocalSpoilers.current.isShown("nouvelles")
    RefreshableList(refreshing = news.loading && news.data != null, onRefresh = reload) {
        val list = news.data
        when {
            hidden -> item(key = "masque") { SpoilerGate("nouvelles") {} }
            list == null -> item(key = "etat") { LoadedContent(news, reload) {} }
            list.isEmpty() -> item(key = "vide") { Message(stringResource(R.string.news_none)) }
            else -> {
                // Le français d'abord; chaque groupe reste en ordre chronologique.
                val (english, french) = list.partition { it.english }
                items(french, key = { it.url }) { Panel { NewsRow(it, excerpt = true) } }
                if (english.isNotEmpty()) {
                    item(key = "anglais") { SectionTitle(stringResource(R.string.news_english)) }
                    items(english, key = { it.url }) { Panel { NewsRow(it, excerpt = true) } }
                }
                item(key = "credit") {
                    Text(
                        stringResource(R.string.news_credit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "age") { DataAge(news) }
    }
}

@Composable
fun NewsRow(item: NewsItem, excerpt: Boolean = false) {
    val navigator = LocalNavigator.current
    val labels = LocalLabels.current
    val now = maxOf(rememberNow(), item.publishedMillis)
    val action = stringResource(R.string.news_opens, item.source)
    Column(
        Modifier.fillMaxWidth().rowClick { navigator.web(item.url) }
            .semantics(mergeDescendants = true) { onClick(action) { navigator.web(item.url); true } }
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(item.title, style = MaterialTheme.typography.titleMedium)
        if (excerpt && item.excerpt != null) Text(item.excerpt, style = MaterialTheme.typography.bodyMedium)
        Text(
            stringResource(
                if (item.english) R.string.news_line_english else R.string.news_line,
                item.source,
                labels.age(item.publishedMillis, now),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
