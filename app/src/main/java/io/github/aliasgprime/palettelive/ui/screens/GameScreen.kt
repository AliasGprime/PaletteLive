package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.Loaded
import io.github.aliasgprime.palettelive.logic.IceTracker
import io.github.aliasgprime.palettelive.logic.ZoneTime
import io.github.aliasgprime.palettelive.logic.teamStats
import io.github.aliasgprime.palettelive.logic.zoneTime
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlin.math.abs
import kotlinx.coroutines.launch

private enum class GameTab { STATE, SUMMARY, PLAYS }

@Composable
fun GameScreen(gameId: Long) {
    val container = LocalContainer.current
    val repository = container.repository
    val settings = LocalSettings.current
    val labels = LocalLabels.current
    val scope = rememberCoroutineScope()
    val feed = repository.feed(gameId).collect()
    var tab by rememberSaveable { mutableStateOf(GameTab.STATE) }

    val game = feed.data?.game
    val hidden = game != null && settings.hides(game)
    val started = game != null && (game.phase.isLive || game.phase == GamePhase.FINAL || game.phase == GamePhase.SUSPENDED)
    // Les compléments du vrai match révéleraient la suite d'une simulation : on n'en garde que les officiels et les
    // entraîneurs, et les statistiques d'équipe sont recalculées au fil du jeu.
    val real = gameId > 0
    val simulation by repository.simulation.collectAsStateWithLifecycle()
    val summary = if (real) repository.summary(gameId).collect() else Loaded()
    val source = repository.rail(abs(gameId)).collect()
    val rail = if (real) source else {
        val stats = remember(feed.data) { feed.data?.let(::teamStats).orEmpty() }
        Loaded((source.data ?: GameRail()).copy(phase = null, stats = stats, seasonSeries = emptyList()))
    }
    val box = if (real && started) repository.box(gameId).collect() else Loaded()

    val freshGoal = rememberFreshGoal(gameId, feed.data, simulation?.speed.takeIf { !real })
    val tracker = remember(gameId) { IceTracker() }
    val iceTimes = remember(feed.data) { if (real) feed.data?.let(tracker::update).orEmpty() else emptyMap() }

    fun reload() {
        scope.launch { repository.feed(gameId).refresh(force = true) }
        if (real) {
            scope.launch { repository.summary(gameId).refresh(force = true) }
            scope.launch { repository.rail(gameId).refresh(force = true) }
            if (started) scope.launch { repository.box(gameId).refresh(force = true) }
        }
    }

    RefreshableList(refreshing = false, onRefresh = ::reload) {
        item(key = "tableau") {
            LoadedContent(feed, ::reload) { data ->
                RinkCard {
                    Text(
                        listOfNotNull(if (real) labels.gameDayTime(data.game) else stringResource(R.string.simulation), data.game.venue).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalRink.current.onNightMuted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    // Les fiches des équipes ne viennent que du sommaire.
                    val records = summary.data?.game
                    val shown = data.game.copy(
                        home = data.game.home.copy(record = records?.home?.record.takeIf { !started }),
                        away = data.game.away.copy(record = records?.away?.record.takeIf { !started }),
                        series = records?.series,
                    )
                    Scoreboard(shown, hidden, fetchedAt = feed.fetchedAt) { scope.launch { container.settings.reveal(gameId) } }
                    if (!hidden) {
                        labels.series(shown)?.let {
                            Text(it, style = MaterialTheme.typography.titleSmall, color = LocalRink.current.onNightMuted)
                        }
                    }
                    labels.broadcasts(data.game)?.let {
                        Text(
                            it,
                            Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalRink.current.onNightMuted,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (!real && simulation?.gameId != gameId && game != null && game.phase != GamePhase.FINAL) {
            item(key = "arretee") { Message(stringResource(R.string.simulation_stopped)) }
        }
        if (feed.data != null && feed.error != null) item(key = "panne") { DataAge(feed) }
        val data = feed.data
        if (data != null && !hidden) {
            if (started) {
                item(key = "onglets") {
                    ChoiceRow(
                        listOf(
                            GameTab.STATE to stringResource(R.string.tab_state),
                            GameTab.SUMMARY to stringResource(R.string.tab_summary),
                            GameTab.PLAYS to stringResource(R.string.tab_plays),
                        ),
                        tab,
                        { tab = it },
                    )
                }
                when (tab) {
                    GameTab.STATE -> {
                        freshGoal?.let { item(key = "but") { GoalCard(data, it) } }
                        if (data.game.phase.isLive) item(key = "dernier-jeu") { LastPlayPanel(data, feed.fetchedAt) }
                        stateItems(data, box, rail, real, iceTimes)
                    }
                    GameTab.SUMMARY -> summaryItems(data, summary.data?.stars.orEmpty())
                    GameTab.PLAYS -> playItems(data)
                }
            } else {
                item(key = "avant") { Message(stringResource(R.string.game_not_started)) }
            }
            extraItems(data.game, rail.data ?: GameRail(), started)
        }
        if (data != null) item(key = "age") { DataAge(feed) }
    }
}

private fun LazyListScope.summaryItems(feed: GameFeed, stars: List<Star>) {
    val game = feed.game
    if (stars.isNotEmpty()) item(key = "etoiles") { StarsPanel(stars) }
    item(key = "periodes") {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PeriodTable(stringResource(R.string.goals_by_period), game, feed.goalsByPeriod, game.away.score, game.home.score, feed.shootout)
            PeriodTable(stringResource(R.string.shots_by_period), game, feed.shotsByPeriod, null, null, emptyList())
        }
    }
    item(key = "buts") { GoalsPanel(feed) }
    if (feed.shootout.isNotEmpty()) item(key = "barrage") { ShootoutPanel(feed.shootout) }
    item(key = "punitions") { PenaltiesPanel(feed) }
}

@Composable
private fun StarsPanel(stars: List<Star>) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    Column {
        SectionTitle(stringResource(R.string.three_stars))
        Panel {
            stars.sortedBy { it.rank }.forEachIndexed { index, star ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val rank = stringResource(R.string.star_a11y, star.rank)
                Row(
                    Modifier.fillMaxWidth().rowClick { navigator.player(star.playerId) }
                        .semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "★ ${star.rank}",
                        Modifier.clearAndSetSemantics { contentDescription = rank },
                        style = MaterialTheme.typography.titleMedium,
                        color = LocalRink.current.red,
                    )
                    Column(Modifier.weight(1f)) {
                        Text("${star.name} · ${star.team}", style = MaterialTheme.typography.titleMedium)
                        val line = if (star.savePct != null) {
                            stringResource(R.string.star_line_goalie, labels.savePct(star.savePct))
                        } else {
                            stringResource(R.string.star_line_skater, star.goals ?: 0, star.assists ?: 0)
                        }
                        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodTable(
    title: String,
    game: Game,
    counts: List<PeriodCount>,
    awayTotal: Int?,
    homeTotal: Int?,
    shootout: List<ShootoutAttempt>,
) {
    if (counts.isEmpty()) return
    val labels = LocalLabels.current
    Panel {
        Column(Modifier.padding(16.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            val hasShootout = shootout.isNotEmpty()
            val total = stringResource(R.string.total)

            @Composable
            fun line(label: String, cells: List<String>, sum: String, strong: Boolean, spoken: String) = Row(
                Modifier.fillMaxWidth().heightIn(min = 36.dp).clearAndSetSemantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium
                Text(label, Modifier.weight(1.6f), style = style)
                cells.forEach { Text(it, Modifier.weight(1f), style = style, textAlign = TextAlign.Center, maxLines = 1, softWrap = false) }
                Text(sum, Modifier.weight(1.2f), style = style, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
            val so = stringResource(R.string.shootout_short)
            line("", counts.map { labels.periodShort(it.period) } + if (hasShootout) listOf(so) else emptyList(), total, false, "")
            for (side in listOf(game.away, game.home)) {
                val isHome = side === game.home
                val values = counts.map { if (isHome) it.home else it.away }
                val made = shootout.count { it.team == side.team.abbrev && it.scored }
                val sum = (if (isHome) homeTotal else awayTotal) ?: values.sum()
                val spoken = side.team.name + ". " + counts.zip(values).joinToString(". ") { (c, v) -> "${labels.period(c.period)} : $v" } + ". $total : $sum"
                line(side.team.abbrev, values.map { "$it" } + if (hasShootout) listOf("$made") else emptyList(), "$sum", true, spoken)
            }
        }
    }
}

@Composable
private fun GoalsPanel(feed: GameFeed) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val rink = LocalRink.current
    Column {
        SectionTitle(stringResource(R.string.scoring))
        if (feed.goals.isEmpty()) {
            Message(stringResource(R.string.no_goals))
            return
        }
        Panel {
            feed.goals.forEachIndexed { index, goal ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (goal.team == MY_TEAM) rink.mine else MaterialTheme.colorScheme.surfaceContainer)
                        .rowClick(goal.scorerId?.let { { navigator.player(it) } })
                        .semantics(mergeDescendants = true) {}
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.widthIn(min = 52.dp)) {
                        Text(goal.team, style = MaterialTheme.typography.titleMedium)
                        Text("${goal.awayScore}–${goal.homeScore}", style = MaterialTheme.typography.titleMedium, color = rink.red)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(labels.scorer(goal), style = MaterialTheme.typography.titleMedium)
                        val assists = labels.assists(goal)
                        if (assists.isNotEmpty()) Text(assists, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            listOfNotNull(labels.periodShort(goal.period), goal.time, labels.goalNote(goal)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShootoutPanel(attempts: List<ShootoutAttempt>) {
    Column {
        SectionTitle(stringResource(R.string.shootout))
        Panel {
            attempts.forEachIndexed { index, attempt ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(attempt.team, Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.titleMedium)
                    Text(attempt.player.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (attempt.scored) R.string.shootout_scored else R.string.shootout_missed),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (attempt.scored) LocalRink.current.blueLine else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PenaltiesPanel(feed: GameFeed) {
    val labels = LocalLabels.current
    Column {
        SectionTitle(stringResource(R.string.penalties))
        if (feed.penalties.isEmpty()) {
            Message(stringResource(R.string.no_penalties))
            return
        }
        Panel {
            feed.penalties.forEachIndexed { index, penalty ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(penalty.team, Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.weight(1f)) {
                        Text(penalty.player ?: stringResource(R.string.bench_penalty), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                R.string.penalty_line,
                                labels.penalty(penalty.descKey),
                                stringResource(R.string.penalty_minutes, penalty.minutes),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            listOfNotNull(
                                labels.periodShort(penalty.period),
                                penalty.time,
                                penalty.drawnBy?.let { stringResource(R.string.penalty_drawn, it) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.stateItems(feed: GameFeed, box: Loaded<GameBox>, rail: Loaded<GameRail>, real: Boolean, iceTimes: Map<Long, Int>) {
    val game = feed.game
    item(key = "patinoire") { RinkPanel(feed) }
    item(key = "domination") { MomentumPanel(feed) }
    item(key = "stats-equipe") { TeamStatsPanel(feed, rail.data?.stats.orEmpty()) }
    if (game.phase.isLive && game.period?.type != PeriodType.SO) item(key = "sur-la-glace") { OnIcePanel(feed, iceTimes) }
    item(key = "gardiens") { GoalieDuelPanel(feed) }
    // La source ne donne que les statistiques du moment présent, impossibles à rejouer minute par minute.
    if (!real) {
        item(key = "stats-joueurs") { Message(stringResource(R.string.simulation_no_players)) }
        return
    }
    val data = box.data
    if (data == null) {
        item(key = "stats-attente") {
            if (box.error != null) Message(errorText(box.error)) else LoadingBox()
        }
        return
    }
    for (side in listOf(game.away, game.home)) {
        val team = if (side === game.home) data.home else data.away
        item(key = "stats-${side.team.abbrev}") { PlayerStatsPanel(side.team, team) }
    }
}

@Composable
private fun TeamStatsPanel(feed: GameFeed, stats: List<TeamStat>) {
    val game = feed.game
    val zones = remember(feed) { zoneTime(feed.events) }
    val labels = LocalLabels.current
    val rink = LocalRink.current
    Column {
        SectionTitle(stringResource(R.string.team_stats))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(game.away.team.abbrev, style = MaterialTheme.typography.titleMedium)
                    Text(game.home.team.abbrev, style = MaterialTheme.typography.titleMedium)
                }
                ZoneTimeRow(game, zones)
                for (stat in stats) {
                    val name = labels.teamStat(stat.category) ?: continue
                    val percent = stat.category == "faceoffWinningPctg"
                    fun shown(raw: String) = if (percent) raw.toDoubleOrNull()?.let(labels::percent) ?: raw else raw
                    fun number(raw: String) = raw.substringBefore('/').toFloatOrNull() ?: 0f
                    val away = number(stat.away)
                    val home = number(stat.home)
                    val spoken = "$name. ${game.away.team.name} : ${shown(stat.away)}. ${game.home.team.name} : ${shown(stat.home)}"
                    Column(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(shown(stat.away), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(name, Modifier.weight(2f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            Text(shown(stat.home), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                        }
                        val sum = away + home
                        if (sum > 0) {
                            Row(Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.small), Arrangement.spacedBy(2.dp)) {
                                val mineAway = game.away.team.abbrev == MY_TEAM
                                if (away > 0) Box(Modifier.weight(away).fillMaxHeight().background(if (mineAway) rink.red else rink.blueLine))
                                if (home > 0) Box(Modifier.weight(home).fillMaxHeight().background(if (mineAway) rink.blueLine else rink.red))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Où la rondelle s'est trouvée : zone du visiteur, centre, zone de l'équipe locale. */
@Composable
private fun ZoneTimeRow(game: Game, zones: ZoneTime?) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    val title = stringResource(R.string.zone_time)
    val names = listOf(
        stringResource(R.string.zone_of, labels.ofTeam(game.away.team.abbrev, game.away.team.name)),
        stringResource(R.string.zone_neutral),
        stringResource(R.string.zone_of, labels.ofTeam(game.home.team.abbrev, game.home.team.name)),
    )
    val values = zones?.let { listOf(it.away, it.neutral, it.home) }
    val spoken = values?.let { v -> title + ". " + names.zip(v).joinToString(". ") { (n, p) -> "$n : ${labels.percent(p)}" } }
    Column(if (spoken == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Text(title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        if (values == null) {
            Text(
                stringResource(R.string.zone_time_wait),
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            return@Column
        }
        val aligns = listOf(TextAlign.Start, TextAlign.Center, TextAlign.End)
        Row(Modifier.fillMaxWidth()) {
            for (i in 0..2) {
                Column(Modifier.weight(1f)) {
                    Text(labels.percent(values[i]), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = aligns[i])
                    Text(names[i], Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, textAlign = aligns[i])
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val awayColor = if (game.redTeam == game.away.team.abbrev) rink.red else rink.blueLine
        val homeColor = if (game.redTeam == game.home.team.abbrev) rink.red else rink.blueLine
        Row(Modifier.fillMaxWidth().height(10.dp).clip(MaterialTheme.shapes.small), Arrangement.spacedBy(2.dp)) {
            for ((value, color) in values.zip(listOf(awayColor, MaterialTheme.colorScheme.outline, homeColor))) {
                if (value > 0) Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(color))
            }
        }
    }
}

@Composable
private fun PlayerStatsPanel(team: Team, box: TeamBox) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val skaters = remember(box) { box.skaters.sortedWith(compareByDescending<SkaterLine> { it.points }.thenByDescending { it.goals }.thenByDescending { it.toi.padStart(5, '0') }) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(team.name)
        Panel {
            StatTable(
                rows = skaters,
                columns = remember(labels) {
                    listOf(
                        StatColumn<SkaterLine>(R.string.col_g, R.string.a11y_g) { "${it.goals}" },
                        StatColumn(R.string.col_a, R.string.a11y_a) { "${it.assists}" },
                        StatColumn(R.string.col_pts, R.string.a11y_pts, bold = true) { "${it.points}" },
                        StatColumn(R.string.col_pm, R.string.a11y_pm) { labels.signed(it.plusMinus) },
                        StatColumn(R.string.col_sog, R.string.a11y_sog) { "${it.shots}" },
                        StatColumn(R.string.col_hits, R.string.a11y_hits) { "${it.hits}" },
                        StatColumn(R.string.col_blocks, R.string.a11y_blocks) { "${it.blocks}" },
                        StatColumn(R.string.col_pim, R.string.a11y_pim) { "${it.pim}" },
                        StatColumn(R.string.col_toi, R.string.a11y_toi, 60.dp) { it.toi },
                    )
                },
                leadHeader = stringResource(R.string.skaters),
                leadWidth = 148.dp,
                leadDescription = { it.name },
                lead = { Text(it.name, style = MaterialTheme.typography.titleSmall, maxLines = 2) },
                onClick = { navigator.player(it.id) },
            )
        }
        val goalies = box.goalies.filter { it.shotsAgainst > 0 || it.starter }
        if (goalies.isNotEmpty()) {
            Panel {
                StatTable(
                    rows = goalies,
                    columns = remember(labels) {
                        listOf(
                            StatColumn<GoalieLine>(R.string.col_saves, R.string.a11y_saves) { "${it.saves}" },
                            StatColumn(R.string.col_sa, R.string.a11y_sa) { "${it.shotsAgainst}" },
                            StatColumn(R.string.col_ga, R.string.a11y_ga) { "${it.goalsAgainst}" },
                            StatColumn(R.string.col_svp, R.string.a11y_svp, 56.dp, bold = true) { labels.savePct(it.savePct) },
                            StatColumn(R.string.col_toi, R.string.a11y_toi, 60.dp) { it.toi },
                        )
                    },
                    leadHeader = stringResource(R.string.goalies),
                    leadWidth = 148.dp,
                    leadDescription = { it.name },
                    lead = { Text(it.name, style = MaterialTheme.typography.titleSmall, maxLines = 2) },
                    onClick = { navigator.player(it.id) },
                )
            }
        }
    }
}

private val HIGHLIGHTS = setOf("goal", "penalty", "period-start", "period-end", "game-end", "shootout-complete")

private fun LazyListScope.playItems(feed: GameFeed) {
    item(key = "fil") { PlayList(feed) }
}

@Composable
private fun PlayList(feed: GameFeed) {
    val labels = LocalLabels.current
    var all by rememberSaveable { mutableStateOf(false) }
    val events = remember(feed, all) {
        feed.events.asReversed().filter { all || it.kind in HIGHLIGHTS || it.reason?.startsWith("chlg") == true }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceRow(
            listOf(false to stringResource(R.string.highlights_only), true to stringResource(R.string.all_plays)),
            all,
            { all = it },
        )
        Panel {
            events.forEachIndexed { index, event ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val strong = event.kind in HIGHLIGHTS
                Row(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.widthIn(min = 52.dp)) {
                        Text(event.time, style = MaterialTheme.typography.titleSmall)
                        Text(
                            labels.periodShort(event.period),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOfNotNull(labels.event(event.kind), event.team).joinToString(" · "),
                            style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                            color = if (event.kind == "goal") LocalRink.current.red else MaterialTheme.colorScheme.onSurface,
                        )
                        val reason = when (event.kind) {
                            "penalty" -> event.reason?.let(labels::penalty)
                            "stoppage" -> event.reason?.let(labels::stoppage)
                            else -> null
                        }
                        val detail = listOfNotNull(
                            if (event.kind == "penalty" && event.player != null && event.otherPlayer != null) {
                                stringResource(R.string.ev_penalty_players, event.player, event.otherPlayer)
                            } else {
                                listOfNotNull(event.player, event.otherPlayer).joinToString(", ").ifBlank { null }
                            },
                            reason,
                        ).joinToString(" · ")
                        if (detail.isNotEmpty()) {
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.extraItems(game: Game, rail: GameRail, started: Boolean) {
    // Ce point d'accès ne donne que les codes : on reprend les noms du match affiché.
    fun named(side: Side) = listOf(game.home, game.away).firstOrNull { it.team.abbrev == side.team.abbrev }
        ?.let { side.copy(team = it.team) } ?: side
    val series = rail.seasonSeries.filter { it.id != game.id }.map { it.copy(home = named(it.home), away = named(it.away)) }
    if (series.isNotEmpty()) {
        item(key = "duels") {
            Column {
                SectionTitle(stringResource(R.string.season_series))
                Panel {
                    series.forEachIndexed { index, other ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val mine = if (other.involves(MY_TEAM)) MY_TEAM else other.home.team.abbrev
                        GameRow(other, mine)
                    }
                }
            }
        }
    }
    if (started) item(key = "paris") { BetsPanel(game) }
    val hasOfficials = rail.referees.isNotEmpty() || (rail.homeCoach != null && rail.awayCoach != null)
    if (hasOfficials) {
        item(key = "officiels") {
            Column {
                SectionTitle(stringResource(R.string.officials))
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val lines = listOfNotNull(
                            rail.referees.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.referees, it.joinToString(", ")) },
                            rail.linesmen.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.linesmen, it.joinToString(", ")) },
                            if (rail.awayCoach != null && rail.homeCoach != null) {
                                stringResource(R.string.coaches, rail.awayCoach, game.away.team.abbrev, rail.homeCoach, game.home.team.abbrev)
                            } else {
                                null
                            },
                            rail.awayScratches.takeIf { it.isNotEmpty() }?.let {
                                stringResource(R.string.scratches, game.away.team.abbrev, it.joinToString(", "))
                            },
                            rail.homeScratches.takeIf { it.isNotEmpty() }?.let {
                                stringResource(R.string.scratches, game.home.team.abbrev, it.joinToString(", "))
                            },
                        )
                        lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
}
