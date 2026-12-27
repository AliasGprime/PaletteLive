package io.github.aliasgprime.palettelive.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R

class StatColumn<T>(
    @param:StringRes val header: Int,
    /** Nom complet, lu par TalkBack à la place de l'abréviation. */
    @param:StringRes val description: Int,
    val width: Dp = 44.dp,
    val bold: Boolean = false,
    val value: (T) -> String,
)

/**
 * Tableau de statistiques : la première colonne reste en place et les autres défilent ensemble.
 * Chaque ligne se lit d'un bloc avec TalkBack.
 */
@Composable
fun <T> StatTable(
    rows: List<T>,
    columns: List<StatColumn<T>>,
    leadHeader: String,
    leadWidth: Dp,
    leadDescription: (T) -> String,
    lead: @Composable RowScope.(T) -> Unit,
    modifier: Modifier = Modifier,
    highlight: (T) -> Boolean = { false },
    dividerAfter: (Int) -> String? = { null },
    sorted: Int? = null,
    onSort: ((Int) -> Unit)? = null,
    onClick: ((T) -> Unit)? = null,
) {
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
    val scroll = rememberScrollState()
    val resources = LocalResources.current
    val mine = io.github.aliasgprime.palettelive.ui.theme.LocalRink.current.mine
    val rowHeight = 48.dp * scale.coerceAtMost(1.35f)
    val sortedText = stringResource(R.string.sorted)
    val headStyle = MaterialTheme.typography.labelMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Row(modifier.fillMaxWidth()) {
        Column(Modifier.width(leadWidth * scale.coerceAtMost(1.25f))) {
            Box(Modifier.height(rowHeight).padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
                Text(leadHeader, style = headStyle, color = muted)
            }
            rows.forEachIndexed { index, row ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val cells = columns.joinToString(". ") {
                    resources.getString(R.string.cell_a11y, resources.getString(it.description), it.value(row))
                }
                val text = leadDescription(row) + ". " + cells
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .background(if (highlight(row)) mine else Color.Transparent)
                        .rowClick(onClick?.let { { it(row) } })
                        .semantics(mergeDescendants = true) { contentDescription = text }
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) { Row(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { lead(row) } }
                dividerAfter(index)?.let { CutLabel(it, scale) }
            }
        }
        Column(Modifier.weight(1f).horizontalScroll(scroll)) {
            Row(Modifier.height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                columns.forEachIndexed { index, column ->
                    val name = stringResource(column.description)
                    val base = Modifier.width(column.width * scale).fillMaxHeight()
                    Box(
                        if (onSort != null) {
                            base.clickable(role = Role.Button) { onSort(index) }.semantics {
                                contentDescription = name
                                if (sorted == index) stateDescription = sortedText
                            }
                        } else {
                            base.clearAndSetSemantics {}
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(column.header) + if (sorted == index) " ▾" else "",
                            Modifier.clearAndSetSemantics {},
                            style = headStyle,
                            fontWeight = if (sorted == index) FontWeight.Bold else FontWeight.Medium,
                            color = if (sorted == index) MaterialTheme.colorScheme.primary else muted,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            val total = columns.fold(0.dp) { sum, c -> sum + c.width } * scale
            rows.forEachIndexed { index, row ->
                HorizontalDivider(Modifier.width(total), color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .height(rowHeight)
                        .background(if (highlight(row)) mine else Color.Transparent)
                        // Le nom, à gauche, porte déjà l'action et la description complète pour TalkBack.
                        .then(
                            if (onClick != null) {
                                Modifier.pointerInput(row) { detectTapGestures { onClick(row) } }
                            } else {
                                Modifier
                            },
                        )
                        .clearAndSetSemantics {},
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    columns.forEachIndexed { i, column ->
                        Text(
                            column.value(row),
                            Modifier.width(column.width * scale),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (column.bold || sorted == i) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Visible,
                            softWrap = false,
                        )
                    }
                }
                if (dividerAfter(index) != null) CutLabel("", scale, Modifier.width(total))
            }
        }
    }
}

/** Ligne rouge de la patinoire : limite des séries. */
@Composable
private fun CutLabel(text: String, scale: Float, modifier: Modifier = Modifier) {
    val red = io.github.aliasgprime.palettelive.ui.theme.LocalRink.current.red
    Column(modifier.fillMaxWidth().height(24.dp * scale)) {
        HorizontalDivider(thickness = 3.dp, color = red)
        if (text.isNotEmpty()) {
            Text(
                text,
                Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.labelSmall,
                color = red,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
