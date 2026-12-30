package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.Loaded
import io.github.aliasgprime.palettelive.live.isSimulated
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(onAllGames: () -> Unit, onNews: () -> Unit) {
    val container = LocalContainer.current
    val repository = container.repository
    val schedule = repository.schedule().collect()
    val standings = repository.standings().collect()
    val news = repository.news().collect()
    val injuries = repository.injuries().collect()
    val scope = rememberCoroutineScope()
    val now = rememberNow()
    val settings = LocalSettings.current
    val simulated = simulatedGame()

    fun reload(force: Boolean) {
        scope.launch { repository.schedule().refresh(force) }
        scope.launch { repository.standings().refresh(force) }
        scope.launch { repository.news().refresh(force) }
        scope.launch { repository.injuries().refresh(force) }
    }

    RefreshableList(refreshing = schedule.loading && schedule.data != null, onRefresh = { reload(true) }) {
        availableUpdate(settings)?.let { item(key = "maj") { UpdateBanner(it) } }
        item(key = "carte") {
            LoadedContent(schedule, { reload(true) }) { games ->
                Column {
                    // L'heure affichée avance par à-coups : la simulation ne doit pas paraître à venir.
                    val at = maxOf(now, simulated?.let { it.startMillis + 1 } ?: 0)
                    Hero(withSimulation(games, simulated, at), at)
                    if (schedule.error != null) DataAge(schedule)
                }
            }
        }
        if (!settings.alertsEnabled && !settings.alertsDismissed) item(key = "alertes") { AlertsInvitation() }
        val games = schedule.data
        if (games != null) {
            item(key = "saison") { SeasonPanel(games, standings, now) }
            // En séries, l'état du duel passe avant le calendrier.
            val season = standings.data?.season
            if (season != null && games.any { it.type == GameType.PLAYOFF }) item(key = "serie") {
                val bracket = repository.bracket(playoffYear(season)).collect().data
                val series = bracket?.takeIf { !isProjection(it, games) }?.let { currentSeries(it) }
                if (series != null) Column {
                    SectionTitle(stringResource(R.string.series_mine))
                    SpoilerGate("classement") { SeriesCard(series, projection = false) }
                }
            }
            item(key = "prochains") {
                val next = upcomingGames(games, now, 4)
                Column {
                    SectionTitle(stringResource(R.string.next_games), action = stringResource(R.string.see_all), onAction = onAllGames)
                    if (next.isEmpty()) {
                        Message(stringResource(R.string.no_next_games))
                    } else {
                        Panel { GameRows(next, MY_TEAM) }
                    }
                }
            }
        }
        // Deux sources accessoires : en panne, leur section l'indique sans bloquer le reste.
        item(key = "nouvelles") {
            Column {
                SectionTitle(stringResource(R.string.source_news), action = stringResource(R.string.see_all), onAction = onNews)
                SpoilerGate("nouvelles") {
                    LoadedContent(news, { reload(true) }) { items ->
                        if (items.isEmpty()) {
                            Message(stringResource(R.string.news_none))
                        } else {
                            Panel {
                                items.sortedBy { it.english }.take(3).forEachIndexed { index, item ->
                                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    NewsRow(item)
                                }
                            }
                        }
                    }
                }
            }
        }
        item(key = "blesses") {
            Column {
                SectionTitle(stringResource(R.string.team_injured))
                LoadedContent(injuries, { reload(true) }) { InjuredPanel(it) }
            }
        }
        item(key = "age") { DataAge(schedule) }
    }
}

@Composable
fun ColumnScope.GameRows(games: List<Game>, team: String) {
    games.forEachIndexed { index, game ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        GameRow(game, team)
    }
}

/** Liste avec le geste « tirer pour actualiser » et les marges communes à tous les onglets. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableList(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(refreshing, onRefresh, modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun Hero(games: List<Game>, now: Long) {
    val navigator = LocalNavigator.current
    val labels = LocalLabels.current
    val settings = LocalSettings.current
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val rink = LocalRink.current

    @Composable
    fun title(text: String, game: Game? = null) = Text(
        if (game?.isSimulated == true) "$text · " + stringResource(R.string.simulation) else text,
        style = MaterialTheme.typography.titleMedium,
        color = rink.onNightMuted,
    )

    when (val hero = heroState(games, now)) {
        is HeroState.Live -> {
            val feed = container.repository.feed(hero.game.id).collect()
            val game = feed.data?.game ?: hero.game
            RinkCard(onClick = { navigator.game(game.id) }) {
                title(stringResource(R.string.hero_live), game)
                Spacer(Modifier.height(8.dp))
                Scoreboard(game, settings.hides(game), fetchedAt = feed.fetchedAt.takeIf { feed.data != null }) { scope.launch { container.settings.reveal(game.id) } }
                labels.broadcasts(hero.game)?.let {
                    Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = rink.onNightMuted)
                }
            }
        }
        is HeroState.Upcoming -> RinkCard(onClick = { navigator.game(hero.game.id) }) {
            title(stringResource(R.string.hero_next))
            Spacer(Modifier.height(8.dp))
            Scoreboard(hero.game, hidden = false)
            Spacer(Modifier.height(12.dp))
            if (!hero.game.timeTbd) Countdown(hero.game.startMillis - now)
            labels.broadcasts(hero.game)?.let {
                Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = rink.onNightMuted)
            }
        }
        is HeroState.Result -> RinkCard(onClick = { navigator.game(hero.game.id) }) {
            val hidden = settings.hides(hero.game)
            title(stringResource(R.string.hero_last), hero.game)
            Spacer(Modifier.height(8.dp))
            Scoreboard(hero.game, hidden) { scope.launch { container.settings.reveal(hero.game.id) } }
            hero.next?.let {
                Text(
                    stringResource(R.string.hero_break_next, labels.gameDayTime(it).replaceFirstChar { c -> c.lowercase() }),
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = rink.onNightMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }
        is HeroState.Break -> RinkCard(onClick = hero.next?.let { { navigator.game(it.id) } }) {
            title(stringResource(R.string.hero_break))
            Spacer(Modifier.height(8.dp))
            val next = hero.next
            if (next != null) {
                Scoreboard(next, hidden = false)
                Spacer(Modifier.height(12.dp))
                Countdown(next.startMillis - now)
            } else {
                Text(stringResource(R.string.hero_break_none), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeasonPanel(games: List<Game>, standings: Loaded<Standings>, now: Long) {
    val labels = LocalLabels.current
    val row = standings.data?.rows?.firstOrNull { it.team.abbrev == MY_TEAM }
    val over = nextGame(games, now) == null && games.none { it.phase.isLive }
    val season = standings.data?.season
    val title = if (over && season != null) {
        stringResource(R.string.season_review, labels.season(season))
    } else {
        stringResource(R.string.season_summary)
    }
    Column {
        SectionTitle(title)
        SpoilerGate("saison") {
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (row != null) {
                        Text(
                            stringResource(R.string.rank_division, labels.ordinal(row.divisionRank), labels.division(row.divisionName)),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Stat(stringResource(R.string.points), "${row.points}")
                            Stat(stringResource(R.string.record), row.record)
                            labels.streak(row.streakCode, row.streakCount)?.let { Stat(stringResource(R.string.streak), it) }
                        }
                    } else if (standings.error != null) {
                        Text(errorText(standings.error), style = MaterialTheme.typography.bodyMedium)
                    }
                    val last = lastResults(games, 5)
                    if (last.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.last_five),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                for (game in last) {
                                    Column(
                                        Modifier.semantics(mergeDescendants = true) {},
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        game.outcomeFor(MY_TEAM)?.let { OutcomeChip(it) }
                                        Text(
                                            "${game.side(MY_TEAM)?.score}–${game.opponentOf(MY_TEAM).score}",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            game.opponentOf(MY_TEAM).team.abbrev,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
