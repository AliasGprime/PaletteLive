package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlinx.coroutines.delay

/** But à montrer en grand pendant une minute, ou un peu moins dans une simulation rapide. */
@Composable
fun rememberFreshGoal(gameId: Long, feed: GameFeed?, speed: Int?): Goal? {
    val known = remember(gameId) { arrayOfNulls<Set<Int>>(1) }
    var shown by remember(gameId) { mutableStateOf<Int?>(null) }
    val ids = feed?.goals?.map { it.eventId }
    LaunchedEffect(gameId, ids) {
        if (feed == null || ids == null) return@LaunchedEffect
        val fresh = freshGoal(known[0], feed, maxOf(180, (speed ?: 1) * 5))
        known[0] = ids.toSet()
        if (fresh != null) shown = fresh.eventId
    }
    LaunchedEffect(shown) {
        if (shown == null) return@LaunchedEffect
        delay(maxOf(60_000L / (speed ?: 1), 8_000L))
        shown = null
    }
    // Un but refusé disparaît du fil, donc de l'écran.
    return feed?.goals?.lastOrNull { it.eventId == shown }
}

@Composable
fun GoalCard(feed: GameFeed, goal: Goal) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val rink = LocalRink.current
    val game = feed.game
    val team = (if (game.home.team.abbrev == goal.team) game.home else game.away).team
    val event = feed.events.firstOrNull { it.eventId == goal.eventId && it.spot != null }
    RinkCard(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        goal.scorerId?.let { { navigator.player(it) } },
    ) {
        Text(
            stringResource(R.string.goal_card_title, labels.ofTeam(team.abbrev, team.name)),
            style = MaterialTheme.typography.headlineMedium,
            color = rink.onNightRed,
            textAlign = TextAlign.Center,
        )
        Text(labels.scorer(goal), style = MaterialTheme.typography.headlineSmall, color = rink.onNight, textAlign = TextAlign.Center)
        val assists = labels.assists(goal)
        if (assists.isNotEmpty()) Text(assists, style = MaterialTheme.typography.bodyLarge, color = rink.onNight, textAlign = TextAlign.Center)
        Text(
            listOfNotNull(
                labels.periodShort(goal.period),
                goal.time,
                stringResource(R.string.goal_card_score, game.away.team.abbrev, goal.awayScore, game.home.team.abbrev, goal.homeScore),
                labels.goalNote(goal),
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = rink.onNightMuted,
            textAlign = TextAlign.Center,
        )
        if (event != null) {
            Spacer(Modifier.height(10.dp))
            RinkMap(game, listOf(event), "", Modifier.widthIn(max = 360.dp))
        }
    }
}

/** Dernier événement connu. Son âge n'avance que si l'horloge du match tourne. */
@Composable
fun LastPlayPanel(feed: GameFeed, fetchedAt: Long?) {
    val play = lastPlay(feed) ?: return
    val labels = LocalLabels.current
    val game = feed.game
    val now = rememberNow(1_000)
    val running = game.phase == GamePhase.LIVE && game.clock?.running == true
    val since = if (running) secondsSince(feed, play.period, play.time) else null
    // Une simulation est relue chaque seconde, et son temps ne suit pas celui de la montre.
    val waited = if (game.id < 0 || fetchedAt == null) 0 else ((now - fetchedAt) / 1000).toInt().coerceIn(0, 60)
    val age = since?.let { it + waited }?.let {
        if (it < 60) stringResource(R.string.play_seconds_ago, it) else stringResource(R.string.play_minutes_ago, it / 60)
    }
    Panel {
        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                val style = MaterialTheme.typography.bodySmall
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Text(stringResource(R.string.last_play), style = style, color = muted)
                Text(listOfNotNull(labels.periodShort(play.period), play.time, age).joinToString(" · "), style = style, color = muted)
            }
            Spacer(Modifier.height(4.dp))
            Crossfade(play, label = "dernier jeu") { shown ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    Arrangement.spacedBy(10.dp),
                    Alignment.CenterVertically,
                ) {
                    if (shown.team != null) TeamPoint(shown.team == game.redTeam)
                    Column {
                        Text(
                            listOfNotNull(labels.event(shown.kind), shown.player, shown.team).joinToString(" · "),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val detail = if (shown.kind == "stoppage") shown.reason?.let(labels::stoppage).orEmpty() else labels.eventDetail(shown, feed.goals)
                        if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** Tirs tentés de chaque équipe au fil du jeu. Trait plein ou pointillé, rond ou losange : la couleur n'est jamais seule. */
@Composable
fun MomentumPanel(feed: GameFeed) {
    val data = remember(feed) { momentum(feed) } ?: return
    val game = feed.game
    val live = game.phase.isLive
    val rink = LocalRink.current
    val awayRed = game.redTeam == game.away.team.abbrev
    val away = data.away.last()
    val home = data.home.last()
    Column {
        SectionTitle(stringResource(if (live) R.string.momentum_live else R.string.momentum_final))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (live) {
                    val total = away + home
                    val verdict = when {
                        total >= 4 && away >= total * 0.6 -> stringResource(R.string.momentum_ahead, game.away.team.name)
                        total >= 4 && home >= total * 0.6 -> stringResource(R.string.momentum_ahead, game.home.team.name)
                        else -> stringResource(R.string.momentum_even)
                    }
                    Text(verdict, style = MaterialTheme.typography.titleLarge)
                }
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    for ((side, count) in listOf(game.away to away, game.home to home)) {
                        Row(
                            Modifier.semantics(mergeDescendants = true) {},
                            Arrangement.spacedBy(6.dp),
                            Alignment.CenterVertically,
                        ) {
                            TeamPoint(side.team.abbrev == game.redTeam)
                            Text(if (live) "${side.team.name} $count" else side.team.name, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                val lines = listOf(data.away to awayRed, data.home to !awayRed)
                val top = maxOf(lines.maxOf { it.first.max() }, 5)
                val grid = MaterialTheme.colorScheme.outlineVariant
                val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                val measurer = rememberTextMeasurer()
                val labels = LocalLabels.current
                val periods = remember(feed) { feed.events.map { it.period }.distinct().filter { it.type != PeriodType.SO } }
                val spoken = if (live) {
                    stringResource(R.string.momentum_recent) + ". " + stringResource(R.string.momentum_a11y, game.away.team.name, away, game.home.team.name, home)
                } else {
                    stringResource(R.string.momentum_note)
                }
                Canvas(Modifier.fillMaxWidth().height(130.dp).clearAndSetSemantics { contentDescription = spoken }) {
                    val first = data.times.first()
                    val span = (data.times.last() - first).coerceAtLeast(1)
                    val left = 18.dp.toPx()
                    val floor = size.height - 18.dp.toPx()
                    val head = 6.dp.toPx()
                    fun x(t: Int) = left + (size.width - left - 6.dp.toPx()) * (t - first) / span
                    fun y(n: Int) = floor - (floor - head) * n / top
                    for (n in listOf(0, top)) {
                        drawLine(grid, Offset(left, y(n)), Offset(size.width, y(n)), 1.dp.toPx())
                        drawText(measurer.measure("$n", style), topLeft = Offset(0f, y(n) - 7.dp.toPx()))
                    }
                    for (period in periods) {
                        val start = (period.number - 1) * 1200
                        val at = maxOf(start, first)
                        if (start > first) drawLine(grid, Offset(x(start), head), Offset(x(start), floor), 1.dp.toPx())
                        val text = measurer.measure(labels.periodShort(period), style)
                        // Le nom d'une période presque hors du cadre chevaucherait le suivant.
                        val end = minOf(start + 1200, data.times.last())
                        if (end > at && x(end) - x(at) > text.size.width + 4.dp.toPx()) drawText(text, topLeft = Offset(x(at) + 2.dp.toPx(), floor + 2.dp.toPx()))
                    }
                    for ((values, red) in lines) {
                        val color = if (red) rink.red else rink.blueLine
                        val path = Path()
                        values.forEachIndexed { i, n -> if (i == 0) path.moveTo(x(data.times[i]), y(n)) else path.lineTo(x(data.times[i]), y(n)) }
                        val dash = if (red) null else PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
                        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
                        drawCircle(color, 4.dp.toPx(), Offset(x(data.times.last()), y(values.last())))
                    }
                }
                Text(
                    stringResource(if (live) R.string.momentum_recent else R.string.momentum_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun GoalieDuelPanel(feed: GameFeed) {
    val game = feed.game
    val sides = remember(feed) { listOf(game.away, game.home).map { it.team to goaliesOf(feed, it.team.abbrev) } }
    if (sides.all { it.second.isEmpty() }) return
    val labels = LocalLabels.current
    Column {
        SectionTitle(stringResource(R.string.goalie_duel))
        Panel {
            Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(16.dp)) {
                for ((team, goalies) in sides) {
                    Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TeamPoint(team.abbrev == game.redTeam)
                            Text(team.name, style = MaterialTheme.typography.titleMedium)
                        }
                        for (goalie in goalies) {
                            Column(Modifier.semantics(mergeDescendants = true) {}) {
                                Text(goalie.name, style = MaterialTheme.typography.titleSmall)
                                Text(labels.savePct(goalie.savePct), style = MaterialTheme.typography.headlineMedium)
                                Text(
                                    if (goalie.shots == 0) stringResource(R.string.goalie_no_shot) else stringResource(R.string.goalie_saves, goalie.saves, goalie.shots),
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
