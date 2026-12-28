package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.untilDecided
import io.github.aliasgprime.palettelive.logic.visibleBets
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlin.math.roundToInt

private const val HOUR = 3_600_000L

/** Chances de gagner de chaque équipe selon les paris de Polymarket. Lecture seule : aucun lien ni moyen de parier. */
@Composable
fun BetsPanel(game: Game) {
    val live = game.phase.isLive
    if (game.id < 0) {
        BetsSection { Message(stringResource(R.string.bets_simulation)) }
        return
    }
    val loaded = LocalContainer.current.repository.bets(game).collect()
    val bets = loaded.data
    val delay = if (live) LocalSettings.current.spoilerDelaySeconds else 0
    val now = rememberNow()
    val points = remember(bets, delay, now) { untilDecided(visibleBets(bets?.points.orEmpty(), now, delay)) }
    when {
        points.size >= 3 -> BetsSection { BetsChart(game, points, live) }
        // Un vieux match sans marché n'a rien à dire de plus.
        !live -> Unit
        bets == null && loaded.error != null -> BetsSection { Message(errorText(loaded.error)) }
        bets == null -> BetsSection { LoadingBox() }
        else -> BetsSection { Message(stringResource(if (bets.found) R.string.bets_wait else R.string.bets_none)) }
    }
}

@Composable
private fun BetsSection(content: @Composable () -> Unit) = Column {
    SectionTitle(stringResource(R.string.bets_title))
    content()
}

@Composable
private fun BetsChart(game: Game, points: List<BetPoint>, live: Boolean) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    val away = (points.last().away * 100).roundToInt()
    val awayRed = game.redTeam == game.away.team.abbrev
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                for ((side, chance) in listOf(game.away to away, game.home to 100 - away)) {
                    Column(
                        Modifier.semantics(mergeDescendants = true) {},
                        horizontalAlignment = if (side === game.home) Alignment.End else Alignment.Start,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            TeamPoint(side.team.abbrev == game.redTeam)
                            Text(side.team.name, style = MaterialTheme.typography.titleMedium)
                        }
                        if (live) Text(labels.percent(chance), style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
            val grid = MaterialTheme.colorScheme.outlineVariant
            val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
            val measurer = rememberTextMeasurer()
            val spoken = stringResource(
                R.string.bets_a11y,
                game.away.team.name, labels.percent((points.first().away * 100).roundToInt()), labels.percent(away),
            )
            Canvas(Modifier.fillMaxWidth().height(160.dp).clearAndSetSemantics { contentDescription = spoken }) {
                val first = points.first().at
                val span = (points.last().at - first).coerceAtLeast(1)
                val marks = listOf(0, 50, 100).map { it to measurer.measure(labels.percent(it), style) }
                val left = marks.maxOf { it.second.size.width } + 6.dp.toPx()
                val head = 8.dp.toPx()
                val floor = size.height - 20.dp.toPx()
                fun x(t: Long) = left + (size.width - left - 6.dp.toPx()) * (t - first) / span
                fun y(chance: Float) = floor - (floor - head) * chance
                for ((value, text) in marks) {
                    val at = y(value / 100f)
                    drawLine(grid, Offset(left, at), Offset(size.width, at), 1.dp.toPx())
                    drawText(text, topLeft = Offset(0f, at - text.size.height / 2f))
                }
                var hour = (first / HOUR + 1) * HOUR
                while (hour <= points.last().at) {
                    val text = measurer.measure(labels.time(hour), style)
                    drawLine(grid, Offset(x(hour), head), Offset(x(hour), floor), 1.dp.toPx())
                    val at = x(hour) - text.size.width / 2f
                    if (at >= left && at + text.size.width <= size.width) drawText(text, topLeft = Offset(at, floor + 4.dp.toPx()))
                    hour += HOUR
                }
                for (isAway in listOf(true, false)) {
                    val red = isAway == awayRed
                    val color = if (red) rink.red else rink.blueLine
                    fun chance(point: BetPoint) = if (isAway) point.away else 1 - point.away
                    val path = Path()
                    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.at), y(chance(p))) else path.lineTo(x(p.at), y(chance(p))) }
                    val dash = if (red) null else PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx()))
                    drawPath(path, color, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round, pathEffect = dash))
                    drawCircle(color, 4.dp.toPx(), Offset(x(points.last().at), y(chance(points.last()))))
                }
            }
            Text(
                stringResource(R.string.bets_credit),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
