package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import java.time.YearMonth
import kotlinx.coroutines.launch

private enum class Venue { ALL, HOME, AWAY }

/** Calendrier et résultats d'une équipe, groupés par mois. Sert aussi aux autres équipes. */
@Composable
fun GamesScreen(team: String = MY_TEAM) {
    val container = LocalContainer.current
    val labels = LocalLabels.current
    val resource = container.repository.schedule(team)
    val schedule = resource.collect()
    val scope = rememberCoroutineScope()
    var venue by rememberSaveable { mutableStateOf(Venue.ALL) }
    val list = rememberLazyListState()
    val now = rememberNow()

    val months = remember(schedule.data, venue) {
        schedule.data.orEmpty()
            .filter {
                when (venue) {
                    Venue.ALL -> true
                    Venue.HOME -> it.isHome(team)
                    Venue.AWAY -> !it.isHome(team)
                }
            }
            .groupBy { YearMonth.from(labels.zoned(it.startMillis)) }
            .toSortedMap().toList()
    }
    // Position du mois à ouvrir : celui du match en cours ou du prochain.
    val target = remember(months) {
        months.indexOfFirst { (_, games) -> games.any { !it.phase.isDone } }.let { if (it < 0) months.lastIndex else it }
    }
    var positioned by rememberSaveable(team) { mutableStateOf(false) }
    LaunchedEffect(target, months.isNotEmpty()) {
        if (!positioned && months.isNotEmpty()) {
            positioned = true
            if (target > 0) list.scrollToItem(target + 1)
        }
    }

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
        state = list,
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
                } else if (months.isEmpty()) {
                    Message(stringResource(R.string.no_games))
                }
            }
        }
        months.forEach { (month, games) ->
            item(key = month.toString()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        labels.month(month.atDay(1)),
                        Modifier.padding(top = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Panel { GameRows(games, team) }
                }
            }
        }
        if (schedule.data != null) item(key = "age") { DataAge(schedule) }
    }
    }
}

private val GamePhase.isDone
    get() = this == GamePhase.FINAL || this == GamePhase.CANCELLED || this == GamePhase.POSTPONED
