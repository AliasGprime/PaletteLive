package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.*
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*

@Composable
fun PlayoffsPanel(bracket: Bracket, games: List<Game>) {
    val projection = remember(bracket, games) { isProjection(bracket, games) }
    val rounds = remember(bracket, projection) { playoffRounds(bracket).filter { !projection || it.number == 1 } }
    if (rounds.isEmpty()) return Message(stringResource(R.string.bracket_none))
    val mine = remember(bracket) { currentSeries(bracket) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (projection) {
            SectionTitle(stringResource(R.string.bracket_projection))
            Text(
                stringResource(R.string.bracket_projection_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SectionTitle(stringResource(R.string.series_mine))
        }
        if (mine != null) {
            SeriesCard(mine, projection)
        } else {
            Message(stringResource(if (projection) R.string.series_mine_out_projection else R.string.series_mine_none))
        }
        for (round in rounds) {
            SectionTitle(
                stringResource(
                    when (round.number) {
                        1 -> R.string.round_1
                        2 -> R.string.round_2
                        3 -> R.string.round_3
                        else -> R.string.round_4
                    },
                ),
            )
            for (series in round.series) if (series != mine) SeriesCard(series, projection)
        }
    }
}

@Composable
fun SeriesCard(series: BracketSeries, projection: Boolean) {
    val labels = LocalLabels.current
    val unknown = stringResource(R.string.to_be_determined)
    val top = series.top?.name ?: unknown
    val bottom = series.bottom?.name ?: unknown
    val (first, second) = series.top to series.bottom
    val started = series.topWins + series.bottomWins > 0
    val state = when {
        projection -> null
        started && first != null && second != null -> labels.series(first, series.topWins, second, series.bottomWins)
        else -> stringResource(R.string.series_not_started)
    }
    val description = if (started) {
        stringResource(R.string.series_wins_a11y, top, series.topWins, bottom, series.bottomWins, state.orEmpty())
    } else {
        listOfNotNull(stringResource(R.string.series_against, top, bottom), state).joinToString(". ")
    }
    Panel {
        Column(
            Modifier.clearAndSetSemantics { contentDescription = description }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((team, seed, wins) in listOf(
                Triple(series.top, series.topSeed, series.topWins),
                Triple(series.bottom, series.bottomSeed, series.bottomWins),
            )) {
                val lost = series.winnerId != null && series.winnerId != team?.id
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (team != null) TeamBadge(team, 32.dp) else Spacer(Modifier.size(32.dp))
                    Text(
                        team?.name ?: unknown,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (team?.abbrev == MY_TEAM) FontWeight.Bold else null,
                        color = if (lost) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    if (projection) {
                        Text(seed.orEmpty().let(labels::seed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("$wins", style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            if (state != null) Text(state, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
