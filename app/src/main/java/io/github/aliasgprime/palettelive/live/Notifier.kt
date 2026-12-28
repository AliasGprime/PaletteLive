package io.github.aliasgprime.palettelive.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import io.github.aliasgprime.palettelive.MainActivity
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.model.*
import io.github.aliasgprime.palettelive.ui.Labels

/** Un canal par type d'alerte, réglable séparément dans Android. */
enum class AlertChannel(val id: String, @param:StringRes val label: Int, @param:StringRes val detail: Int, val importance: Int, val sound: AlertSound? = null) {
    REMINDER("rappel", R.string.channel_reminder, R.string.channel_reminder_detail, NotificationManagerCompat.IMPORTANCE_HIGH, AlertSound.BELL),
    START("debut", R.string.channel_start, R.string.channel_start_detail, NotificationManagerCompat.IMPORTANCE_HIGH, AlertSound.WHISTLE),
    MY_GOAL("but_canadiens", R.string.channel_my_goal, R.string.channel_my_goal_detail, NotificationManagerCompat.IMPORTANCE_HIGH, AlertSound.SIREN),
    OPPONENT_GOAL("but_adversaire", R.string.channel_opponent_goal, R.string.channel_opponent_goal_detail, NotificationManagerCompat.IMPORTANCE_HIGH, AlertSound.FALLING),
    FINAL("resultat", R.string.channel_final, R.string.channel_final_detail, NotificationManagerCompat.IMPORTANCE_HIGH, AlertSound.ORGAN),
    /** Remplace les précédents en mode muet : l'alerte s'affiche et vibre, sans son. */
    MUTED("muet", R.string.channel_muted, R.string.channel_muted_detail, NotificationManagerCompat.IMPORTANCE_HIGH),
    TRACKING("suivi", R.string.channel_tracking, R.string.channel_tracking_detail, NotificationManagerCompat.IMPORTANCE_LOW),
}

/** Là où aboutissent les alertes. Remplacé par une liste dans les tests. */
interface AlertSink {
    fun post(content: AlertContent)
}

class Notifier(private val context: Context, private val isMuted: () -> Boolean = { false }) : AlertSink {
    private val manager = NotificationManagerCompat.from(context)
    private val system = context.getSystemService<NotificationManager>()!!
    private val res get() = context.resources

    /**
     * Crée les canaux manquants. Android fige le son d'un canal à sa création : en changer oblige à créer un nouveau
     * canal, dont l'identifiant porte un suffixe. Un canal sans suffixe date d'avant les sons au choix.
     */
    fun createChannels() {
        for (type in AlertChannel.entries) {
            val existing = channel(type)
            when {
                existing == null -> create(type, type.sound?.uri(context), null)
                type.sound != null && existing.id == type.id && existing.sound == PHONE_SOUND ->
                    setSound(type, type.sound.uri(context))
            }
        }
    }

    private fun channel(type: AlertChannel): NotificationChannel? = system.notificationChannels
        .filter { it.id == type.id || it.id.startsWith("${type.id}.") }
        .maxByOrNull { it.id.substringAfter('.', "0").toLongOrNull() ?: 0 }

    private fun create(type: AlertChannel, sound: Uri?, previous: NotificationChannel?) {
        val last = previous?.id?.substringAfter('.', "0")?.toLongOrNull() ?: 0
        val id = if (type.sound == null) type.id else "${type.id}.${maxOf(System.currentTimeMillis(), last + 1)}"
        val isAlert = type != AlertChannel.TRACKING
        system.createNotificationChannel(
            NotificationChannel(id, context.getString(type.label), previous?.importance ?: type.importance).apply {
                description = context.getString(type.detail)
                setShowBadge(previous?.canShowBadge() ?: isAlert)
                enableVibration(previous?.shouldVibrate() ?: isAlert)
                if (isAlert) setSound(sound, ALERT_AUDIO)
            },
        )
    }

    fun sound(type: AlertChannel): Uri? = channel(type)?.sound

    /** Remplace le son en gardant les autres réglages du canal. Faux si Android refuse ce fichier. */
    fun setSound(type: AlertChannel, sound: Uri?): Boolean {
        val previous = channel(type)
        try {
            create(type, sound, previous)
        } catch (_: SecurityException) {
            return false
        }
        previous?.let { system.deleteNotificationChannel(it.id) }
        return true
    }

    fun allowed(): Boolean = manager.areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )

    fun blockedChannels(): List<AlertChannel> = AlertChannel.entries.filter {
        channel(it)?.importance == NotificationManagerCompat.IMPORTANCE_NONE
    }

    private fun isShown(tag: String) =
        context.getSystemService<NotificationManager>()?.activeNotifications.orEmpty().any { it.tag == tag }

    /** Un type d'alerte déjà sans son, discret ou bloqué dans Android garde son propre canal, même en mode muet. */
    private fun channelFor(type: AlertChannel): String {
        val own = channel(type) ?: return type.id
        val audible = own.sound != null && own.importance >= NotificationManagerCompat.IMPORTANCE_DEFAULT
        return if (audible && isMuted()) AlertChannel.MUTED.id else own.id
    }

    @SuppressLint("MissingPermission") // Vérifiée par allowed().
    override fun post(content: AlertContent) {
        if (!allowed()) return
        if (content.sound == AlertContent.Sound.SILENT_UPDATE && !isShown(content.tag)) return
        val builder = NotificationCompat.Builder(context, channelFor(content.channel))
            .setSmallIcon(R.drawable.ic_stat_puck)
            .setColor(ContextCompat.getColor(context, R.color.alert_accent))
            .setContentTitle(content.title)
            .setContentText(content.text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.text))
            .setContentIntent(openGame(content.gameId))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(content.sound != AlertContent.Sound.AGAIN)
            .setSilent(content.sound == AlertContent.Sound.SILENT_UPDATE)
        if (content.gameId < 0) builder.setSubText(context.getString(R.string.simulation))
        manager.notify(content.tag, ALERT_ID, builder.build())
    }

    /** Notification permanente du suivi : score et temps, sans bruit. */
    fun ongoing(game: Game?, settings: Settings?, labels: Labels): Notification {
        val builder = NotificationCompat.Builder(context, AlertChannel.TRACKING.id)
            .setSmallIcon(R.drawable.ic_stat_puck)
            .setColor(ContextCompat.getColor(context, R.color.alert_accent))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setRequestPromotedOngoing(true)
            .addAction(0, context.getString(R.string.tracking_stop), stopTracking())
        if (game == null) {
            return builder.setContentTitle(context.getString(R.string.tracking_starting)).build()
        }
        val hidden = settings?.hides(game.id, game.startMillis) == true
        val away = game.away
        val home = game.home
        val scored = away.score != null && home.score != null && !game.phase.isAhead
        val title = if (scored && !hidden) {
            res.getString(R.string.tracking_score, away.team.name, away.score, home.team.name, home.score)
        } else {
            res.getString(R.string.tracking_matchup, away.team.name, home.team.name)
        }
        val text = when {
            game.phase.isAhead -> res.getString(R.string.tracking_soon, labels.gameTime(game))
            hidden -> res.getString(R.string.score_hidden)
            else -> labels.stateWithClock(game)
        }
        builder.setContentTitle(title).setContentText(text).setContentIntent(openGame(game.id))
        if (scored && !hidden) builder.setShortCriticalText("${away.score}-${home.score}")
        if (game.id < 0) builder.setSubText(context.getString(R.string.simulation))
        return builder.build()
    }

    @SuppressLint("MissingPermission")
    fun updateOngoing(notification: Notification) {
        if (allowed()) manager.notify(TRACKING_ID, notification)
    }

    /** Efface les alertes de la simulation précédente. */
    fun clearSimulated() {
        context.getSystemService<NotificationManager>()?.activeNotifications.orEmpty()
            .filter { it.id == ALERT_ID && it.tag?.contains("--") == true }
            .forEach { manager.cancel(it.tag, it.id) }
    }

    private fun openGame(gameId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        gameId.toInt(),
        gameIntent(context, gameId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopTracking(): PendingIntent = PendingIntent.getService(
        context,
        0,
        Intent(context, MatchTrackingService::class.java).setAction(MatchTrackingService.ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val TRACKING_ID = 10
        private const val ALERT_ID = 1

        fun gameIntent(context: Context, gameId: Long?): Intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (gameId != null) putExtra(MainActivity.EXTRA_GAME_ID, gameId) }
    }
}
