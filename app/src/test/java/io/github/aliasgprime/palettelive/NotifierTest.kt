package io.github.aliasgprime.palettelive

import android.app.Application
import android.app.Notification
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
        val ids = manager.notificationChannels.map { it.id }
        assertTrue(ids.containsAll(AlertChannel.entries.map { it.id }))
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
    fun ongoingNotificationHidesScoreWhenAsked() {
        val game = SimulationRun(Fixtures.feed(Fixtures.OT_GAME), 60, false, 0).feed(60_000).game
        val labels = Labels(app.resources)
        fun title(s: Settings) = notifier.ongoing(game, s, labels).extras.getString(Notification.EXTRA_TITLE).orEmpty()
        assertTrue(title(Settings()).any(Char::isDigit))
        assertFalse(title(Settings(hideScores = true)).any(Char::isDigit))
    }
}
