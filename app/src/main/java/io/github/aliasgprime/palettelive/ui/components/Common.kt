package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.LoadError
import io.github.aliasgprime.palettelive.data.Loaded
import io.github.aliasgprime.palettelive.model.Outcome
import io.github.aliasgprime.palettelive.model.Team
import io.github.aliasgprime.palettelive.ui.LocalLabels
import io.github.aliasgprime.palettelive.ui.LocalSettings
import io.github.aliasgprime.palettelive.ui.LocalSpoilers
import io.github.aliasgprime.palettelive.ui.rememberNow
import io.github.aliasgprime.palettelive.ui.theme.LocalRink

/** Titre de section, souligné comme la ligne bleue et la ligne rouge d'une patinoire. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    val rink = LocalRink.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
                .padding(vertical = 6.dp)
                .drawBehind {
                    val y = size.height + 2.dp.toPx()
                    drawLine(rink.blueLine, Offset(0f, y), Offset(28.dp.toPx(), y), 3.dp.toPx())
                    drawLine(rink.red, Offset(32.dp.toPx(), y), Offset(42.dp.toPx(), y), 3.dp.toPx())
                },
        )
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    if (onClick == null) {
        Card(modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    } else {
        Card(onClick, modifier.fillMaxWidth(), shape = shape, colors = colors, content = content)
    }
}

/** Logo chargé depuis l'API ou, à défaut, écusson original avec le code de l'équipe. */
@Composable
fun TeamBadge(team: Team, size: Dp, modifier: Modifier = Modifier, onNight: Boolean = false) {
    val images = LocalSettings.current.images
    val darkSurface = onNight || MaterialTheme.colorScheme.background.red < 0.5f
    val url = if (darkSurface) team.darkLogo ?: team.logo else team.logo
    var failed by remember(url) { mutableStateOf(false) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (images && url != null && !failed) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Crest(team.abbrev, size)
        }
    }
}

@Composable
private fun Crest(code: String, size: Dp) {
    val shape = RoundedCornerShape(topStartPercent = 18, topEndPercent = 18, bottomStartPercent = 50, bottomEndPercent = 50)
    val fontSize = with(LocalDensity.current) { (size * 0.34f).toSp() }
    Box(
        Modifier.size(size * 0.92f).clip(shape).background(MaterialTheme.colorScheme.primary).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            code,
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, lineHeight = fontSize),
            maxLines = 1,
        )
    }
}

/** Résultat en lettre et en couleur : l'information ne dépend jamais de la couleur seule. */
@Composable
fun OutcomeChip(outcome: Outcome, modifier: Modifier = Modifier) {
    val labels = LocalLabels.current
    val rink = LocalRink.current
    val win = outcome == Outcome.WIN
    val long = labels.outcome(outcome, long = true)
    Box(
        modifier
            .sizeIn(minWidth = 32.dp, minHeight = 28.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (win) rink.win else MaterialTheme.colorScheme.surfaceVariant)
            .clearAndSetSemantics { contentDescription = long }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            labels.outcome(outcome),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = if (win) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun errorText(error: LoadError): String = stringResource(
    when (error) {
        LoadError.OFFLINE -> R.string.error_offline
        LoadError.SERVER -> R.string.error_server
        LoadError.FORMAT -> R.string.error_format
    },
)

/** Âge des données, avec la raison si la dernière mise à jour a échoué. */
@Composable
fun DataAge(loaded: Loaded<*>, modifier: Modifier = Modifier) {
    val fetchedAt = loaded.fetchedAt ?: return
    val now = maxOf(rememberNow(), fetchedAt)
    val age = LocalLabels.current.age(fetchedAt, now)
    val text = when (loaded.error) {
        LoadError.OFFLINE -> stringResource(R.string.offline_age, age)
        LoadError.SERVER -> stringResource(R.string.server_age, age)
        LoadError.FORMAT -> stringResource(R.string.format_age, age)
        null -> if (now - fetchedAt < 60_000) stringResource(R.string.updated_now) else stringResource(R.string.updated_ago, age)
    }
    Text(
        text,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = if (loaded.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

/** Contenu d'une ressource, ou son état de chargement ou d'erreur s'il n'y a rien à montrer. */
@Composable
fun <T : Any> LoadedContent(loaded: Loaded<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    val data = loaded.data
    when {
        data != null -> content(data)
        loaded.error != null -> Message(errorText(loaded.error), stringResource(R.string.retry), onRetry)
        else -> LoadingBox()
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.loading)
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = label })
    }
}

@Composable
fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null) OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Masque une section qui pourrait révéler un résultat lorsque le mode sans score est actif. */
@Composable
fun SpoilerGate(section: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val spoilers = LocalSpoilers.current
    if (!LocalSettings.current.hideScores || spoilers.isShown(section)) {
        content()
    } else {
        Panel(modifier) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.section_hidden), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { spoilers.show(section) }) { Text(stringResource(R.string.section_show)) }
            }
        }
    }
}

@Composable
fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in options) {
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Modifier.rowClick(onClick: (() -> Unit)?): Modifier =
    if (onClick == null) this else this.clickable(onClick = onClick)
