package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.live.isSimulated
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.LocalLabels
import io.github.aliasgprime.palettelive.ui.LocalNavigator
import io.github.aliasgprime.palettelive.ui.LocalSettings
import io.github.aliasgprime.palettelive.ui.hides
import io.github.aliasgprime.palettelive.ui.theme.LocalRink

/** Ligne de calendrier du point de vue d'une équipe. */
@Composable
fun GameRow(game: Game, team: String, modifier: Modifier = Modifier) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val hidden = LocalSettings.current.hides(game)
    val opponent = game.opponentOf(team)
    val description = labels.gameDay(game) + ". " + labels.describe(game, hidden)
    Row(
        modifier
            .fillMaxWidth()
            .rowClick { navigator.game(game.id) }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TeamBadge(opponent.team, 40.dp)
        Column(Modifier.weight(1f).clearAndSetSemantics {}) {
            Text(
                labels.versus(game, team),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val extra = when {
                game.isSimulated -> stringResource(R.string.simulation)
                game.type == GameType.PRESEASON -> stringResource(R.string.preseason)
                game.type == GameType.PLAYOFF && game.series?.gameNumber != null ->
                    stringResource(R.string.playoff_game, game.series.gameNumber)
                else -> null
            }
            Text(
                listOfNotNull(labels.gameDay(game), extra).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        GameRowEnd(game, team, hidden, Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun GameRowEnd(game: Game, team: String, hidden: Boolean, modifier: Modifier) {
    val labels = LocalLabels.current
    val played = game.phase.isLive || game.phase == GamePhase.FINAL
    when {
        hidden && played -> Text(
            stringResource(R.string.score_hidden),
            modifier.widthIn(max = 96.dp),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        played -> Column(modifier, horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${game.side(team)?.score ?: "–"}–${game.opponentOf(team).score ?: "–"}",
                    style = MaterialTheme.typography.headlineSmall,
                )
                game.outcomeFor(team)?.let { OutcomeChip(it) }
            }
            if (game.phase.isLive) {
                Text(labels.state(game), style = MaterialTheme.typography.bodySmall, color = LocalRink.current.red)
            } else if (game.endedIn != null && game.endedIn != PeriodType.REG) {
                Text(
                    stringResource(if (game.endedIn == PeriodType.SO) R.string.shootout else R.string.overtime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        game.phase.isAhead -> Text(labels.gameTime(game), modifier, style = MaterialTheme.typography.titleMedium)
        else -> Text(labels.state(game), modifier, style = MaterialTheme.typography.titleSmall, color = LocalRink.current.red)
    }
}

/** Match présenté sans parti pris : visiteur en haut, équipe locale en bas. */
@Composable
fun ScoreboardRow(game: Game, modifier: Modifier = Modifier) {
    val labels = LocalLabels.current
    val navigator = LocalNavigator.current
    val hidden = LocalSettings.current.hides(game)
    val description = labels.describe(game, hidden)
    Row(
        modifier
            .fillMaxWidth()
            .rowClick { navigator.game(game.id) }
            .clearAndSetSemantics { contentDescription = description }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (side in listOf(game.away, game.home)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TeamBadge(side.team, 28.dp)
                    Text(side.team.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (!hidden && side.score != null) {
                        Text("${side.score}", style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
        }
        Column(Modifier.width(92.dp), horizontalAlignment = Alignment.End) {
            val started = game.phase.isLive || game.phase == GamePhase.FINAL
            if (game.isSimulated) Text(stringResource(R.string.simulation), style = MaterialTheme.typography.bodySmall)
            Text(
                when {
                    hidden && started -> stringResource(R.string.score_hidden)
                    game.phase.isAhead -> labels.gameTime(game)
                    else -> labels.state(game)
                },
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                color = if (game.phase.isLive) LocalRink.current.red else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!hidden && game.phase.isLive) {
                Text(game.clock?.remaining.orEmpty(), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
