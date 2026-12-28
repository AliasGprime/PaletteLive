package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.logic.GameSimulation
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import io.github.aliasgprime.palettelive.ui.theme.LocalRink

/** `times` donne le temps de présence approximatif en direct; une simulation connaît le temps exact. Une colonne par équipe : patineurs, gardien, puis joueurs punis. Les rangées restent alignées d'une équipe à l'autre. */
@Composable
fun OnIcePanel(feed: GameFeed, times: Map<Long, Int> = emptyMap()) {
    val game = feed.game
    Column {
        SectionTitle(stringResource(R.string.on_ice))
        val ice = feed.onIce
        if (ice == null) {
            Message(stringResource(if (game.phase == GamePhase.INTERMISSION) R.string.on_ice_break else R.string.on_ice_missing))
            return
        }
        Panel {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) {
                Sides { home ->
                    val team = (if (home) game.home else game.away).team
                    Row(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        TeamPoint(team.abbrev == game.redTeam)
                        Text(team.name, style = MaterialTheme.typography.titleMedium)
                    }
                }
                fun side(home: Boolean) = if (home) ice.home else ice.away
                fun name(home: Boolean) = (if (home) game.home else game.away).team.name
                for (i in 0 until maxOf(ice.home.skaters.size, ice.away.skaters.size)) {
                    Sides { home -> side(home).skaters.getOrNull(i)?.let { PlayerCell(it, name(home), approximate = times[it.id]) } }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                Sides { home ->
                    val goalie = side(home).goalie
                    if (goalie != null) {
                        PlayerCell(goalie, name(home), stringResource(R.string.on_ice_goalie))
                    } else {
                        Text(
                            stringResource(R.string.on_ice_empty_net),
                            Modifier.padding(8.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = LocalRink.current.red,
                        )
                    }
                }
                if (times.isNotEmpty()) {
                    Text(
                        stringResource(R.string.on_ice_since_note),
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val punished = maxOf(ice.home.box.size, ice.away.box.size)
                if (punished > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                for (i in 0 until punished) {
                    Sides { home ->
                        side(home).box.getOrNull(i)?.let { player ->
                            val left = player.remaining?.let { stringResource(R.string.on_ice_box_left, GameSimulation.clockText(it).removePrefix("0")) }
                            PlayerCell(player, name(home), listOfNotNull(stringResource(R.string.on_ice_box), left).joinToString(" · "), punished = true)
                        }
                    }
                }
            }
        }
    }
}

/** Visiteur à gauche, équipe locale à droite, comme sur la carte. */
@Composable
private fun Sides(cell: @Composable (home: Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    for (home in listOf(false, true)) Box(Modifier.weight(1f)) { cell(home) }
}

@Composable
private fun PlayerCell(player: IcePlayer, team: String, role: String = LocalLabels.current.position(player.position), punished: Boolean = false, approximate: Int? = null) {
    val navigator = LocalNavigator.current
    val name = player.name.ifBlank { stringResource(R.string.bench_penalty) }
    val number = player.number?.let { stringResource(R.string.on_ice_number, it) }
    // En direct, on arrondit à cinq secondes : le relevé n'est pas plus précis.
    val since = player.since ?: approximate?.let { it / 5 * 5 }
    val spokenTime = since?.let { stringResource(R.string.on_ice_since_a11y, LocalLabels.current.toi(it)) }
    val spoken = listOfNotNull(team, name, number, role, spokenTime).joinToString(". ")
    Row(
        Modifier.fillMaxWidth()
            .rowClick(player.id.takeIf { it > 0 }?.let { { navigator.player(it) } })
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        val accent = if (punished) LocalRink.current.red else MaterialTheme.colorScheme.onSurface
        Text(
            player.number?.toString().orEmpty(),
            Modifier.widthIn(min = 26.dp).clearAndSetSemantics {},
            style = MaterialTheme.typography.titleMedium,
            color = accent,
        )
        Column(Modifier.weight(1f).clearAndSetSemantics {}) {
            Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(role, style = MaterialTheme.typography.bodySmall, color = if (punished) accent else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (since != null) {
            val text = LocalLabels.current.toi(since)
            Text(
                if (player.since != null) text else stringResource(R.string.on_ice_since, text),
                Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
