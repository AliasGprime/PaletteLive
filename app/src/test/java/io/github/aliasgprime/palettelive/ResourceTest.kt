package io.github.aliasgprime.palettelive

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.*
import io.github.aliasgprime.palettelive.data.store.AppDatabase
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResourceTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private var now = 1_000_000L
    private var calls = 0
    private var answer: () -> String = { "v${++calls}" }

    private fun resource(source: Source = Source.NHL, key: String = "k", ttl: Long = 60_000) =
        Resource(key, source, String.serializer(), db.dao(), { now }, { ttl }, fetch = { answer() })

    @After
    fun close() = db.close()

    @Test
    fun freshDataIsNotReloaded() = runBlocking {
        val r = resource()
        assertEquals("v1", r.refresh().data)
        now += 59_000
        assertEquals("v1", r.refresh().data)
        now += 2_000
        assertEquals("v2", r.refresh().data)
    }

    @Test
    fun offlineKeepsLastDataAndItsAgeAcrossRestart() = runBlocking {
        resource().refresh()
        val savedAt = now
        now += 3_600_000
        answer = { throw IOException("hors ligne") }
        val restarted = resource().refresh()
        assertEquals("v1", restarted.data)
        assertEquals(savedAt, restarted.fetchedAt)
        assertEquals(LoadError.OFFLINE, restarted.error)
    }

    @Test
    fun errorsAreSpacedOut() = runBlocking {
        var attempts = 0
        answer = { attempts++; throw HttpStatusException(503, "x") }
        val r = resource()
        r.refresh()
        r.refresh()
        assertEquals(1, attempts)
        now += 31_000
        r.refresh()
        assertEquals(2, attempts)
        now += 31_000
        r.refresh()
        assertEquals("le délai double après chaque échec", 2, attempts)
        assertEquals(LoadError.SERVER, r.refresh(force = true).error)
        assertEquals(3, attempts)
    }

    @Test
    fun finalDataNeverExpires() = runBlocking {
        val r = resource(ttl = Long.MAX_VALUE)
        r.refresh()
        now += 400L * 24 * 3_600_000
        assertEquals("v1", r.refresh().data)
    }

    @Test
    fun oneSourceFailingLeavesOthersAlone() = runBlocking {
        val scores = resource(key = "scores")
        scores.refresh()
        answer = { throw IllegalArgumentException("format") }
        assertEquals(LoadError.FORMAT, resource(Source.NEWS, "news").refresh().error)
        assertNull(scores.refresh().error)
        val statuses = db.dao().sourceStatuses().associateBy { it.source }
        assertNotNull(statuses["NHL"]?.lastSuccess)
        assertEquals("FORMAT", statuses["NEWS"]?.lastError)
    }

    @Test
    fun automaticCallsAreTwentySecondsApart() = runTest {
        val pacer = Pacer(20_000) { currentTime }
        val times = List(4) { pacer.awaitTurn(); currentTime }
        assertEquals(listOf(0L, 20_000L, 40_000L, 60_000L), times)
    }
}
