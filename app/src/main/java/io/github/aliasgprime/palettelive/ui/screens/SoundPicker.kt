package io.github.aliasgprime.palettelive.ui.screens

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.live.*
import io.github.aliasgprime.palettelive.ui.LocalContainer

/** Son actuel d'une alerte. Toucher la ligne permet d'en choisir un autre. */
@Composable
fun SoundRow(channel: AlertChannel) {
    val notifier = LocalContainer.current.notifier
    val context = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    // Relu au retour des réglages d'Android, où le son peut aussi être changé.
    val resumed = rememberOnResume { System.nanoTime() }
    val current = remember(changes, resumed) { notifier.sound(channel) }
    var choosing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.sound_change), role = Role.Button) { choosing = true }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.sound), style = MaterialTheme.typography.bodyMedium)
        Text(
            remember(current) { soundName(context, current) },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (choosing) {
        SoundDialog(channel, current, onClose = { choosing = false }) { picked ->
            val accepted = notifier.setSound(channel, picked)
            if (accepted) {
                changes++
                choosing = false
            }
            accepted
        }
    }
}

@Composable
private fun SoundDialog(channel: AlertChannel, current: Uri?, onClose: () -> Unit, onPick: (Uri?) -> Boolean) {
    val context = LocalContext.current
    val preview = remember { SoundPreview(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { preview.stop() } }
    var selected by remember { mutableStateOf(current) }
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        if (result.resultCode == Activity.RESULT_OK && uri != null) selected = uri
    }
    val fixed = remember { AlertSound.entries.map { it.uri(context) } + PHONE_SOUND + null }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(channel.label)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                Text(stringResource(R.string.sound_hint), Modifier.padding(bottom = 8.dp))
                for (uri in if (selected in fixed) fixed else listOf(selected) + fixed) {
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(uri == selected, role = Role.RadioButton) {
                                selected = uri
                                preview.play(uri)
                            }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(uri == selected, onClick = null)
                        Text(remember(uri) { soundName(context, uri) }, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                TextButton(onClick = {
                    preview.stop()
                    try {
                        launcher.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, selected),
                        )
                    } catch (_: ActivityNotFoundException) {
                        refused = true
                    }
                }) { Text(stringResource(R.string.sound_from_phone)) }
                if (refused) Text(stringResource(R.string.sound_refused), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (selected == current) onClose() else refused = !onPick(selected) }) {
                Text(stringResource(R.string.sound_choose))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
