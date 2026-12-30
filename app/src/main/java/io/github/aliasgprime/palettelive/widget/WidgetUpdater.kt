package io.github.aliasgprime.palettelive.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import androidx.core.content.getSystemService
import androidx.glance.appwidget.updateAll
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.store.SettingsStore
import io.github.aliasgprime.palettelive.logic.runningClock
import io.github.aliasgprime.palettelive.logic.widgetWindow
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.Labels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    /** Heure de la mise au jeu, ou période et temps. */
    val status: String = "",
    /** Si le temps défile : `%s` est remplacé par le temps qui reste avant `deadline`. */
    val runningStatus: String? = null,
    val deadline: Long? = null,
    val detail: String? = null,
    val hidden: Boolean = false,
    val updatedAt: Long? = null,
    val description: String = "",
    /** `null` si les alertes sont désactivées : le haut-parleur n'aurait aucun effet. */
    val muted: Boolean? = null,
)

/** `HIDDEN` : aucun match à montrer, le widget est invisible. `EMPTY` : le calendrier n'a jamais été chargé. */
enum class WidgetHeading { NEXT, LIVE, HIDDEN, EMPTY, SIMULATION }

class WidgetUpdater(
    private val context: Context,
    private val repository: Repository,
    private val settings: SettingsStore,
    private val labels: Labels,
    private val logos: WidgetLogos,
    private val isFinished: suspend (Long) -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** Deux calculs croisés pourraient sinon remettre l'ancien état du haut-parleur ou du score. */
    private val mutex = Mutex()

    private val _model = MutableStateFlow(WidgetModel())
    val model: StateFlow<WidgetModel> = _model

    /** Dernier relevé sorti du délai anti-divulgâcheur. Le widget ne doit jamais devancer les alertes. */
    @Volatile
    private var live: Reading? = null

    /** `clockAt` : moment où le temps affiché était exact. */
    private data class Reading(val game: Game, val at: Long, val clockAt: Long)

    val isFollowing: Boolean get() = live != null

    fun isPlaced(): Boolean {
        val manager = context.getSystemService<AppWidgetManager>() ?: return false
        return RECEIVERS.any { manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    /** Suit le calendrier et les réglages tant que l'application vit. */
    suspend fun watch() {
        val relevant = settings.flow.map { listOf(it.hideScores, it.revealedBefore, it.revealedGames, it.spoilerDelaySeconds, it.images, it.alertsEnabled, it.alertsMuted) }
            .distinctUntilChanged()
        combine(relevant, repository.schedule().state.map { it.fetchedAt }.distinctUntilChanged()) { _, _ -> }
            .collect { refresh() }
    }

    /** Relevé en direct, ou `null` quand le suivi s'arrête. */
    suspend fun publish(game: Game?, at: Long = clock(), clockAt: Long = at) {
        live = game?.let { Reading(it, at, clockAt) }
        refresh()
    }

    /** Appelé régulièrement par le suivi : arrête le chronomètre avant zéro, ou si la LNH ne répond plus. */
    suspend fun checkClock() {
        val deadline = _model.value.deadline ?: return
        val (game, _, clockAt) = live ?: return
        if (runningClock(game, clockAt, clock(), deadline).deadline == null) show()
    }

    suspend fun refresh() {
        show()
        // Le score d'abord : un logo lent ne le retarde jamais.
        if (isPlaced() && logos.load(_model.value.logoUrls)) show()
    }

    private suspend fun show() {
        val changed = mutex.withLock {
            val next = compute()
            val previous = _model.value
            _model.value = next
            next != previous
        }
        if (changed && isPlaced()) PaletteWidget().updateAll(context)
    }

    private suspend fun compute(): WidgetModel {
        val current = settings.current()
        val content = content()
        val visible = content.heading != WidgetHeading.HIDDEN && content.heading != WidgetHeading.EMPTY
        val model = content.copy(muted = current.alertsMuted.takeIf { visible && current.alertsEnabled })
        if (!current.images) return model.copy(logoUrls = emptyList())
        return model.copy(awayLogo = logos.get(model.logoUrls.getOrNull(0)), homeLogo = logos.get(model.logoUrls.getOrNull(1)))
    }

    private suspend fun content(): WidgetModel {
        val resource = repository.schedule()
        val games = resource.cached()
        val current = settings.current()
        val now = clock()
        val tracked = live
        if (tracked != null) {
            val (game, at, clockAt) = tracked
            if (!game.phase.isLive && !game.phase.isAhead) return HIDDEN
            val hidden = hidesScore(game, current)
            // Le temps ne défile que pendant le suivi, qui peut l'arrêter.
            val run = runningClock(game, clockAt, now, _model.value.deadline)
            val model = of(run.game, at, hidden)
            if (run.deadline == null || hidden) return model
            val clock = game.clock ?: return model
            return model.copy(deadline = run.deadline, runningStatus = labels.stateWithClock(game.copy(clock = clock.copy(remaining = "%s"))))
        }
        if (games == null) return WidgetModel()
        val at = resource.state.value.fetchedAt
        val game = widgetWindow(unfinished(games, now), now).game ?: return HIDDEN
        // Sans suivi, le calendrier peut devancer le délai anti-divulgâcheur : on tait le score.
        val early = game.phase.isLive && current.spoilerDelaySeconds > 0
        return of(game, at, hidesScore(game, current) || early)
    }

    /** Prochain moment où le widget doit apparaître ou être revérifié. */
    suspend fun nextCheck(): Long? {
        val games = repository.schedule().cached() ?: return null
        val now = clock()
        return widgetWindow(unfinished(games, now), now).nextCheck
    }

    /** Le suivi connaît la fin d'un match avant le calendrier en cache. */
    private suspend fun unfinished(games: List<Game>, now: Long) =
        games.filterNot { it.startMillis in now - DAY..now && isFinished(it.id) }

    private fun hidesScore(game: Game, s: io.github.aliasgprime.palettelive.data.store.Settings) = s.hides(game.id, game.startMillis)

    private fun of(game: Game, at: Long?, hidden: Boolean): WidgetModel {
        val ahead = game.phase.isAhead
        return WidgetModel(
            gameId = game.id,
            heading = when {
                game.id < 0 -> WidgetHeading.SIMULATION
                ahead -> WidgetHeading.NEXT
                else -> WidgetHeading.LIVE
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
        const val DAY = 24 * 3_600_000L
        val HIDDEN = WidgetModel(heading = WidgetHeading.HIDDEN)
        val RECEIVERS = listOf(SmallWidgetReceiver::class.java, MediumWidgetReceiver::class.java)
    }
}
