package io.github.aliasgprime.palettelive

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.store.Settings
import io.github.aliasgprime.palettelive.live.*
import io.github.aliasgprime.palettelive.ui.Labels
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class NotifierTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService<NotificationManager>()!!
    private val notifier = Notifier(app)

    private fun content(title: String, sound: AlertContent.Sound = AlertContent.Sound.NORMAL) =
        AlertContent(AlertChannel.MY_GOAL, "but-1-5", title, "texte", 1, sound)

    @Before
    fun setUp() {
        notifier.createChannels()
    }

    @Test
    fun oneChannelPerAlertType() {
        notifier.createChannels()
        assertEquals(AlertChannel.entries.size, manager.notificationChannels.size)
        val sounds = AlertChannel.entries.filter { it.sound != null }.map { notifier.sound(it) }
        assertEquals(5, sounds.filterNotNull().toSet().size)
    }

    @Test
    fun soundChangeKeepsOtherSettingsAndOtherAlerts() {
        val before = notifier.sound(AlertChannel.OPPONENT_GOAL)
        repeat(3) { assertTrue(notifier.setSound(AlertChannel.MY_GOAL, AlertSound.DRUMS.uri(app))) }
        assertEquals(AlertSound.DRUMS.uri(app), notifier.sound(AlertChannel.MY_GOAL))
        assertEquals(before, notifier.sound(AlertChannel.OPPONENT_GOAL))
        assertEquals(AlertChannel.entries.size, manager.notificationChannels.size)
        notifier.setSound(AlertChannel.MY_GOAL, null)
        notifier.createChannels()
        assertNull(notifier.sound(AlertChannel.MY_GOAL))
    }

    @Test
    fun channelsFromEarlierVersionsReceiveTheirSound() {
        manager.notificationChannels.forEach { manager.deleteNotificationChannel(it.id) }
        manager.createNotificationChannel(NotificationChannel("but_canadiens", "a", NotificationManager.IMPORTANCE_LOW))
        val custom = NotificationChannel("resultat", "b", NotificationManager.IMPORTANCE_HIGH)
        custom.setSound(AlertSound.POST.uri(app), ALERT_AUDIO)
        manager.createNotificationChannel(custom)
        notifier.createChannels()
        assertEquals(AlertSound.SIREN.uri(app), notifier.sound(AlertChannel.MY_GOAL))
        assertEquals(AlertSound.POST.uri(app), notifier.sound(AlertChannel.FINAL))
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.notificationChannels.single { it.id.startsWith("but_canadiens") }.importance)
    }

    @Test
    fun nothingWithoutPermission() {
        notifier.post(content("a"))
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun updatesReplaceAndSilentUpdateNeverRevivesDismissedAlert() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        notifier.post(content("But"))
        notifier.post(content("But corrigé", AlertContent.Sound.SILENT_UPDATE))
        assertEquals("But corrigé", manager.activeNotifications.single().notification.extras.getString(Notification.EXTRA_TITLE))
        manager.cancelAll()
        notifier.post(content("But corrigé encore", AlertContent.Sound.SILENT_UPDATE))
        assertEquals(0, manager.activeNotifications.size)
        notifier.post(content("But refusé", AlertContent.Sound.AGAIN))
        assertEquals(1, manager.activeNotifications.size)
    }

    @Test
    fun mutedAlertsStillArriveWithoutSoundAndSoundsComeBack() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        var muted = true
        val notifier = Notifier(app) { muted }
        fun postedChannel(): NotificationChannel {
            manager.cancelAll()
            notifier.post(content("But"))
            return manager.getNotificationChannel(manager.activeNotifications.single().notification.channelId)
        }
        val silent = postedChannel()
        assertNull(silent.sound)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, silent.importance)
        assertTrue(silent.shouldVibrate())
        muted = false
        assertEquals(AlertSound.SIREN.uri(app), postedChannel().sound)
    }

    @Test
    fun muteNeverBypassesAlertBlockedInAndroid() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        manager.notificationChannels.filter { it.id.startsWith("but_canadiens") }.forEach { manager.deleteNotificationChannel(it.id) }
        manager.createNotificationChannel(NotificationChannel("but_canadiens.1", "a", NotificationManager.IMPORTANCE_NONE))
        Notifier(app) { true }.post(content("But"))
        assertTrue(manager.activeNotifications.none { it.notification.channelId == AlertChannel.MUTED.id })
    }

    @Test
    fun ongoingNotificationHidesScoreWhenAsked() {
        val game = SimulationRun(Fixtures.feed(Fixtures.OT_GAME), 60, false, 0).feed(60_000).game
        val labels = Labels(app.resources)
        fun title(s: Settings) = notifier.ongoing(game, s, labels).extras.getString(Notification.EXTRA_TITLE).orEmpty()
        assertTrue(title(Settings()).any(Char::isDigit))
        assertFalse(title(Settings(hideScores = true)).any(Char::isDigit))
    }
}
