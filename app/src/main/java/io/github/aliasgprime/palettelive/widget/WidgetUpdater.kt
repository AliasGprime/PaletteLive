package io.github.aliasgprime.palettelive.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.getSystemService
import androidx.glance.appwidget.updateAll
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.store.SettingsStore
import io.github.aliasgprime.palettelive.logic.HeroState
import io.github.aliasgprime.palettelive.logic.heroState
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.Labels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Tout ce que le widget affiche, déjà mis en mots. */
data class WidgetModel(
    val gameId: Long? = null,
    val heading: WidgetHeading = WidgetHeading.EMPTY,
    val away: String = "",
    val home: String = "",
    /** Absents tant qu'ils ne sont pas chargés, ou si « Logos et photos » est désactivé : le code de l'équipe les remplace. */
    val awayLogo: Bitmap? = null,
    val homeLogo: Bitmap? = null,
    val logoUrls: List<String> = emptyList(),
    val awayScore: Int? = null,
    val homeScore: Int? = null,
    /** Heure de la mise au jeu, période et temps, ou « Final ». */
    val status: String = "",
    val detail: String? = null,
    val hidden: Boolean = false,
    val updatedAt: Long? = null,
    val description: String = "",
)

enum class WidgetHeading { NEXT, LIVE, RESULT, BREAK, EMPTY, SIMULATION }

class WidgetUpdater(
    private val context: Context,
    private val repository: Repository,
    private val settings: SettingsStore,
    private val labels: Labels,
    private val logos: WidgetLogos,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _model = MutableStateFlow(WidgetModel())
    val model: StateFlow<WidgetModel> = _model

    /** Dernier relevé sorti du délai anti-divulgâcheur. Le widget ne doit jamais devancer les alertes. */
    @Volatile
    private var live: Pair<Game, Long>? = null

    fun isPlaced(): Boolean {
        val manager = context.getSystemService<AppWidgetManager>() ?: return false
        return RECEIVERS.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    /** Suit le calendrier et les réglages tant que l'application vit. */
    suspend fun watch() {
        val relevant = settings.flow.map { listOf(it.hideScores, it.revealedBefore, it.revealedGames, it.spoilerDelaySeconds, it.images) }
            .distinctUntilChanged()
        combine(relevant, repository.schedule().state.map { it.fetchedAt }.distinctUntilChanged()) { _, _ -> }
            .collect { refresh() }
    }

    /** Relevé en direct, ou `null` quand le suivi s'arrête. */
    suspend fun publish(game: Game?) {
        live = game?.let { it to clock() }
        refresh()
    }

    suspend fun refresh() {
        show()
        // Le score d'abord : un logo lent ne le retarde jamais.
        if (isPlaced() && logos.load(_model.value.logoUrls)) show()
    }

    private suspend fun show() {
        val next = compute()
        val previous = _model.value
        _model.value = next
        if (next != previous && isPlaced()) PaletteWidget().updateAll(context)
    }

    private suspend fun compute(): WidgetModel {
        val model = content()
        if (!settings.current().images) return model.copy(logoUrls = emptyList())
        return model.copy(awayLogo = logos.get(model.logoUrls.getOrNull(0)), homeLogo = logos.get(model.logoUrls.getOrNull(1)))
    }

    private suspend fun content(): WidgetModel {
        val resource = repository.schedule()
        val games = resource.cached()
        val current = settings.current()
        val now = clock()
        val tracked = live
        if (tracked != null) return of(tracked.first, WidgetHeading.LIVE, tracked.second, hidesScore(tracked.first, current))
        if (games == null) return WidgetModel()
        val at = resource.state.value.fetchedAt
        return when (val hero = heroState(games, now)) {
            is HeroState.Live -> {
                // Sans suivi, le calendrier peut devancer le délai anti-divulgâcheur : on tait le score.
                val early = current.spoilerDelaySeconds > 0
                of(hero.game, WidgetHeading.LIVE, at, hidesScore(hero.game, current) || early)
            }
            is HeroState.Upcoming -> of(hero.game, WidgetHeading.NEXT, at, false)
            is HeroState.Result -> of(hero.game, WidgetHeading.RESULT, at, hidesScore(hero.game, current))
            is HeroState.Break -> hero.next?.let { of(it, WidgetHeading.NEXT, at, false) }
                ?: hero.last?.let { of(it, WidgetHeading.BREAK, at, hidesScore(it, current)) }
                ?: WidgetModel()
        }
    }

    private fun hidesScore(game: Game, s: io.github.aliasgprime.palettelive.data.store.Settings) = s.hides(game.id, game.startMillis)

    private fun of(game: Game, heading: WidgetHeading, at: Long?, hidden: Boolean): WidgetModel {
        val ahead = game.phase.isAhead
        return WidgetModel(
            gameId = game.id,
            heading = when {
                game.id < 0 -> WidgetHeading.SIMULATION
                game.phase == GamePhase.FINAL && heading == WidgetHeading.LIVE -> WidgetHeading.RESULT
                ahead -> WidgetHeading.NEXT
                else -> heading
            },
            away = game.away.team.abbrev,
            home = game.home.team.abbrev,
            logoUrls = listOf(game.away.team, game.home.team).map { it.darkLogo ?: it.logo.orEmpty() }.takeIf { it.none(String::isEmpty) }.orEmpty(),
            awayScore = game.away.score.takeIf { !hidden && !ahead },
            homeScore = game.home.score.takeIf { !hidden && !ahead },
            status = when {
                ahead -> labels.gameDayTime(game)
                hidden -> ""
                else -> labels.stateWithClock(game)
            },
            detail = if (ahead || game.phase.isLive) labels.broadcasts(game) else null,
            hidden = hidden && !ahead,
            updatedAt = at,
            description = labels.describe(game, hidden),
        )
    }

    private companion object {
        val RECEIVERS = listOf(SmallWidgetReceiver::class.java, MediumWidgetReceiver::class.java)
    }
}
