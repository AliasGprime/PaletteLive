package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.launch

/** Événements dont la source donne l'équipe et la position. */
fun GameFeed.located(): List<PlayEvent> = events.filter { it.spot != null && it.team != null }

/** Choix d'une période, dès que le match en compte deux. Zéro désigne tout le match. */
@Composable
private fun PeriodFilter(events: List<PlayEvent>, selected: Int, onSelect: (Int) -> Unit) {
    val labels = LocalLabels.current
    val periods = remember(events) { events.map { it.period }.distinct() }
    if (periods.size < 2) return
    ChoiceRow(listOf(0 to stringResource(R.string.map_all_periods)) + periods.map { it.number to labels.periodShort(it) }, selected, onSelect)
}

/** Une période absente, par exemple après avoir recommencé une simulation, équivaut à tout le match. */
private fun List<PlayEvent>.inPeriod(number: Int) = filter { it.period.number == number }.ifEmpty { this }

/** Patinoire de la page État. Elle ouvre la page détaillée. */
@Composable
fun RinkPanel(feed: GameFeed) {
    val navigator = LocalNavigator.current
    val all = remember(feed) { feed.located() }
    val ripples = rememberRipples(feed.game.id, all)
    var period by rememberSaveable { mutableIntStateOf(0) }
    if (all.isEmpty()) return
    val events = remember(all, period) { all.inPeriod(period) }
    Column {
        SectionTitle(stringResource(R.string.rink_map))
        PeriodFilter(all, period) { period = it }
        Panel(onClick = { navigator.open(RinkRoute(feed.game.id, period)) }) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RinkMap(feed.game, events, pluralStringResource(R.plurals.rink_a11y, events.size, events.size), ripples = ripples)
                RinkLegend(feed.game)
                Text(
                    stringResource(R.string.rink_open),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Tous les points d'un match : la carte, puis une liste repliée par équipe et par type d'événement. */
@Composable
fun RinkScreen(gameId: Long, initialPeriod: Int = 0) {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val resource = container.repository.feed(gameId)
    val feed = resource.collect()
    // Groupe ouvert (« MTL/goal ») et événement choisi.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var hiddenTeams by rememberSaveable { mutableStateOf(listOf<String>()) }
    // Catégorie dont on choisit la couleur.
    var coloring by rememberSaveable { mutableStateOf<String?>(null) }
    fun reload() { scope.launch { resource.refresh(force = true) } }

    val data = feed.data
    val all = remember(data) { data?.located().orEmpty() }
    var period by rememberSaveable { mutableIntStateOf(initialPeriod) }
    val events = remember(all, period) { all.inPeriod(period) }
    val ripples = rememberRipples(gameId, all.takeIf { data != null })
    fun group(event: PlayEvent) = "${event.team}/${event.kind}"
    val (shown, dimmed) = remember(events, open, hiddenTeams) {
        events.filter { it.team !in hiddenTeams }.partition { open == null || group(it) == open }
    }
    val selected = shown.firstOrNull { it.eventId == picked }
    // En mode paysage, une carte fixe couvrirait toute la liste.
    val pinned = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } >= 600.dp

    coloring?.let { kind ->
        ColorPicker(kind, settings.kindColors, { scope.launch { container.settings.setKindColor(kind, it) } }) { coloring = null }
    }

    RefreshableList(refreshing = false, onRefresh = ::reload) {
        if (data == null) {
            item { LoadedContent(feed, ::reload) {} }
            return@RefreshableList
        }
        if (settings.hides(data.game)) {
            item { Message(stringResource(R.string.section_hidden)) }
            return@RefreshableList
        }
        if (events.isEmpty()) {
            item { Message(stringResource(R.string.rink_empty)) }
            return@RefreshableList
        }
        val map: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RinkMap(
                    data.game, shown, pluralStringResource(R.plurals.rink_a11y, shown.size, shown.size),
                    Modifier.widthIn(max = 560.dp), dimmed, selected, settings.kindColors, ripples,
                ) { picked = it.eventId }
                RinkLegend(data.game, Modifier.widthIn(max = 560.dp), byKind = true)
                Caption(data, selected)
            }
        }
        if (pinned) stickyHeader(key = "carte") { map() } else item(key = "carte") { map() }
        item(key = "periodes") {
            PeriodFilter(all, period) {
                period = it
                picked = null
            }
        }
        val red = data.game.redTeam
        for (side in listOf(data.game.away, data.game.home).sortedByDescending { it.team.abbrev == red }) {
            val team = side.team
            val mine = events.filter { it.team == team.abbrev }
            item(key = team.abbrev) {
                val visible = team.abbrev !in hiddenTeams
                TeamEvents(data, team, mine, open, picked, visible, { coloring = it }, {
                    hiddenTeams = if (visible) hiddenTeams + team.abbrev else hiddenTeams - team.abbrev
                    // Isoler une catégorie qu'on vient de cacher laisserait la carte vide.
                    if (visible && open?.startsWith("${team.abbrev}/") == true) open = null
                    picked = null
                }, {
                    open = if (open == it) null else it
                    // Ouvrir une catégorie, c'est vouloir la voir.
                    hiddenTeams = hiddenTeams - team.abbrev
                    picked = null
                }) { picked = if (picked == it.eventId) null else it.eventId }
            }
        }
        item(key = "note") {
            Text(
                stringResource(R.string.rink_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "age") { DataAge(feed) }
    }
}

/** Deux lignes réservées : choisir un point ne fait pas sauter la liste. */
@Composable
private fun Caption(feed: GameFeed, event: PlayEvent?) {
    val labels = LocalLabels.current
    Column(Modifier.fillMaxWidth().heightIn(min = 44.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        if (event == null) {
            Text(
                stringResource(R.string.rink_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                listOfNotNull(labels.event(event.kind), event.player ?: event.team).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                listOf(labels.periodShort(event.period), event.time, labels.eventDetail(event, feed.goals)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun TeamEvents(
    feed: GameFeed,
    team: Team,
    events: List<PlayEvent>,
    open: String?,
    picked: Int?,
    visible: Boolean,
    onColor: (String) -> Unit,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
    onPick: (PlayEvent) -> Unit,
) {
    val labels = LocalLabels.current
    val groups = remember(events) {
        events.groupBy { it.kind }.toList().sortedBy { (kind, _) -> RINK_KINDS.indexOf(kind).let { if (it < 0) RINK_KINDS.size else it } }
    }
    val round = team.abbrev == feed.game.redTeam
    val expanded = stringResource(R.string.expanded)
    val collapsed = stringResource(R.string.collapsed)
    val changeColor = stringResource(R.string.color_change)
    val colors = LocalSettings.current.kindColors
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TeamPoint(round, MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle(stringResource(R.string.rink_team, team.name, events.size), Modifier.weight(1f))
            IconButton(onClick = onToggle) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_eye else R.drawable.ic_eye_off),
                    stringResource(if (visible) R.string.rink_hide else R.string.rink_show, labels.ofTeam(team.abbrev, team.name)),
                    tint = if (visible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Panel {
            groups.forEachIndexed { index, (kind, list) ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val key = "${team.abbrev}/$kind"
                val isOpen = key == open
                Row(
                    Modifier.fillMaxWidth().rowClick { onOpen(key) }
                        .semantics(mergeDescendants = true) {
                            stateDescription = if (isOpen) expanded else collapsed
                            customActions = listOf(CustomAccessibilityAction(changeColor) { onColor(kind); true })
                        }
                        .heightIn(min = 48.dp).padding(end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ColorHandle(round, kindColor(kind, colors), { onOpen(key) }) { onColor(kind) }
                    Text(labels.eventGroup(kind), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("${list.size}", style = MaterialTheme.typography.titleMedium)
                    Text(if (isOpen) "−" else "+", Modifier.width(14.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
                }
                if (isOpen) list.forEach { Entry(feed, it, it.eventId == picked) { onPick(it) } }
            }
        }
    }
}

private const val HOLD_MILLIS = 2_000L

/** Symbole d'une catégorie. Il grossit pendant l'appui; après deux secondes, le choix de couleur s'ouvre. */
@Composable
private fun ColorHandle(round: Boolean, color: Color, onTap: () -> Unit, onHold: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 1.9f else 1f, tween(if (pressed) HOLD_MILLIS.toInt() else 150), label = "appui")
    val base = LocalViewConfiguration.current
    val slow = remember(base) {
        object : ViewConfiguration by base {
            override val longPressTimeoutMillis = HOLD_MILLIS
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides slow) {
        Box(
            Modifier.size(48.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onLongPress = {
                            pressed = false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            hold()
                        },
                        onTap = { tap() },
                    )
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            Alignment.Center,
        ) { TeamPoint(round, color) }
    }
}

@Composable
private fun Entry(feed: GameFeed, event: PlayEvent, selected: Boolean, onClick: () -> Unit) {
    val labels = LocalLabels.current
    val state = if (selected) stringResource(R.string.rink_selected) else ""
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
            .rowClick(onClick)
            .semantics(mergeDescendants = true) { stateDescription = state }
            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${labels.periodShort(event.period)} ${event.time}", Modifier.widthIn(min = 64.dp), style = MaterialTheme.typography.bodySmall)
        Column(Modifier.weight(1f)) {
            Text(event.player ?: stringResource(R.string.bench_penalty).takeIf { event.kind == "penalty" } ?: labels.event(event.kind), style = MaterialTheme.typography.titleSmall)
            val detail = labels.eventDetail(event, feed.goals)
            if (detail.isNotEmpty()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
