package io.github.aliasgprime.palettelive.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.aliasgprime.palettelive.AppContainer
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.model.MY_TEAM
import io.github.aliasgprime.palettelive.ui.screens.*
import kotlin.reflect.KClass
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute
@Serializable data object GamesRoute
@Serializable data object StandingsRoute
@Serializable data object MoreRoute
@Serializable data object ReliabilityRoute
@Serializable data object TeamTabRoute
@Serializable data object NewsRoute
@Serializable data object SettingsRoute
@Serializable data class PlayerRoute(val id: Long)
@Serializable data object TeamsRoute
@Serializable data object LeagueDayRoute
@Serializable data class TeamRoute(val abbrev: String)
@Serializable data class GameRoute(val id: Long)
@Serializable data class RinkRoute(val id: Long, val period: Int = 0)

private data class Tab(val route: Any, val type: KClass<*>, @param:StringRes val label: Int, @param:DrawableRes val icon: Int)

private val TABS = listOf(
    Tab(HomeRoute, HomeRoute::class, R.string.tab_home, R.drawable.ic_tab_home),
    Tab(GamesRoute, GamesRoute::class, R.string.tab_games, R.drawable.ic_tab_games),
    Tab(StandingsRoute, StandingsRoute::class, R.string.tab_standings, R.drawable.ic_tab_standings),
    Tab(TeamTabRoute, TeamTabRoute::class, R.string.tab_team, R.drawable.ic_tab_team),
    Tab(MoreRoute, MoreRoute::class, R.string.tab_more, R.drawable.ic_tab_more),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(requestedGame: Long?, onGameOpened: () -> Unit, openWeb: (String) -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val tab = TABS.firstOrNull { destination?.hasRoute(it.type) == true }
    val navigator = remember(nav) { AppNavigator(nav, openWeb) }

    LaunchedEffect(requestedGame, destination != null) {
        if (requestedGame != null && destination != null) {
            nav.navigate(GameRoute(requestedGame)) { launchSingleTop = true }
            onGameOpened()
        }
    }

    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        scope.launch { container.checkForUpdate(AppContainer.ON_OPEN) }
    }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        // Pas par-dessus un match ouvert depuis une alerte.
        if (tab != null) UpdateProposal()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(titleOf(tab, destination)),
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (tab == null && destination != null) {
                            IconButton(onClick = navigator::back) {
                                Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = {
                // Cinq noms doivent tenir côte à côte : leur agrandissement est plafonné.
                val density = LocalDensity.current
                val capped = Density(density.density, density.fontScale.coerceAtMost(1f))
                CompositionLocalProvider(LocalDensity provides capped) { NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    for (item in TABS) {
                        NavigationBarItem(
                            selected = item == tab,
                            onClick = { nav.toTab(item.route) },
                            icon = { Icon(painterResource(item.icon), contentDescription = null) },
                            label = { Text(stringResource(item.label), maxLines = 1, softWrap = false) },
                        )
                    }
                } }
            },
        ) { insets ->
            NavHost(nav, startDestination = HomeRoute, Modifier.padding(insets).consumeWindowInsets(insets)) {
                composable<HomeRoute> { HomeScreen(onAllGames = { nav.toTab(GamesRoute) }, onNews = { navigator.open(NewsRoute) }) }
                composable<GamesRoute> { GamesScreen() }
                composable<StandingsRoute> { StandingsScreen() }
                composable<TeamTabRoute> { TeamScreen() }
                composable<MoreRoute> { MoreScreen(MORE) }
                composable<NewsRoute> { NewsScreen() }
                composable<PlayerRoute> { PlayerScreen(it.toRoute<PlayerRoute>().id) }
                composable<TeamsRoute> { TeamsScreen(onLeagueDay = { navigator.open(LeagueDayRoute) }) }
                composable<LeagueDayRoute> { LeagueDayScreen() }
                composable<TeamRoute> { TeamScreen(it.toRoute<TeamRoute>().abbrev) }
                composable<SettingsRoute> { SettingsScreen(alerts = { AlertsPanel() }, simulator = { SimulatorPanel() }) }
                composable<ReliabilityRoute> { ReliabilityScreen() }
                composable<RinkRoute> { entry -> entry.toRoute<RinkRoute>().let { RinkScreen(it.id, it.period) } }
                composable<GameRoute> { GameScreen(it.toRoute<GameRoute>().id) }
            }
        }
    }
}

/** Sections de l'onglet Plus : titre, explication et destination. */
private val MORE = listOf<Triple<Int, Int, Any>>(
    Triple(R.string.source_news, R.string.news_detail, NewsRoute),
    Triple(R.string.other_teams, R.string.other_teams_detail, TeamsRoute),
    Triple(R.string.settings, R.string.settings_detail, SettingsRoute),
)

@StringRes
private fun titleOf(tab: Tab?, destination: androidx.navigation.NavDestination?): Int = when {
    tab?.route == HomeRoute || destination == null -> R.string.app_name
    tab != null -> tab.label
    destination.hasRoute(SettingsRoute::class) -> R.string.settings
    destination.hasRoute(TeamsRoute::class) -> R.string.other_teams
    destination.hasRoute(LeagueDayRoute::class) -> R.string.league_day
    destination.hasRoute(TeamRoute::class) -> R.string.tab_team
    destination.hasRoute(NewsRoute::class) -> R.string.source_news
    destination.hasRoute(PlayerRoute::class) -> R.string.player
    destination.hasRoute(ReliabilityRoute::class) -> R.string.reliability
    destination.hasRoute(RinkRoute::class) -> R.string.rink_map
    else -> R.string.game
}

/** Chaque onglet garde sa position, mais on y revient toujours par sa première page. */
private fun NavHostController.toTab(route: Any) {
    while (currentDestination?.let { d -> TABS.none { d.hasRoute(it.type) } } == true && popBackStack()) Unit
    navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
    }
}

private class AppNavigator(private val nav: NavHostController, private val openWeb: (String) -> Unit) : Navigator {
    override fun game(id: Long) = nav.navigate(GameRoute(id)) { launchSingleTop = true }
    override fun player(id: Long) = nav.navigate(PlayerRoute(id)) { launchSingleTop = true }
    override fun team(abbrev: String) = if (abbrev == MY_TEAM) nav.toTab(TeamTabRoute) else nav.navigate(TeamRoute(abbrev)) { launchSingleTop = true }
    override fun open(route: Any) = nav.navigate(route) { launchSingleTop = true }
    override fun back() { nav.popBackStack() }
    override fun web(url: String) = openWeb(url)
}
