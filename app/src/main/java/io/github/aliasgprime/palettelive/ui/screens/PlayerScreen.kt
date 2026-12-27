package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.cumulativePoints
import io.github.aliasgprime.palettelive.logic.runningSavePct
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlinx.coroutines.launch

private const val LAST_GAMES = 10

@Composable
fun PlayerScreen(id: Long) {
    val repository = LocalContainer.current.repository
    val labels = LocalLabels.current
    val scope = rememberCoroutineScope()
    val player = repository.player(id).collect()
    val log = repository.gameLog(id).collect()

    val hidden = LocalSettings.current.hideScores && !LocalSpoilers.current.isShown("stats")

    fun reload() {
        scope.launch { repository.player(id).refresh(force = true) }
        scope.launch { repository.gameLog(id).refresh(force = true) }
    }

    RefreshableList(refreshing = player.loading && player.data != null, onRefresh = ::reload) {
        item(key = "fiche") { LoadedContent(player, ::reload) { PlayerCard(it) } }
        val data = player.data ?: return@RefreshableList
        item(key = "stats") {
            SpoilerGate("stats") { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val season = data.seasonStats
                if (season != null && data.season != null) {
                    LinePanel(stringResource(R.string.player_season, labels.season(data.season)), season, data.isGoalie)
                }
                if (data.career != null && data.career.games > 0) {
                    LinePanel(stringResource(R.string.player_career), data.career, data.isGoalie)
                } else if (season == null) {
                    Message(stringResource(R.string.player_no_stats))
                }
                data.careerPlayoffs?.takeIf { it.games > 0 }?.let {
                    LinePanel(stringResource(R.string.player_career_playoffs), it, data.isGoalie)
                }
            } }
        }
        if (data.season != null && !hidden) item(key = "matchs") {
            LoadedContent(log, ::reload) { entries ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (entries.entries.isEmpty()) {
                            Message(stringResource(R.string.player_no_games))
                        } else {
                            PlayerChart(entries.entries, data.isGoalie)
                            LogPanel(entries.entries.take(LAST_GAMES), data.isGoalie)
                        }
                    }
                }
        }
        if (data.seasons.isNotEmpty() && !hidden) item(key = "saisons") { SeasonsPanel(data) }
        item(key = "age") { DataAge(player) }
    }
}

@Composable
private fun PlayerCard(player: Player) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RinkCard {
            PlayerPhoto(player.name, player.headshot, 112.dp)
            Spacer(Modifier.height(12.dp))
            Text(
                player.name,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                listOfNotNull(
                    player.number?.let { stringResource(R.string.number, it) },
                    labels.position(player.position),
                    player.teamName,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                color = rink.onNightMuted,
                textAlign = TextAlign.Center,
            )
        }
        SectionTitle(stringResource(R.string.player_info))
        Panel {
            val lines = listOfNotNull(
                player.birthDate?.let {
                    R.string.player_born to listOfNotNull(
                        listOfNotNull(labels.fullDate(it), labels.years(it)).joinToString(" · "), player.birthPlace,
                    ).joinToString("\n")
                },
                player.heightCm?.let { R.string.player_height to labels.height(it) },
                player.weightKg?.let { R.string.player_weight to labels.weight(it) },
                when (player.shoots) {
                    "L" -> stringResource(R.string.side_left)
                    "R" -> stringResource(R.string.side_right)
                    else -> null
                }?.let { (if (player.isGoalie) R.string.player_catches else R.string.player_shoots) to it },
                player.draft?.let {
                    R.string.player_draft to
                        stringResource(R.string.player_draft_value, it.year, labels.ordinal(it.round), labels.ordinal(it.overall), it.team)
                },
            )
            lines.forEachIndexed { index, (label, value) ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(label),
                        Modifier.weight(0.36f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(value, Modifier.weight(0.64f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinePanel(title: String, line: StatLine, goalie: Boolean) {
    val labels = LocalLabels.current
    Column {
        SectionTitle(title)
        Panel {
            FlowRow(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Stat(stringResource(R.string.a11y_gp), "${line.games}")
                if (goalie) {
                    Stat(stringResource(R.string.record), "${line.wins}-${line.losses}-${line.otLosses}")
                    Stat(stringResource(R.string.a11y_gaa), labels.gaa(line.gaa))
                    Stat(stringResource(R.string.a11y_svp), labels.savePct(line.savePct))
                    Stat(stringResource(R.string.a11y_so), "${line.shutouts}")
                } else {
                    Stat(stringResource(R.string.a11y_g), "${line.goals}")
                    Stat(stringResource(R.string.a11y_a), "${line.assists}")
                    Stat(stringResource(R.string.a11y_pts), "${line.points}")
                    Stat(stringResource(R.string.a11y_pm), labels.signed(line.plusMinus))
                }
            }
        }
    }
}

@Composable
private fun PlayerChart(entries: List<LogEntry>, goalie: Boolean) {
    val labels = LocalLabels.current
    val template = stringResource(R.string.progress_point)
    Column {
        if (goalie) {
            val steps = remember(entries) { runningSavePct(entries) }
            if (steps.size < 2) return@Column
            val values = remember(steps) { steps.map { it.second.toFloat() } }
            SectionTitle(stringResource(R.string.player_chart_goalie))
            Panel {
                LineChart(
                    values = values,
                    description = stringResource(R.string.player_chart_goalie_a11y, labels.savePct(steps.last().second), steps.size),
                    detail = { i -> labels.shortDate(steps[i].first.date) + " : " + labels.savePct(steps[i].second) },
                    modifier = Modifier.padding(16.dp),
                    minY = (kotlin.math.floor((values.min() - 0.005f) * 50) / 50),
                    format = { labels.savePct(it.toDouble()) },
                    xLabel = stringResource(R.string.game),
                )
            }
        } else {
            val steps = remember(entries) { cumulativePoints(entries) }
            if (steps.size < 2) return@Column
            SectionTitle(stringResource(R.string.player_chart))
            Panel {
                LineChart(
                    values = remember(steps) { steps.map { it.second.toFloat() } },
                    description = stringResource(R.string.player_chart_a11y, "${steps.last().second}", steps.size),
                    detail = { i -> template.format(i + 1, labels.shortDate(steps[i].first.date), steps[i].second) },
                    modifier = Modifier.padding(16.dp),
                    xLabel = stringResource(R.string.game),
                )
            }
        }
    }
}

@Composable
private fun LogPanel(entries: List<LogEntry>, goalie: Boolean) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val home = stringResource(R.string.log_home)
    val away = stringResource(R.string.log_away)
    fun opponent(e: LogEntry) = (if (e.home) home else away).format(e.opponent)
    Column {
        SectionTitle(stringResource(R.string.player_last_games))
        Panel {
            StatTable(
                rows = entries,
                columns = remember(labels, goalie) {
                    if (goalie) {
                        listOf(
                            StatColumn<LogEntry>(R.string.col_dec, R.string.a11y_dec, 48.dp, bold = true) { labels.decision(it.decision) },
                            StatColumn(R.string.col_sa, R.string.a11y_sa) { it.shotsAgainst?.toString() ?: "–" },
                            StatColumn(R.string.col_ga, R.string.a11y_ga) { it.goalsAgainst?.toString() ?: "–" },
                            StatColumn(R.string.col_svp, R.string.a11y_svp, 56.dp) { labels.savePct(it.savePct) },
                            StatColumn(R.string.col_toi, R.string.a11y_toi, 60.dp) { it.toi },
                        )
                    } else {
                        listOf(
                            StatColumn(R.string.col_g, R.string.a11y_g) { "${it.goals}" },
                            StatColumn(R.string.col_a, R.string.a11y_a) { "${it.assists}" },
                            StatColumn(R.string.col_pts, R.string.a11y_pts, bold = true) { "${it.points}" },
                            StatColumn(R.string.col_pm, R.string.a11y_pm) { labels.signed(it.plusMinus) },
                            StatColumn(R.string.col_sog, R.string.a11y_sog) { "${it.shots}" },
                            StatColumn(R.string.col_toi, R.string.a11y_toi, 60.dp) { it.toi },
                        )
                    }
                },
                leadHeader = stringResource(R.string.col_game),
                leadWidth = 116.dp,
                leadDescription = { labels.shortDate(it.date) + ", " + opponent(it) },
                lead = {
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(opponent(it), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            labels.shortDate(it.date),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                onClick = { navigator.game(it.gameId) },
            )
        }
    }
}

@Composable
private fun SeasonsPanel(player: Player) {
    val labels = LocalLabels.current
    Column {
        SectionTitle(stringResource(R.string.player_by_season))
        Panel {
            StatTable(
                rows = player.seasons,
                columns = remember(labels, player.isGoalie) {
                    val games = StatColumn<SeasonLine>(R.string.col_gp, R.string.a11y_gp) { "${it.stats.games}" }
                    if (player.isGoalie) {
                        listOf(
                            games,
                            StatColumn(R.string.col_w, R.string.a11y_w) { "${it.stats.wins}" },
                            StatColumn(R.string.col_l, R.string.a11y_l) { "${it.stats.losses}" },
                            StatColumn(R.string.col_otl, R.string.a11y_otl) { "${it.stats.otLosses}" },
                            StatColumn(R.string.col_gaa, R.string.a11y_gaa, 56.dp) { labels.gaa(it.stats.gaa) },
                            StatColumn(R.string.col_svp, R.string.a11y_svp, 56.dp) { labels.savePct(it.stats.savePct) },
                            StatColumn(R.string.col_so, R.string.a11y_so) { "${it.stats.shutouts}" },
                        )
                    } else {
                        listOf(
                            games,
                            StatColumn(R.string.col_g, R.string.a11y_g) { "${it.stats.goals}" },
                            StatColumn(R.string.col_a, R.string.a11y_a) { "${it.stats.assists}" },
                            StatColumn(R.string.col_pts, R.string.a11y_pts, bold = true) { "${it.stats.points}" },
                            StatColumn(R.string.col_pm, R.string.a11y_pm) { labels.signed(it.stats.plusMinus) },
                            StatColumn(R.string.col_pim, R.string.a11y_pim) { "${it.stats.pim}" },
                            StatColumn(R.string.col_sog, R.string.a11y_sog, 52.dp) { "${it.stats.shots}" },
                        )
                    }
                },
                leadHeader = stringResource(R.string.col_season),
                leadWidth = 128.dp,
                leadDescription = { labels.season(it.season) + ", " + it.team },
                lead = {
                    Column {
                        Text(labels.season(it.season), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        Text(
                            it.team,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
            )
        }
    }
}
