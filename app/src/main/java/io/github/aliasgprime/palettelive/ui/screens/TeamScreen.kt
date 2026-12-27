package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.launch

private enum class TeamView { GAMES, ROSTER, STATS, INJURED, MOVES, PROSPECTS }

const val OFFICIAL_SITE = "https://www.nhl.com/fr/canadiens/"

/** Formation et statistiques d'une équipe. Les blessés et les transactions ne concernent que les Canadiens. */
@Composable
fun TeamScreen(team: String = MY_TEAM) {
    val repository = LocalContainer.current.repository
    val scope = rememberCoroutineScope()
    val mine = team == MY_TEAM
    var view by rememberSaveable { mutableStateOf(if (mine) TeamView.ROSTER else TeamView.GAMES) }
    val resource = when (view) {
        TeamView.GAMES -> repository.schedule(team)
        TeamView.ROSTER -> repository.roster(team)
        TeamView.STATS -> repository.clubStats(team)
        TeamView.INJURED -> repository.injuries()
        TeamView.MOVES -> repository.transactions()
        TeamView.PROSPECTS -> repository.prospects(team)
    }
    val loaded = key(resource) { resource.collect() }
    val reload: () -> Unit = { scope.launch { resource.refresh(force = true) } }

    Column {
        if (!mine) TeamHeader(team)
        ChoiceRow(
            listOfNotNull(
                (TeamView.GAMES to stringResource(R.string.team_games)).takeIf { !mine },
                TeamView.ROSTER to stringResource(R.string.team_roster),
                TeamView.STATS to stringResource(R.string.tab_stats),
                (TeamView.INJURED to stringResource(R.string.team_injured)).takeIf { mine },
                (TeamView.MOVES to stringResource(R.string.team_moves)).takeIf { mine },
                TeamView.PROSPECTS to stringResource(R.string.team_prospects),
            ),
            view,
            { view = it },
            Modifier.padding(horizontal = 16.dp),
        )
        if (view == TeamView.GAMES) GamesScreen(team) else key(view) {
            RefreshableList(refreshing = loaded.loading && loaded.data != null, onRefresh = reload) {
                when (view) {
                    TeamView.GAMES -> Unit
                    TeamView.ROSTER -> item(key = "formation") {
                        LoadedContent(repository.roster(team).collect(), reload) { RosterPanels(it, R.string.roster_empty) }
                    }
                    TeamView.PROSPECTS -> item(key = "espoirs") {
                        LoadedContent(repository.prospects(team).collect(), reload) { RosterPanels(it, R.string.prospects_empty) }
                    }
                    TeamView.STATS -> item(key = "stats") {
                        SpoilerGate("stats") { LoadedContent(repository.clubStats(team).collect(), reload) { StatsPanels(it) } }
                    }
                    TeamView.INJURED -> officialFallback(loaded.data == null && loaded.error != null) {
                        LoadedContent(repository.injuries().collect(), reload) { InjuredPanel(it) }
                    }
                    TeamView.MOVES -> officialFallback(loaded.data == null && loaded.error != null) {
                        LoadedContent(repository.transactions().collect(), reload) { MovesPanel(it) }
                    }
                }
                item(key = "age") { DataAge(loaded) }
            }
        }
    }
}

/** Nom et fiche d'une autre équipe, tirés du classement. */
@Composable
private fun TeamHeader(team: String) {
    val labels = LocalLabels.current
    val row = LocalContainer.current.repository.standings().collect().data?.rows?.firstOrNull { it.team.abbrev == team } ?: return
    val hidden = LocalSettings.current.hideScores && !LocalSpoilers.current.isShown("classement")
    LinkRow(
        title = row.fullName,
        detail = if (hidden) null else listOf(
            stringResource(R.string.rank_division, labels.ordinal(row.divisionRank), labels.division(row.divisionName)),
            row.record,
        ).joinToString(" · "),
        lead = { TeamBadge(row.team, 44.dp) },
    )
}

/** Quand la source est en panne et que rien n'a jamais été reçu, on propose le site officiel. */
private fun LazyListScope.officialFallback(failed: Boolean, content: @Composable () -> Unit) {
    item(key = "contenu") { content() }
    item(key = "officiel") {
        val navigator = LocalNavigator.current
        Column {
            if (!failed) {
                Text(
                    stringResource(R.string.espn_credit),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = { navigator.web(OFFICIAL_SITE) }) { Text(stringResource(R.string.official_site)) }
        }
    }
}

@Composable
private fun RosterPanels(players: List<RosterPlayer>, empty: Int) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    if (players.isEmpty()) return Message(stringResource(empty))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((title, group) in listOf(
            R.string.forwards to players.filter { it.position != "D" && it.position != "G" },
            R.string.defensemen to players.filter { it.position == "D" },
            R.string.goalies to players.filter { it.position == "G" },
        )) {
            if (group.isEmpty()) continue
            SectionTitle(stringResource(title))
            Panel {
                group.sortedBy { it.number ?: Int.MAX_VALUE }.forEachIndexed { index, player ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LinkRow(
                        title = player.name,
                        detail = listOfNotNull(labels.position(player.position), player.birthDate?.let(labels::years)).joinToString(" · "),
                        onClick = { navigator.player(player.id) },
                        lead = { PlayerPhoto(player.name, player.headshot, 44.dp) },
                        end = player.number?.let { n ->
                            { Text("$n", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        },
                    )
                }
            }
        }
    }
}

private class Sortable<T>(val column: StatColumn<T>, val ascending: Boolean = false, val key: (T) -> Double)

@Composable
private fun <T> SortableTable(rows: List<T>, columns: List<Sortable<T>>, initial: Int, lead: Int, name: (T) -> String, id: (T) -> Long) {
    val navigator = LocalNavigator.current
    var sorted by rememberSaveable { mutableIntStateOf(initial) }
    val ordered = remember(rows, sorted, columns) {
        val by = columns[sorted]
        rows.sortedWith((if (by.ascending) compareBy(by.key) else compareByDescending(by.key)).thenBy(name))
    }
    Panel {
        StatTable(
            rows = ordered,
            columns = remember(columns) { columns.map { it.column } },
            leadHeader = stringResource(lead),
            leadWidth = 148.dp,
            leadDescription = name,
            lead = { Text(name(it), style = MaterialTheme.typography.titleSmall, maxLines = 2) },
            sorted = sorted,
            onSort = { sorted = it },
            onClick = { navigator.player(id(it)) },
        )
    }
}

@Composable
private fun StatsPanels(stats: ClubStats) {
    val labels = LocalLabels.current
    if (stats.skaters.isEmpty() && stats.goalies.isEmpty()) return Message(stringResource(R.string.stats_empty))
    val skaters = remember(labels) {
        listOf(
            Sortable(StatColumn<SkaterStats>(R.string.col_gp, R.string.a11y_gp) { "${it.games}" }) { it.games.toDouble() },
            Sortable(StatColumn(R.string.col_g, R.string.a11y_g) { "${it.goals}" }) { it.goals.toDouble() },
            Sortable(StatColumn(R.string.col_a, R.string.a11y_a) { "${it.assists}" }) { it.assists.toDouble() },
            Sortable(StatColumn(R.string.col_pts, R.string.a11y_pts, 52.dp) { "${it.points}" }) { it.points.toDouble() },
            Sortable(StatColumn(R.string.col_pm, R.string.a11y_pm, 52.dp) { labels.signed(it.plusMinus) }) { it.plusMinus.toDouble() },
            Sortable(StatColumn(R.string.col_ppg, R.string.a11y_ppg, 52.dp) { "${it.ppGoals}" }) { it.ppGoals.toDouble() },
            Sortable(StatColumn(R.string.col_pim, R.string.a11y_pim, 52.dp) { "${it.pim}" }) { it.pim.toDouble() },
            Sortable(StatColumn(R.string.col_sog, R.string.a11y_sog) { "${it.shots}" }) { it.shots.toDouble() },
            Sortable(StatColumn(R.string.col_spct, R.string.a11y_spct, 60.dp) { labels.decimal(it.shootingPct * 100, 1) }) { it.shootingPct },
            Sortable(StatColumn(R.string.col_toi, R.string.a11y_toi, 60.dp) { labels.toi(it.avgToiSeconds) }) { it.avgToiSeconds.toDouble() },
        )
    }
    val goalies = remember(labels) {
        listOf(
            Sortable(StatColumn<GoalieStats>(R.string.col_gp, R.string.a11y_gp) { "${it.games}" }) { it.games.toDouble() },
            Sortable(StatColumn(R.string.col_w, R.string.a11y_w) { "${it.wins}" }) { it.wins.toDouble() },
            Sortable(StatColumn(R.string.col_l, R.string.a11y_l) { "${it.losses}" }) { it.losses.toDouble() },
            Sortable(StatColumn(R.string.col_otl, R.string.a11y_otl) { "${it.otLosses}" }) { it.otLosses.toDouble() },
            Sortable(StatColumn(R.string.col_gaa, R.string.a11y_gaa, 60.dp) { labels.decimal(it.gaa, 2) }, ascending = true) { it.gaa },
            Sortable(StatColumn(R.string.col_svp, R.string.a11y_svp, 60.dp) { labels.savePct(it.savePct) }) { it.savePct },
            Sortable(StatColumn(R.string.col_so, R.string.a11y_so) { "${it.shutouts}" }) { it.shutouts.toDouble() },
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(
                if (stats.type == GameType.PLAYOFF) R.string.stats_season_playoffs else R.string.stats_season,
                labels.season(stats.season),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LeadersPanel(stats)
        SectionTitle(stringResource(R.string.skaters))
        Text(
            stringResource(R.string.sort_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SortableTable(stats.skaters, skaters, 3, R.string.col_player, { it.name }, { it.id })
        SectionTitle(stringResource(R.string.goalies))
        SortableTable(stats.goalies, goalies, 1, R.string.col_player, { it.name }, { it.id })
    }
}

@Composable
private fun LeadersPanel(stats: ClubStats) {
    val labels = LocalLabels.current
    val categories = remember(stats) {
        listOf(
            R.string.a11y_pts to leaders(stats, 3, { it.points }, 0).map { Triple(it.id, it.name to it.headshot, "${it.points}") },
            R.string.a11y_g to leaders(stats, 3, { it.goals }, 0).map { Triple(it.id, it.name to it.headshot, "${it.goals}") },
            R.string.a11y_a to leaders(stats, 3, { it.assists }, 0).map { Triple(it.id, it.name to it.headshot, "${it.assists}") },
            R.string.a11y_svp to rankedGoalies(stats).take(2).map { Triple(it.id, it.name to it.headshot, labels.savePct(it.savePct)) },
        )
    }
    val navigator = LocalNavigator.current
    SectionTitle(stringResource(R.string.leaders))
    if (categories.all { it.second.isEmpty() }) return Message(stringResource(R.string.leaders_empty))
    for ((title, list) in categories) {
        if (list.isEmpty()) continue
        Panel {
            Text(
                stringResource(title),
                Modifier.padding(start = 14.dp, top = 12.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            list.forEachIndexed { index, (id, player, value) ->
                val first = index == 0
                Row(
                    Modifier.fillMaxWidth().rowClick { navigator.player(id) }
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PlayerPhoto(player.first, player.second, if (first) 52.dp else 32.dp)
                    Text(
                        player.first,
                        Modifier.weight(1f),
                        style = if (first) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        value,
                        style = if (first) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun InjuredPanel(injuries: List<Injury>) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    if (injuries.isEmpty()) return Message(stringResource(R.string.injured_none))
    val roster = LocalContainer.current.repository.roster().collect().data
    val byName = remember(roster) { roster.orEmpty().associateBy { nameKey(it.name) } }
    val today = java.time.LocalDate.now().toString()
    Panel {
        injuries.forEachIndexed { index, injury ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val player = byName[nameKey(injury.player)]
            LinkRow(
                title = injury.player,
                detail = listOfNotNull(
                    listOfNotNull(labels.injuryStatus(injury.status), labels.bodyPart(injury)).joinToString(" · "),
                    // Une date déjà passée n'apprend plus rien.
                    injury.returnDate?.takeIf { it > today }?.let { stringResource(R.string.injured_return, labels.shortDate(it)) },
                    injury.updated?.let { stringResource(R.string.injured_updated, labels.shortInstant(it)) },
                ).joinToString("\n"),
                onClick = player?.let { { navigator.player(it.id) } },
                lead = { PlayerPhoto(injury.player, player?.headshot, 44.dp) },
            )
        }
    }
}

@Composable
private fun MovesPanel(transactions: List<Transaction>) {
    val labels = LocalLabels.current
    if (transactions.isEmpty()) return Message(stringResource(R.string.moves_none))
    val moves = remember(transactions) {
        transactions.sortedByDescending { it.date }.flatMap { t -> parseMoves(t.description).map { Triple(t.date, it.first, it.second) } }
    }
    Panel {
        moves.forEachIndexed { index, (date, original, move) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (move == null) {
                LinkRow(stringResource(R.string.move_original, original), labels.shortDate(date))
            } else {
                LinkRow(
                    title = move.people.joinToString(", ") { it.name },
                    detail = listOfNotNull(labels.move(move.kind), labels.moveDetail(move), labels.shortDate(date)).joinToString(" · "),
                )
            }
        }
    }
}
