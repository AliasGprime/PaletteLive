package io.github.aliasgprime.palettelive.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.container
import io.github.aliasgprime.palettelive.live.Notifier

private val SMALL = DpSize(110.dp, 90.dp)
private val SMALL_TALL = DpSize(110.dp, 150.dp)
private val MEDIUM = DpSize(230.dp, 90.dp)
private val MEDIUM_TALL = DpSize(230.dp, 150.dp)

private val Night = Color(0xFF10214A)
private val White = ColorProvider(Color.White)
private val Muted = ColorProvider(Color(0xFFBECBEA))
private val Red = ColorProvider(Color(0xFFFF8A8F))

/** Prochain match, score en direct ou dernier résultat. Même contenu pour les deux formats. */
class PaletteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, SMALL_TALL, MEDIUM, MEDIUM_TALL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val updater = context.container.widget
        updater.refresh()
        provideContent {
            val model by updater.model.collectAsState()
            Content(model)
        }
    }
}

@Composable
private fun Content(model: WidgetModel) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= MEDIUM.width
    val tall = LocalSize.current.height >= SMALL_TALL.height
    val updated = model.updatedAt?.let { context.getString(R.string.widget_updated, context.container.labels.time(it)) }
    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(Night).cornerRadius(24.dp)
            .clickable(actionStartActivity(Notifier.gameIntent(context, model.gameId)))
            .semantics { contentDescription = listOfNotNull(model.description.ifBlank { null }, updated).joinToString(". ") }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (model.heading == WidgetHeading.EMPTY) {
            Text(context.getString(R.string.widget_empty), style = text(14.sp.value, White, center = true))
            return@Column
        }
        val live = model.heading == WidgetHeading.LIVE
        Text(
            (if (live) "● " else "") + context.getString(
                when (model.heading) {
                    WidgetHeading.NEXT -> R.string.hero_next
                    WidgetHeading.LIVE -> R.string.hero_live
                    WidgetHeading.SIMULATION -> R.string.simulation
                    else -> R.string.hero_last
                },
            ),
            style = text(if (tall) 14f else 12f, if (live) Red else Muted),
            maxLines = 1,
        )
        val number = if (wide) (if (tall) 48f else 34f) else 26f
        val code = if (wide) (if (tall) 32f else 24f) else 18f
        if (tall && !wide) {
            // Format étroit et haut : une ligne par équipe, comme au tableau indicateur.
            TeamLine(model.away, model.awayScore)
            TeamLine(model.home, model.homeScore)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(model.away, style = text(code, White, bold = true))
            Spacer(GlanceModifier.width(if (wide) 14.dp else 6.dp))
            if (model.awayScore != null && model.homeScore != null) {
                Text("${model.awayScore}–${model.homeScore}", style = text(number, White, bold = true), maxLines = 1)
            } else {
                Text("@", style = text(code, Muted))
            }
            Spacer(GlanceModifier.width(if (wide) 14.dp else 6.dp))
            Text(model.home, style = text(code, White, bold = true))
        }
        val status = if (model.hidden) context.getString(R.string.score_hidden) else model.status
        Text(status, style = text(if (wide) (if (tall) 18f else 15f) else 14f, White, center = true), maxLines = 2)
        if (wide && model.detail != null) Text(model.detail, style = text(12f, Muted), maxLines = 1)
        if (updated != null) Text(updated, style = text(11f, Muted, center = true), maxLines = 1)
    }
}

@Composable
private fun TeamLine(team: String, score: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(team, style = text(28f, White, bold = true))
        if (score != null) {
            Spacer(GlanceModifier.width(16.dp))
            Text("$score", style = text(34f, White, bold = true))
        }
    }
}

private fun text(size: Float, color: ColorProvider, bold: Boolean = false, center: Boolean = false) = TextStyle(
    color = color,
    fontSize = size.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
    fontFamily = FontFamily("sans-serif-condensed"),
    textAlign = if (center) TextAlign.Center else null,
)

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaletteWidget()
}

class MediumWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaletteWidget()
}
