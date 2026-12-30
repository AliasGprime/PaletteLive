package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.ClockTicker
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.LocalLabels
import io.github.aliasgprime.palettelive.ui.rememberNow
import io.github.aliasgprime.palettelive.ui.theme.LocalRink

/** Fond de la carte principale : une patinoire vue d'en haut, à peine visible. */
@Composable
fun RinkCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val rink = LocalRink.current
    Box(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(rink.night)
            .rowClick(onClick)
            .drawBehind {
                val line = Stroke(2.dp.toPx())
                val inset = 8.dp.toPx()
                drawRoundRect(
                    rink.nightLines,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(16.dp.toPx()),
                    style = line,
                )
                val middle = size.width / 2
                drawLine(rink.onNightRed.copy(alpha = 0.16f), Offset(middle, inset), Offset(middle, size.height - inset), 3.dp.toPx())
                for (x in listOf(size.width * 0.3f, size.width * 0.7f)) {
                    drawLine(rink.nightLines, Offset(x, inset), Offset(x, size.height - inset), 4.dp.toPx())
                }
                drawCircle(rink.nightLines, 52.dp.toPx(), Offset(middle, size.height / 2), style = line)
            },
    ) {
        CompositionLocalProviderNight {
            Column(Modifier.fillMaxWidth().padding(20.dp), content = content, horizontalAlignment = Alignment.CenterHorizontally)
        }
    }
}

@Composable
private fun CompositionLocalProviderNight(content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides LocalRink.current.onNight, content = content)

/** Tableau indicateur : visiteur à gauche, équipe locale à droite. */
@Composable
fun Scoreboard(game: Game, hidden: Boolean, modifier: Modifier = Modifier, fetchedAt: Long? = null, onReveal: () -> Unit = {}) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    val played = game.phase.isLive || game.phase == GamePhase.FINAL || game.phase == GamePhase.SUSPENDED
    val masked = hidden && played
    val description = labels.describe(game, hidden)
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = description
                if (game.phase.isLive) liveRegion = LiveRegionMode.Polite
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TeamColumn(game.away, Modifier.weight(1f))
                if (played && !masked) {
                    Text(
                        "${game.away.score ?: "–"}",
                        style = MaterialTheme.typography.displayLarge,
                        color = scoreColor(game, game.away),
                    )
                    Text("–", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.displaySmall, color = rink.onNightMuted)
                    Text(
                        "${game.home.score ?: "–"}",
                        style = MaterialTheme.typography.displayLarge,
                        color = scoreColor(game, game.home),
                    )
                } else {
                    Text("@", style = MaterialTheme.typography.displaySmall, color = rink.onNightMuted)
                }
                TeamColumn(game.home, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            val state = if (masked) stringResource(R.string.score_hidden) else labels.state(game)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (game.phase.isLive && !masked) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(rink.onNightRed))
                    Spacer(Modifier.width(8.dp))
                }
                Text(state, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            }
            if (!masked) {
                if (fetchedAt != null && game.phase.isLive) TickingClock(game, fetchedAt) else GameClock(game)
            }
        }
        if (masked) {
            Spacer(Modifier.height(8.dp))
            NightButton(stringResource(R.string.show_score), onReveal)
        }
    }
}

/** Seule cette partie est redessinée chaque seconde. TalkBack, lui, n'annonce que les vrais relevés. */
@Composable
private fun TickingClock(game: Game, fetchedAt: Long) {
    val ticker = remember(game.id) { ClockTicker() }
    val now = rememberNow(250)
    GameClock(ticker.at(game, now - (game.clock?.since ?: fetchedAt)))
}

@Composable
private fun GameClock(game: Game) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    labels.clock(game)?.let {
        // Chiffres de même largeur : le texte ne bouge pas quand le temps défile.
        Text(it, style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), color = rink.onNight)
    }
    game.powerPlay?.let {
        Text(labels.powerPlay(it), style = MaterialTheme.typography.titleSmall, color = rink.onNightRed, textAlign = TextAlign.Center)
    }
}

@Composable
private fun scoreColor(game: Game, side: Side) = LocalRink.current.let { rink ->
    val other = if (side === game.home) game.away else game.home
    if (game.phase == GamePhase.FINAL && (side.score ?: 0) < (other.score ?: 0)) rink.onNightMuted else rink.onNight
}

@Composable
private fun TeamColumn(side: Side, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TeamBadge(side.team, 60.dp, onNight = true)
        Text(side.team.name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        side.record?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = LocalRink.current.onNightMuted) }
    }
}

@Composable
fun NightButton(text: String, onClick: () -> Unit) {
    val rink = LocalRink.current
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = rink.onNight, contentColor = rink.night),
    ) { Text(text) }
}

@Composable
fun Countdown(millis: Long) {
    val minutes = (millis / 60_000).coerceAtLeast(0)
    val days = (minutes / (24 * 60)).toInt()
    val hours = (minutes / 60 % 24).toInt()
    val mins = (minutes % 60).toInt()
    if (minutes < 1) {
        Text(stringResource(R.string.hero_soon), style = MaterialTheme.typography.headlineMedium)
        return
    }
    val rink = LocalRink.current
    val spoken = stringResource(
        R.string.countdown_a11y,
        pluralStringResource(R.plurals.countdown_days_a11y, days, days),
        hours,
        mins,
    )
    Text(stringResource(R.string.hero_countdown), style = MaterialTheme.typography.bodyMedium, color = rink.onNightMuted)
    Row(
        Modifier.semantics(mergeDescendants = true) {}.clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val parts = listOf(
            days to R.string.countdown_days,
            hours to R.string.countdown_hours,
            mins to R.string.countdown_minutes,
        ).dropWhile { it.first == 0 }
        for ((value, unit) in parts) {
            Text("$value", style = MaterialTheme.typography.displayMedium)
            Text(
                stringResource(unit),
                Modifier.padding(bottom = 8.dp, end = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                color = rink.onNightMuted,
            )
        }
    }
}
