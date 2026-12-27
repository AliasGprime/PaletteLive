package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlinx.coroutines.launch

private enum class StandingsView { DIVISION, WILDCARD, RACE, CONFERENCE, LEAGUE, PLAYOFFS }

@Composable
fun StandingsScreen() {
    val repository = LocalContainer.current.repository
    val labels = LocalLabels.current
    val standings = repository.standings().collect()
    val schedule = repository.schedule().collect()
    val scope = rememberCoroutineScope()
    var view by rememberSaveable { mutableStateOf(StandingsView.DIVISION) }

    fun reload() {
        scope.launch { repository.standings().refresh(force = true) }
        scope.launch { repository.schedule().refresh(force = true) }
    }

    RefreshableList(refreshing = standings.loading && standings.data != null, onRefresh = ::reload) {
        item(key = "vues") {
            ChoiceRow(
                listOf(
                    StandingsView.DIVISION to stringResource(R.string.view_division),
                    StandingsView.WILDCARD to stringResource(R.string.view_wildcard),
                    StandingsView.RACE to stringResource(R.string.view_race),
                    StandingsView.PLAYOFFS to stringResource(R.string.view_playoffs),
                    StandingsView.CONFERENCE to stringResource(R.string.view_conference),
                    StandingsView.LEAGUE to stringResource(R.string.view_league),
                ),
                view,
                { view = it },
            )
        }
        if (view != StandingsView.RACE && view != StandingsView.PLAYOFFS) item(key = "contenu") {
            SpoilerGate("classement") {
                LoadedContent(standings, ::reload) { data ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val mine = data.rows.firstOrNull { it.team.abbrev == MY_TEAM }
                        when (view) {
                            StandingsView.DIVISION -> data.rows.groupBy { it.divisionName }.toList()
                                .sortedBy { (name, _) -> if (name == mine?.divisionName) "" else name }
                                .forEach { (name, rows) ->
                                    SectionTitle(labels.division(name))
                                    StandingsTable(rows.sortedBy { it.divisionRank }, { it.divisionRank })
                                }
                            StandingsView.WILDCARD -> wildcardTables(data).forEach { table ->
                                SectionTitle(labels.conference(table.conference))
                                table.divisions.forEach { (name, rows) ->
                                    Text(labels.division(name), style = MaterialTheme.typography.titleMedium)
                                    StandingsTable(rows, { it.divisionRank })
                                }
                                Text(stringResource(R.string.wildcard), style = MaterialTheme.typography.titleMedium)
                                StandingsTable(table.wildcards, { it.wildcardRank }, cutAfter = WILDCARD_SPOTS)
                            }
                            StandingsView.CONFERENCE -> data.rows.groupBy { it.conferenceName }.toList()
                                .sortedBy { (name, _) -> if (name == mine?.conferenceName) "" else name }
                                .forEach { (name, rows) ->
                                    SectionTitle(labels.conference(name))
                                    StandingsTable(rows.sortedBy { it.conferenceRank }, { it.conferenceRank })
                                }
                            StandingsView.RACE, StandingsView.PLAYOFFS -> Unit
                            StandingsView.LEAGUE -> StandingsTable(data.rows.sortedBy { it.leagueRank }, { it.leagueRank })
                        }
                    }
                }
            }
        }
        val games = schedule.data
        if (view == StandingsView.PLAYOFFS) item(key = "series") {
            SpoilerGate("classement") {
                LoadedContent(standings, ::reload) { data ->
                    val resource = repository.bracket(playoffYear(data.season))
                    LoadedContent(resource.collect(), { scope.launch { resource.refresh(force = true) } }) {
                        PlayoffsPanel(it, games.orEmpty())
                    }
                }
            }
        }
        if (view == StandingsView.RACE) item(key = "course") {
            SpoilerGate("classement") {
                LoadedContent(standings, ::reload) { data ->
                    if (games != null) RacePanel(data, games) else LoadedContent(schedule, ::reload) {}
                }
            }
        }
        val data = standings.data
        if (view == StandingsView.RACE && data != null && games != null) {
            item(key = "progression") {
                SpoilerGate("classement") { ProgressPanel(data, games) }
            }
        }
        item(key = "age") { DataAge(standings) }
    }
}

@Composable
private fun StandingsTable(rows: List<StandingRow>, rank: (StandingRow) -> Int, cutAfter: Int? = null) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val cut = stringResource(R.string.playoff_line)
    val columns = remember(labels) {
        listOf(
            StatColumn<StandingRow>(R.string.col_gp, R.string.a11y_gp) { "${it.games}" },
            StatColumn(R.string.col_pts, R.string.a11y_pts, bold = true) { "${it.points}" },
            StatColumn(R.string.col_w, R.string.a11y_w) { "${it.wins}" },
            StatColumn(R.string.col_l, R.string.a11y_l) { "${it.losses}" },
            StatColumn(R.string.col_otl, R.string.a11y_otl) { "${it.otLosses}" },
            StatColumn(R.string.col_rw, R.string.a11y_rw) { "${it.regulationWins}" },
            StatColumn(R.string.col_diff, R.string.a11y_diff, 52.dp) { labels.signed(it.goalsFor - it.goalsAgainst) },
            StatColumn(R.string.col_home, R.string.a11y_home, 72.dp) { it.homeRecord },
            StatColumn(R.string.col_road, R.string.a11y_road, 72.dp) { it.roadRecord },
            StatColumn(R.string.col_l10, R.string.a11y_l10, 64.dp) { it.last10 },
            StatColumn(R.string.col_streak, R.string.a11y_streak, 52.dp) { labels.streakShort(it.streakCode, it.streakCount) },
        )
    }
    Panel {
        StatTable(
            rows = rows,
            columns = columns,
            leadHeader = stringResource(R.string.col_team),
            leadWidth = 124.dp,
            leadDescription = { labels.ordinal(rank(it)) + ", " + it.fullName },
            lead = { row ->
                Text("${rank(row)}", Modifier.widthIn(min = 20.dp), style = MaterialTheme.typography.bodyMedium)
                TeamBadge(row.team, 28.dp)
                Text(
                    row.team.abbrev,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (row.team.abbrev == MY_TEAM) FontWeight.Bold else FontWeight.SemiBold,
                )
            },
            highlight = { it.team.abbrev == MY_TEAM },
            onClick = { navigator.team(it.team.abbrev) },
            dividerAfter = { index -> if (cutAfter != null && index == cutAfter - 1) cut else null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RacePanel(standings: Standings, games: List<Game>) {
    val race = remember(standings, games) { playoffRace(standings, regularSeasonLength(games)) } ?: return
    val rink = LocalRink.current
    val labels = LocalLabels.current
    Column {
        SectionTitle(stringResource(R.string.race_title))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(
                        when {
                            race.row.clinch == "e" -> R.string.eliminated
                            race.row.clinch != null -> R.string.clinched
                            race.inPlayoffs -> R.string.race_position_in
                            else -> R.string.race_position_out
                        },
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (race.inPlayoffs) rink.blueLine else rink.red,
                )
                val rival = labels.withArticle(race.rival.team.abbrev, race.rival.fullName)
                Text(
                    when {
                        race.gap == 0 && race.inPlayoffs -> stringResource(R.string.race_in_zero, rival)
                        race.gap == 0 -> stringResource(R.string.race_out_zero, rival)
                        race.inPlayoffs -> pluralStringResource(R.plurals.race_in, race.gap, race.gap, rival)
                        else -> pluralStringResource(R.plurals.race_out, race.gap, race.gap, rival)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stat(stringResource(if (race.inPlayoffs) R.string.race_gap_in else R.string.race_gap_out), "${race.gap}")
                    race.remaining?.let { Stat(stringResource(R.string.race_remaining), "$it") }
                    race.projectedPoints?.let {
                        Stat(stringResource(R.string.race_projection), stringResource(R.string.race_projection_value, it))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressPanel(standings: Standings, games: List<Game>) {
    val labels = LocalLabels.current
    val steps = remember(games) { pointsProgress(games) }
    val length = remember(games) { regularSeasonLength(games) } ?: steps.size
    // Rythme de la dernière équipe qualifiée, projeté sur toute la saison.
    val pace = remember(standings, length) {
        val row = standings.rows.firstOrNull { it.team.abbrev == MY_TEAM }
        standings.rows.firstOrNull { it.conference == row?.conference && it.wildcardRank == WILDCARD_SPOTS }
            ?.takeIf { it.games > 0 }?.let { it.points.toFloat() / it.games * length }
    }
    Column {
        SectionTitle(stringResource(R.string.progress_title))
        Panel {
            Column(Modifier.padding(16.dp)) {
                if (steps.isEmpty()) {
                    Text(stringResource(R.string.progress_empty), style = MaterialTheme.typography.bodyMedium)
                } else {
                    val points = steps.map { it.total.toFloat() }
                    val template = stringResource(R.string.progress_point)
                    LineChart(
                        values = points,
                        description = stringResource(R.string.progress_a11y, steps.size, steps.last().total),
                        detail = { i ->
                            template.format(steps[i].gameNumber, labels.shortDate(steps[i].game.date), steps[i].total)
                        },
                        xMax = length,
                        reference = pace?.let { it to stringResource(R.string.progress_pace_cut, Math.round(it)) },
                        xLabel = stringResource(R.string.game),
                    )
                }
            }
        }
    }
}
