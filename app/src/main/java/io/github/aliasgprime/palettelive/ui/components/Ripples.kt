package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.model.PlayEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RIPPLE_MILLIS = 2_000
private const val RIPPLE_GAP_MILLIS = 200L
private const val RIPPLE_MAX = 12

/** Ondes en cours, par numéro d'événement. */
@Stable
class Ripples {
    internal val running = mutableStateMapOf<Int, Animatable<Float, AnimationVector1D>>()
}

/** Points apparus depuis le relevé précédent; aucun à la première lecture, où tout est déjà connu. */
fun newPoints(known: Set<Int>?, events: List<PlayEvent>): List<PlayEvent> =
    if (known == null) emptyList() else events.filter { it.eventId !in known }.takeLast(RIPPLE_MAX)

/**
 * Suit les événements d'un match et lance une onde autour de chaque nouveau point. Il faut lui donner tous les
 * événements, même ceux qu'un filtre cache : sinon, les réafficher les ferait passer pour nouveaux.
 * Android supprime ces animations si l'utilisateur les a désactivées dans le téléphone.
 */
@Composable
fun rememberRipples(gameId: Long?, events: List<PlayEvent>?): Ripples {
    val ripples = remember(gameId) { Ripples() }
    val known = remember(gameId) { arrayOfNulls<Set<Int>>(1) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(ripples, events) {
        if (events == null) return@LaunchedEffect
        val fresh = newPoints(known[0], events)
        known[0] = events.mapTo(HashSet()) { it.eventId }
        // Un relevé en direct apporte souvent plusieurs points : les ondes partent l'une après l'autre.
        fresh.forEachIndexed { index, event ->
            scope.launch {
                delay(index * RIPPLE_GAP_MILLIS)
                val progress = Animatable(0f)
                ripples.running[event.eventId] = progress
                try {
                    progress.animateTo(1f, tween(RIPPLE_MILLIS, easing = LinearEasing))
                } finally {
                    ripples.running.remove(event.eventId)
                }
            }
        }
    }
    return ripples
}

/** Deux cercles qui s'élargissent en s'effaçant. */
internal fun DrawScope.ripple(at: Offset, progress: Float, color: Color) {
    for (start in listOf(0f, 0.35f)) {
        val wave = (progress - start) / 0.65f
        if (wave <= 0f || wave >= 1f) continue
        val spread = 1 - (1 - wave) * (1 - wave)
        drawCircle(color, (4 + 24 * spread).dp.toPx(), at, 1 - wave, Stroke((3.5f - 2.5f * wave).dp.toPx()))
    }
}
