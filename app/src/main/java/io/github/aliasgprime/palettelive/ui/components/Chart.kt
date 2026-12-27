package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.ui.theme.LocalRink
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Courbe simple avec repères. Toucher ou glisser affiche la valeur d'un point; `detail` en donne le
 * texte. `reference` est la valeur finale d'une droite de comparaison partant de zéro.
 */
@Composable
fun LineChart(
    values: List<Float>,
    description: String,
    detail: (Int) -> String,
    modifier: Modifier = Modifier,
    xMax: Int = values.size,
    reference: Pair<Float, String>? = null,
    minY: Float = 0f,
    format: (Float) -> String = { it.roundToInt().toString() },
    xLabel: String? = null,
) {
    val rink = LocalRink.current
    val grid = MaterialTheme.colorScheme.outlineVariant
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val style = MaterialTheme.typography.labelSmall.copy(color = muted)
    val measurer = rememberTextMeasurer()
    var selected by remember(values) { mutableStateOf<Int?>(null) }
    val index = selected ?: values.lastIndex

    Column(modifier) {
        Text(if (values.isEmpty()) "" else detail(index), style = MaterialTheme.typography.titleSmall)
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .padding(top = 8.dp)
                .semantics { contentDescription = description }
                .pointerInput(values, xMax) {
                    val left = 34.dp.toPx()
                    fun pick(x: Float) {
                        val span = max(1, xMax - 1)
                        selected = ((x - left) / (size.width - left - 8.dp.toPx()) * span).roundToInt()
                            .coerceIn(0, values.lastIndex.coerceAtLeast(0))
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(values, xMax) {
                    val left = 34.dp.toPx()
                    detectHorizontalDragGestures { change, _ ->
                        val span = max(1, xMax - 1)
                        selected = ((change.position.x - left) / (size.width - left - 8.dp.toPx()) * span).roundToInt()
                            .coerceIn(0, values.lastIndex.coerceAtLeast(0))
                    }
                },
        ) {
            if (values.isEmpty()) return@Canvas
            val left = 34.dp.toPx()
            val bottom = size.height - 22.dp.toPx()
            val top = 6.dp.toPx()
            val right = size.width - 8.dp.toPx()
            val high = max(values.max(), reference?.first ?: 0f).coerceAtLeast(minY + 0.001f)
            val step = niceStep((high - minY) / 4)
            val maxY = minY + ceil((high - minY) / step) * step
            val span = max(1, xMax - 1)
            fun x(i: Int) = left + (right - left) * i / span
            fun y(v: Float) = bottom - (bottom - top) * ((v - minY) / (maxY - minY)).coerceIn(0f, 1f)

            var tick = minY
            while (tick <= maxY + step / 2) {
                drawLine(grid, Offset(left, y(tick)), Offset(right, y(tick)), 1.dp.toPx())
                val label = measurer.measure(format(tick), style)
                drawText(label, topLeft = Offset(left - 6.dp.toPx() - label.size.width, y(tick) - label.size.height / 2))
                tick += step
            }
            val first = measurer.measure("1", style)
            drawText(first, topLeft = Offset(left - first.size.width / 2, bottom + 4.dp.toPx()))
            val last = measurer.measure(listOfNotNull(xLabel, "$xMax").joinToString(" "), style)
            drawText(last, topLeft = Offset(right - last.size.width, bottom + 4.dp.toPx()))

            reference?.let { (value, _) ->
                drawLine(
                    rink.red,
                    Offset(x(0), y(minY + (value - minY) / xMax)),
                    Offset(x(span), y(value)),
                    2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
                )
            }
            val path = Path()
            values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
            drawPath(path, rink.blueLine, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val point = Offset(x(index), y(values[index]))
            if (selected != null) drawLine(muted, Offset(point.x, top), Offset(point.x, bottom), 1.dp.toPx())
            drawCircle(surface, 7.dp.toPx(), point)
            drawCircle(rink.blueLine, 5.dp.toPx(), point)
        }
        reference?.let { (_, label) ->
            Text("- - -  $label", style = MaterialTheme.typography.bodySmall, color = rink.red)
        }
    }
}

private fun niceStep(raw: Float): Float {
    if (raw <= 0f) return 1f
    val magnitude = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(raw.toDouble()))).toFloat()
    val unit = raw / magnitude
    return magnitude * when {
        unit <= 1f -> 1f
        unit <= 2f -> 2f
        unit <= 5f -> 5f
        else -> 10f
    }
}
