package io.github.aliasgprime.palettelive

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.nhl.NhlApi
import io.github.aliasgprime.palettelive.data.other.EspnApi
import io.github.aliasgprime.palettelive.data.other.NewsFeeds
import io.github.aliasgprime.palettelive.data.other.PolymarketApi
import io.github.aliasgprime.palettelive.data.remainingLife
import io.github.aliasgprime.palettelive.data.store.AppDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CadenceTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private var now = 1_000_000L
    private var renewal: Long? = null
    private val calls = mutableListOf<String>()

    private val fetcher = object : TextFetcher {
        override suspend fun get(url: String): String {
            calls += url.substringAfterLast('/')
            // Un relevé en plein jeu : à l'entracte, la cadence est volontairement plus lente.
            return if (url.endsWith("play-by-play")) Fixtures.text("live-ice-play-by-play.json") else Fixtures.fetcher.get(url)
        }
        override fun remainingMillis(url: String) = renewal
    }
    private val repository = EspnApi(fetcher).let {
        Repository(NhlApi(fetcher), NewsFeeds(fetcher), it, it, PolymarketApi(fetcher), db.dao()) { now }
    }
    private val feed = repository.feed(Fixtures.LIVE_GAME)

    private fun feedCalls() = calls.count { it == "play-by-play" }

    @After
    fun close() = db.close()

    @Test
    fun theScoreNeverWaitsBehindTheStatistics() = runBlocking {
        val summary = repository.summary(Fixtures.LIVE_GAME)
        feed.refresh()
        summary.refresh()
        now += 121_000
        // Le sommaire prend le tour des 20 secondes : le fil doit passer quand même, tout de suite.
        summary.refresh()
        withTimeout(5_000) { feed.refresh() }
        assertEquals(2, feedCalls())
        assertEquals(2, calls.count { it == "landing" })
    }

    @Test
    fun theFeedIsReadRightAfterItsRenewal() = runBlocking {
        renewal = 14_000
        feed.refresh()
        now += 14_000
        feed.refresh()
        assertEquals("pas encore renouvelé", 1, feedCalls())
        now += 1_000
        feed.refresh()
        assertEquals(2, feedCalls())
        // Jamais à moins de dix secondes, même si la réponse est sur le point d'expirer.
        renewal = 1_000
        now += 9_000
        feed.refresh()
        assertEquals(2, feedCalls())
        now += 1_000
        feed.refresh()
        assertEquals(3, feedCalls())
        // Sans indication du serveur, ou s'il annonce trop long : vingt secondes.
        for (value in listOf(null, 300_000L)) {
            renewal = value
            val before = feedCalls()
            now += 19_000
            feed.refresh()
            assertEquals(before, feedCalls())
            now += 1_000
            feed.refresh()
            assertEquals(before + 1, feedCalls())
        }
    }

    @Test
    fun readsTheHeadersOfTheNhl() {
        assertEquals(13_000L, remainingLife("no-transform, max-age=19, s-maxage=19", "6"))
        assertEquals(19_000L, remainingLife("max-age=19", null))
        assertEquals(0L, remainingLife("max-age=19", "25"))
        assertNull(remainingLife("no-store", "6"))
        assertNull(remainingLife(null, null))
    }
}
