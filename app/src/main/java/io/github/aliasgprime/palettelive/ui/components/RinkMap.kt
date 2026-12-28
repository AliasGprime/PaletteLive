package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.model.*
import kotlin.math.sqrt

// La glace reste claire dans les deux thèmes : les points gardent le même contraste.
val Ice = Color(0xFFF6F9FF)
private val Boards = Color(0xFF8A97B0)
private val RedPaint = Color(0x55D0455A)
private val BluePaint = Color(0x554573CC)
val RedPoint = Color(0xFFC2102B)
val BluePoint = Color(0xFF1746B0)

/**
 * Couleur de chaque catégorie, choisie par l'utilisateur (`custom`) ou d'origine, sur la carte détaillée. Toutes ressortent sur la glace (contraste d'au moins 3). Pour
 * un daltonien, but et mise en échec se rapprochent, mais les buts sont plus gros. La liste sous la carte sert de légende.
 */
fun kindColor(kind: String, custom: Map<String, Int> = emptyMap()): Color = custom[kind]?.let { Color(it) } ?: when (kind) {
    "goal" -> Color(0xFFD4002A)
    "shot-on-goal" -> Color(0xFF0A84E0)
    "missed-shot", "failed-shot-attempt" -> Color(0xFFD97400)
    "blocked-shot" -> Color(0xFF5A1FA8)
    "faceoff" -> Color(0xFF808C9E)
    "hit" -> Color(0xFF6B3F14)
    "giveaway" -> Color(0xFFC4127E)
    "takeaway" -> Color(0xFF009A5E)
    else -> Color(0xFF111111)
}

/** Seuil réglé sur le brun et le noir d'origine, que la personne propriétaire confondait à la taille d'un point. */
private const val ALIKE = 46f

fun looksAlike(a: Color, b: Color): Boolean {
    val x = a.convert(ColorSpaces.CieLab)
    val y = b.convert(ColorSpaces.CieLab)
    val (l, m, n) = listOf(x.red - y.red, x.green - y.green, x.blue - y.blue)
    return sqrt(l * l + m * m + n * n) < ALIKE
}

/** Équipe en rouge : les Canadiens ou, dans un match entre deux autres équipes, l'équipe locale. */
val Game.redTeam: String get() = if (away.team.abbrev == MY_TEAM) MY_TEAM else home.team.abbrev

private const val LENGTH = 200f
private const val WIDTH = 85f

private fun place(spot: Spot, size: Size) = Offset(
    ((spot.x + LENGTH / 2) / LENGTH).coerceIn(0.01f, 0.99f) * size.width,
    ((WIDTH / 2 - spot.y) / WIDTH).coerceIn(0.02f, 0.98f) * size.height,
)

/**
 * Patinoire vue de haut, visiteur à gauche et équipe locale à droite. Rond rouge ou losange bleu : la forme distingue
 * les équipes autant que la couleur. Les buts sont plus gros.
 */
@Composable
fun RinkMap(
    game: Game,
    events: List<PlayEvent>,
    description: String,
    modifier: Modifier = Modifier,
    dimmed: List<PlayEvent> = emptyList(),
    selected: PlayEvent? = null,
    /** Si présent, une couleur par catégorie plutôt que par équipe; la forme distingue alors seule les équipes. */
    kindColors: Map<String, Int>? = null,
    ripples: Ripples? = null,
    onPick: ((PlayEvent) -> Unit)? = null,
) {
    val pick by rememberUpdatedState(onPick)
    val points by rememberUpdatedState(events)
    val current by rememberUpdatedState(selected)
    val red = game.redTeam
    val touch = if (onPick == null) Modifier else Modifier.pointerInput(Unit) {
        detectTapGestures { tap ->
            val area = Size(size.width.toFloat(), size.height.toFloat())
            val nearest = points.minByOrNull { (place(it.spot!!, area) - tap).getDistance() } ?: return@detectTapGestures
            if ((place(nearest.spot!!, area) - tap).getDistance() > 24.dp.toPx()) return@detectTapGestures
            // Les mises au jeu se superposent : toucher de nouveau passe à la suivante.
            val stack = points.filter { it.spot == nearest.spot }
            pick?.invoke(stack[(stack.indexOfFirst { it.eventId == current?.eventId } + 1) % stack.size])
        }
    }
    Canvas(modifier.fillMaxWidth().aspectRatio(LENGTH / WIDTH).semantics { contentDescription = description }.then(touch)) {
        drawIce()
        fun color(event: PlayEvent) = when {
            kindColors != null -> kindColor(event.kind, kindColors)
            event.team == red -> RedPoint
            else -> BluePoint
        }
        for (event in dimmed) point(place(event.spot!!, size), event.team == red, 2.5.dp.toPx(), 0.13f, color(event))
        for (event in events.sortedBy { it.kind == "goal" }) {
            val at = place(event.spot!!, size)
            val goal = event.kind == "goal"
            if (goal) point(at, event.team == red, 7.dp.toPx(), 1f, Color.White)
            point(at, event.team == red, if (goal) 5.5.dp.toPx() else 3.dp.toPx(), if (goal) 1f else 0.85f, color(event))
        }
        if (ripples != null) {
            for (event in events) ripples.running[event.eventId]?.let { ripple(place(event.spot!!, size), it.value, color(event)) }
        }
        selected?.spot?.let {
            val at = place(it, size)
            drawCircle(Color.White, 11.dp.toPx(), at, style = Stroke(5.dp.toPx()))
            drawCircle(Color.Black, 11.dp.toPx(), at, style = Stroke(2.dp.toPx()))
        }
    }
}

/** Rond pour l'équipe en rouge, losange pour l'autre. */
private fun DrawScope.point(at: Offset, red: Boolean, radius: Float, alpha: Float, color: Color) {
    if (red) {
        drawCircle(color, radius, at, alpha)
    } else {
        val r = radius * 1.25f
        val diamond = Path().apply {
            moveTo(at.x, at.y - r)
            lineTo(at.x + r, at.y)
            lineTo(at.x, at.y + r)
            lineTo(at.x - r, at.y)
            close()
        }
        drawPath(diamond, color, alpha)
    }
}

/** Dimensions réglementaires en pieds : 200 sur 85, coins de 28, lignes bleues à 25 du centre, lignes des buts à 89. */
private fun DrawScope.drawIce() {
    val foot = size.width / LENGTH
    val corner = CornerRadius(28 * foot)
    val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), corner)) }
    fun at(x: Float, y: Float) = place(Spot(x, y), size)
    clipPath(outline) {
        drawRect(Ice)
        val thin = 1.dp.toPx()
        for (x in listOf(-89f, 89f)) {
            drawLine(RedPaint, at(x, 42.5f), at(x, -42.5f), thin)
            val net = at(x, 0f)
            drawArc(
                BluePaint, if (x < 0) -90f else 90f, 180f, true,
                Offset(net.x - 6 * foot, net.y - 6 * foot), Size(12 * foot, 12 * foot),
            )
        }
        for (x in listOf(-25f, 25f)) drawLine(BluePaint, at(x, 42.5f), at(x, -42.5f), 2.5.dp.toPx())
        drawLine(RedPaint, at(0f, 42.5f), at(0f, -42.5f), 2.5.dp.toPx())
        drawCircle(BluePaint, 15 * foot, center, style = Stroke(thin))
        for (x in listOf(-69f, 69f)) for (y in listOf(-22f, 22f)) {
            drawCircle(RedPaint, 15 * foot, at(x, y), style = Stroke(thin))
            drawCircle(RedPaint, foot, at(x, y))
        }
        for (x in listOf(-20f, 20f)) for (y in listOf(-22f, 22f)) drawCircle(RedPaint, foot, at(x, y))
    }
    drawPath(outline, Boards, style = Stroke(1.5.dp.toPx()))
}

/** Nom de chaque équipe sous sa zone, avec la forme de ses points. */
@Composable
fun RinkLegend(game: Game, modifier: Modifier = Modifier, byKind: Boolean = false) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (side in listOf(game.away, game.home)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val red = side.team.abbrev == game.redTeam
                if (byKind) TeamPoint(red, MaterialTheme.colorScheme.onSurfaceVariant) else TeamPoint(red)
                Text(side.team.name, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun TeamPoint(red: Boolean, color: Color = if (red) RedPoint else BluePoint) {
    // Dans le thème sombre, un liseré clair détache la forme du fond.
    Canvas(Modifier.size(16.dp)) {
        point(center, red, 6.5.dp.toPx(), 1f, Color.White)
        point(center, red, 5.dp.toPx(), 1f, color)
    }
}
