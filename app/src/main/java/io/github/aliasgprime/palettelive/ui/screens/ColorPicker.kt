package io.github.aliasgprime.palettelive.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.ui.LocalLabels
import io.github.aliasgprime.palettelive.ui.components.*

/** Catégories de la carte, dans l'ordre de la liste. */
val RINK_KINDS = listOf(
    "goal", "shot-on-goal", "missed-shot", "blocked-shot", "faceoff", "hit", "giveaway", "takeaway", "penalty",
)

private class Swatch(val argb: Long, @param:StringRes val name: Int)

private val SWATCHES = listOf(
    Swatch(0xFFD4002A, R.string.color_red),
    Swatch(0xFFD97400, R.string.color_orange),
    Swatch(0xFFE8C000, R.string.color_yellow),
    Swatch(0xFF6BBF2A, R.string.color_light_green),
    Swatch(0xFF009A5E, R.string.color_green),
    Swatch(0xFF00B8C4, R.string.color_turquoise),
    Swatch(0xFF0A84E0, R.string.color_blue),
    Swatch(0xFF1B2F8F, R.string.color_navy),
    Swatch(0xFF5A1FA8, R.string.color_purple),
    Swatch(0xFFC4127E, R.string.color_magenta),
    Swatch(0xFFF57FBF, R.string.color_pink),
    Swatch(0xFF6B3F14, R.string.color_brown),
    Swatch(0xFF808C9E, R.string.color_grey),
    Swatch(0xFF111111, R.string.color_black),
)

/** Choix de la couleur d'une catégorie : des couleurs prêtes, puis trois curseurs pour toutes les autres. */
@Composable
fun ColorPicker(kind: String, custom: Map<String, Int>, onPick: (Int?) -> Unit, onClose: () -> Unit) {
    val labels = LocalLabels.current
    val start = remember { hsv(kindColor(kind, custom).toArgb()) }
    var hue by rememberSaveable { mutableFloatStateOf(start[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(start[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(start[2]) }
    val color = Color.hsv(hue, saturation, brightness)
    fun choose(value: Color) {
        val (h, s, v) = hsv(value.toArgb())
        hue = h
        saturation = s
        brightness = v
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(labels.eventGroup(kind)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(Ice).padding(12.dp),
                    Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                ) {
                    TeamPoint(true, color)
                    TeamPoint(false, color)
                }
                val alike = RINK_KINDS.filter { it != kind && looksAlike(color, kindColor(it, custom)) }
                Text(
                    when {
                        looksAlike(color, Ice) -> stringResource(R.string.color_pale)
                        alike.isNotEmpty() -> stringResource(R.string.color_alike, alike.joinToString { labels.eventGroup(it) })
                        else -> stringResource(R.string.color_distinct)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(Modifier.selectableGroup()) {
                    for (swatch in SWATCHES) {
                        val value = Color(swatch.argb)
                        val selected = value.toArgb() == color.toArgb()
                        val name = stringResource(swatch.name)
                        Box(
                            Modifier.size(48.dp)
                                .selectable(selected, role = Role.RadioButton) { choose(value) }
                                .semantics { contentDescription = name }
                                .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .padding(7.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                .background(value, CircleShape),
                        )
                    }
                }
                ColorSlider(R.string.color_hue, hue, 0f..360f, (0..360 step 60).map { Color.hsv(it.toFloat(), 1f, 1f) }) {
                    hue = it
                    // Sur du noir ou du gris, changer la teinte ne se verrait pas.
                    if (saturation < 0.3f) saturation = 0.8f
                    if (brightness < 0.3f) brightness = 0.8f
                }
                ColorSlider(R.string.color_saturation, saturation, 0f..1f, listOf(0f, 1f).map { Color.hsv(hue, it, brightness) }) { saturation = it }
                ColorSlider(R.string.color_brightness, brightness, 0f..1f, listOf(0f, 1f).map { Color.hsv(hue, saturation, it) }) { brightness = it }
                TextButton(onClick = { choose(kindColor(kind)) }) { Text(stringResource(R.string.color_reset)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Revenir à la couleur d'origine efface le choix plutôt que de l'enregistrer.
                onPick(color.toArgb().takeIf { it != kindColor(kind).toArgb() })
                onClose()
            }) { Text(stringResource(R.string.sound_choose)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ColorSlider(@StringRes label: Int, value: Float, range: ClosedFloatingPointRange<Float>, colors: List<Color>, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    Column {
        Text(name, style = MaterialTheme.typography.bodySmall)
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxWidth().height(14.dp).background(Brush.horizontalGradient(colors), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
            Slider(
                value, onChange, Modifier.semantics { contentDescription = name }, valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurface,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
            )
        }
    }
}

private fun hsv(argb: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }
