package io.github.aliasgprime.palettelive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.ui.LocalSettings

/** Photo chargée depuis l'API ou, à défaut, pastille avec les initiales. */
@Composable
fun PlayerPhoto(name: String, url: String?, size: Dp, modifier: Modifier = Modifier) {
    val images = LocalSettings.current.images
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        if (images && url != null && !failed) {
            AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
        } else {
            val font = with(LocalDensity.current) { (size * 0.36f).toSp() }
            Text(
                name.split(' ', '-').filter { it.isNotBlank() }.let { listOfNotNull(it.firstOrNull(), it.lastOrNull()) }
                    .joinToString("") { it.take(1) },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = font, lineHeight = font),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Ligne à deux niveaux, avec une image au début et une valeur ou une flèche à la fin. */
@Composable
fun LinkRow(
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    lead: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().rowClick(onClick).semantics(mergeDescendants = true) {}
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        lead?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (end != null) end() else if (onClick != null) {
            Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
