package io.github.aliasgprime.palettelive.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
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
import kotlinx.coroutines.launch

private val SMALL = DpSize(110.dp, 90.dp)
private val SMALL_TALL = DpSize(110.dp, 150.dp)
private val MEDIUM = DpSize(230.dp, 90.dp)
private val MEDIUM_TALL = DpSize(230.dp, 150.dp)

private val Night = Color(0xFF10214A)
private val White = ColorProvider(Color.White)
private val Muted = ColorProvider(Color(0xFFBECBEA))
private val Red = ColorProvider(Color(0xFFFF8A8F))

/** Match du jour, puis score en direct; invisible le reste du temps. Même contenu pour les deux formats. */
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
    if (model.heading == WidgetHeading.HIDDEN) {
        // Ni fond ni action : toucher un endroit vide de l'écran ne doit rien ouvrir.
        Box(GlanceModifier.fillMaxSize()) {}
        return
    }
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(Night).cornerRadius(24.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        Match(model)
        model.muted?.let { MuteButton(it) }
    }
}

/** Haut-parleur : coupe ou rétablit le son des alertes. L'icône change de forme, pas seulement de couleur. */
@Composable
private fun MuteButton(muted: Boolean) {
    val context = LocalContext.current
    Box(
        GlanceModifier.size(48.dp).clickable(actionRunCallback<ToggleMute>())
            .semantics { contentDescription = context.getString(if (muted) R.string.widget_unmute else R.string.widget_mute) }
            .padding(top = 7.dp, end = 7.dp),
        contentAlignment = Alignment.TopEnd,
    ) {
        Image(
            ImageProvider(if (muted) R.drawable.ic_sound_off else R.drawable.ic_sound_on),
            contentDescription = null,
            GlanceModifier.size(26.dp),
            colorFilter = ColorFilter.tint(if (muted) Red else White),
        )
    }
}

class ToggleMute : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        context.container.settings.toggleAlertsMuted()
        context.container.widget.refresh()
    }
}

@Composable
private fun Match(model: WidgetModel) {
    val context = LocalContext.current
    val wide = LocalSize.current.width >= MEDIUM.width
    val tall = LocalSize.current.height >= SMALL_TALL.height
    val updated = model.updatedAt?.let { context.getString(R.string.widget_updated, context.container.labels.time(it)) }
    Column(
        GlanceModifier.fillMaxSize()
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
                    WidgetHeading.LIVE -> R.string.hero_live
                    WidgetHeading.SIMULATION -> R.string.simulation
                    else -> R.string.hero_next
                },
            ),
            // Format étroit et bas : le titre laisse la place au haut-parleur.
            modifier = if (wide || tall || model.muted == null) GlanceModifier else GlanceModifier.fillMaxWidth().padding(end = 22.dp),
            style = text(if (tall) 14f else 12f, if (live) Red else Muted),
            maxLines = 1,
        )
        val number = if (wide) (if (tall) 48f else 34f) else 26f
        val code = if (wide) (if (tall) 32f else 24f) else 18f
        val logo = if (wide) (if (tall) 64.dp else 40.dp) else 32.dp
        if (tall && !wide) {
            // Format étroit et haut : une ligne par équipe, comme au tableau indicateur.
            TeamLine(model.away, model.awayLogo, model.awayScore)
            TeamLine(model.home, model.homeLogo, model.homeScore)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            TeamMark(model.away, model.awayLogo, logo, code)
            Spacer(GlanceModifier.width(if (wide) 14.dp else 6.dp))
            if (model.awayScore != null && model.homeScore != null) {
                Text("${model.awayScore}–${model.homeScore}", style = text(number, White, bold = true), maxLines = 1)
            } else {
                Text("@", style = text(code, Muted))
            }
            Spacer(GlanceModifier.width(if (wide) 14.dp else 6.dp))
            TeamMark(model.home, model.homeLogo, logo, code)
        }
        val status = if (model.hidden) context.getString(R.string.score_hidden) else model.status
        val size = if (wide) (if (tall) 18f else 15f) else 14f
        if (model.deadline != null && model.runningStatus != null) {
            RunningStatus(model.runningStatus, model.deadline, size)
        } else {
            Text(status, style = text(size, White, center = true), maxLines = 2)
        }
        if (wide && model.detail != null) Text(model.detail, style = text(12f, Muted), maxLines = 1)
        if (updated != null) Text(updated, style = text(11f, Muted, center = true), maxLines = 1)
    }
}

/** Android fait descendre ce chronomètre lui-même : ni réveil ni mise à jour du widget. */
@Composable
private fun RunningStatus(format: String, deadline: Long, size: Float) {
    val views = RemoteViews(LocalContext.current.packageName, R.layout.widget_clock)
    val base = SystemClock.elapsedRealtime() + deadline - System.currentTimeMillis()
    views.setChronometerCountDown(R.id.widget_clock, true)
    views.setChronometer(R.id.widget_clock, base, format, true)
    views.setTextViewTextSize(R.id.widget_clock, TypedValue.COMPLEX_UNIT_SP, size)
    // Sans cette précision, la vue prendrait toute la hauteur libre.
    AndroidRemoteViews(views, GlanceModifier.wrapContentSize())
}

/** Logo de l'équipe ou, à défaut, son code. Le widget entier porte déjà une description pour TalkBack. */
@Composable
private fun TeamMark(code: String, logo: Bitmap?, size: Dp, codeSize: Float) {
    if (logo == null) {
        Text(code, style = text(codeSize, White, bold = true), maxLines = 1)
    } else {
        Image(ImageProvider(logo), contentDescription = null, GlanceModifier.size(size), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun TeamLine(team: String, logo: Bitmap?, score: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TeamMark(team, logo, 52.dp, 28f)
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

abstract class PaletteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaletteWidget()

    /** Premier widget posé : ses alarmes sont à programmer. */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val container = context.container
        container.scope.launch { container.alerts.replan() }
    }
}

class SmallWidgetReceiver : PaletteWidgetReceiver()

class MediumWidgetReceiver : PaletteWidgetReceiver()
