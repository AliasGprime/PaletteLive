package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Accès aux matchs de la ligue, puis les équipes par division. */
@Composable
fun TeamsScreen(onLeagueDay: () -> Unit) {
    val repository = LocalContainer.current.repository
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val standings = repository.standings().collect()
    val hidden = LocalSettings.current.hideScores && !LocalSpoilers.current.isShown("classement")

    fun reload() {
        scope.launch { repository.standings().refresh(force = true) }
    }

    RefreshableList(refreshing = standings.loading && standings.data != null, onRefresh = ::reload) {
        item(key = "jour") {
            Panel { LinkRow(stringResource(R.string.league_day), stringResource(R.string.league_day_detail), onClick = onLeagueDay) }
        }
        val rows = standings.data?.rows
        if (rows == null) {
            item(key = "etat") { LoadedContent(standings, ::reload) {} }
        } else {
            rows.filter { it.team.abbrev != MY_TEAM }.groupBy { it.divisionName }.toSortedMap().forEach { (division, teams) ->
                item(key = division) {
                    Column {
                        SectionTitle(labels.division(division))
                        Panel {
                            teams.sortedBy { it.fullName }.forEachIndexed { index, row ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                LinkRow(
                                    title = row.fullName,
                                    detail = if (hidden) null else stringResource(
                                        R.string.team_line, row.record, pluralStringResource(R.plurals.points_count, row.points, row.points),
                                    ),
                                    onClick = { navigator.team(row.team.abbrev) },
                                    lead = { TeamBadge(row.team, 40.dp) },
                                )
                            }
                        }
                    }
                }
            }
        }
        item(key = "age") { DataAge(standings) }
    }
}

@Composable
private fun DayGames(day: DayScores) {
    if (day.games.isEmpty()) return Message(stringResource(R.string.league_none))
    Panel {
        day.games.forEachIndexed { index, game ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ScoreboardRow(game)
        }
    }
}

@Composable
fun LeagueDayScreen() {
    val repository = LocalContainer.current.repository
    val labels = LocalLabels.current
    val scope = rememberCoroutineScope()
    var date by rememberSaveable { mutableStateOf<String?>(null) }
    val resource = repository.scores(date)
    val day = key(date) { resource.collect() }
    val shown = day.data?.date ?: date
    val reload: () -> Unit = { scope.launch { resource.refresh(force = true) } }

    // La source indique la journée de matchs voisine; sinon, on avance d'un jour.
    fun move(days: Long) {
        val near = day.data?.let { if (days < 0) it.previous else it.next }
        date = near ?: runCatching { LocalDate.parse(shown).plusDays(days).toString() }.getOrNull()
    }

    RefreshableList(refreshing = day.loading && day.data != null, onRefresh = reload) {
        item(key = "date") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { move(-1) }, enabled = shown != null) {
                    Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.day_previous), Modifier.rotate(180f))
                }
                Text(
                    shown?.let { runCatching { labels.longDay(LocalDate.parse(it)) }.getOrNull() }.orEmpty().replaceFirstChar { it.uppercase() },
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                IconButton(onClick = { move(1) }, enabled = shown != null) {
                    Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.day_next))
                }
            }
        }
        item(key = "matchs") {
            val simulated = simulatedGame().takeIf { date == null }
            LoadedContent(day, reload) { DayGames(it.copy(games = listOfNotNull(simulated) + it.games)) }
        }
        item(key = "age") { DataAge(day) }
    }
}
