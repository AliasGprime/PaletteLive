package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.splitSchedule
import io.github.aliasgprime.palettelive.logic.withSimulation
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.launch

private enum class Venue { ALL, HOME, AWAY }

/** Matchs passés, puis matchs à venir d'une équipe. Sert aussi aux autres équipes. */
@Composable
fun GamesScreen(team: String = MY_TEAM) {
    val container = LocalContainer.current
    val resource = container.repository.schedule(team)
    val schedule = resource.collect()
    val scope = rememberCoroutineScope()
    var venue by rememberSaveable { mutableStateOf(Venue.ALL) }
    val now = rememberNow()

    val simulated = simulatedGame()?.takeIf { it.involves(team) }
    val shown = remember(schedule.data, venue, simulated, now) {
        withSimulation(schedule.data.orEmpty(), simulated, now).filter {
            when (venue) {
                Venue.ALL -> true
                Venue.HOME -> it.isHome(team)
                Venue.AWAY -> !it.isHome(team)
            }
        }
    }
    val split = remember(shown, now) { splitSchedule(shown, now) }
    var allPast by rememberSaveable(team) { mutableStateOf(false) }
    var allUpcoming by rememberSaveable(team) { mutableStateOf(false) }

    Column {
    ChoiceRow(
        listOf(
            Venue.ALL to stringResource(R.string.filter_all),
            Venue.HOME to stringResource(R.string.filter_home),
            Venue.AWAY to stringResource(R.string.filter_away),
        ),
        venue,
        { venue = it },
        Modifier.padding(horizontal = 16.dp),
    )
    RefreshableList(
        refreshing = schedule.loading && schedule.data != null,
        onRefresh = { scope.launch { resource.refresh(force = true) } },
    ) {
        item(key = "filtres") {
            Column {
                val settings = LocalSettings.current
                if (settings.hideScores && schedule.data.orEmpty().any { it.phase == GamePhase.FINAL && settings.hides(it) }) {
                    OutlinedButton(onClick = { scope.launch { container.settings.revealAll(now) } }) {
                        Text(stringResource(R.string.reveal_all))
                    }
                }
                if (schedule.data == null) {
                    LoadedContent(schedule, { scope.launch { resource.refresh(force = true) } }) {}
                } else if (shown.isEmpty()) {
                    Message(stringResource(R.string.no_games))
                }
            }
        }
        if (split.live.isNotEmpty()) item(key = "direct") {
            Column {
                SectionTitle(stringResource(R.string.hero_live))
                Panel { GameRows(split.live, team) }
            }
        }
        if (split.past.isNotEmpty()) item(key = "passes") {
            GameSection(stringResource(R.string.games_past), split.past, team, allPast) { allPast = it }
        }
        if (split.upcoming.isNotEmpty()) item(key = "avenir") {
            GameSection(stringResource(R.string.games_upcoming), split.upcoming, team, allUpcoming) { allUpcoming = it }
        }
        if (schedule.data != null) item(key = "age") { DataAge(schedule) }
    }
    }
}

private const val COLLAPSED = 5

/** Encadrement court par défaut, pour que les deux sections restent à portée; un bouton montre la suite. */
@Composable
private fun GameSection(title: String, games: List<Game>, team: String, expanded: Boolean, onExpand: (Boolean) -> Unit) {
    Column {
        SectionTitle(title)
        Panel {
            GameRows(if (expanded) games else games.take(COLLAPSED), team)
            if (games.size > COLLAPSED) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TextButton(onClick = { onExpand(!expanded) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (expanded) stringResource(R.string.games_less) else stringResource(R.string.games_all, games.size))
                }
            }
        }
    }
}
