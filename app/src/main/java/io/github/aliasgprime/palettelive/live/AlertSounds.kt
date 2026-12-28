package io.github.aliasgprime.palettelive.live

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import io.github.aliasgprime.palettelive.R

/** Sons originaux fournis avec l'application, fabriqués par `tools/sons.py`. */
enum class AlertSound(@param:StringRes val label: Int, @param:RawRes private val file: Int) {
    SIREN(R.string.sound_siren, R.raw.son_sirene),
    WHISTLE(R.string.sound_whistle, R.raw.son_sifflet),
    FALLING(R.string.sound_falling, R.raw.son_descente),
    ORGAN(R.string.sound_organ, R.raw.son_orgue),
    BELL(R.string.sound_bell, R.raw.son_cloche),
    POST(R.string.sound_post, R.raw.son_poteau),
    DRUMS(R.string.sound_drums, R.raw.son_tambours),
    ;

    /** Par nom et non par numéro : le numéro d'une ressource change d'une version à l'autre. */
    fun uri(context: Context): Uri = "android.resource://${context.packageName}/raw/${context.resources.getResourceEntryName(file)}".toUri()
}

val PHONE_SOUND: Uri = Settings.System.DEFAULT_NOTIFICATION_URI

val ALERT_AUDIO: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

fun soundName(context: Context, uri: Uri?): String = when (uri) {
    null -> context.getString(R.string.sound_none)
    PHONE_SOUND -> context.getString(R.string.sound_phone)
    else -> AlertSound.entries.firstOrNull { it.uri(context) == uri }?.let { context.getString(it.label) }
        ?: ringtone(context, uri)?.getTitle(context)
        ?: context.getString(R.string.sound_other)
}

private fun ringtone(context: Context, uri: Uri): Ringtone? = try {
    RingtoneManager.getRingtone(context, uri)
} catch (_: RuntimeException) {
    null // Fichier supprimé ou devenu inaccessible.
}

/** Écoute d'un son avant de le choisir. */
class SoundPreview(private val context: Context) {
    private var playing: Ringtone? = null

    fun play(uri: Uri?) {
        stop()
        playing = uri?.let { ringtone(context, it) }?.apply {
            audioAttributes = ALERT_AUDIO
            play()
        }
    }

    fun stop() {
        playing?.stop()
        playing = null
    }
}
