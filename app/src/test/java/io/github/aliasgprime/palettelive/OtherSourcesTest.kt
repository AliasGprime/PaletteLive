package io.github.aliasgprime.palettelive

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aliasgprime.palettelive.data.HttpStatusException
import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.other.*
import io.github.aliasgprime.palettelive.model.NewsItem
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OtherSourcesTest {
    private val files = mapOf(
        "RDS" to "rss-rds", "La Presse" to "rss-lapresse", "Radio-Canada" to "rss-radio-canada",
        "Le Journal de Montréal" to "rss-jdm", "Google Actualités" to "rss-google", "HabsWorld" to "rss-habsworld",
    )

    private fun parse(name: String): List<NewsItem> =
        NewsFeeds.parse(Fixtures.text("${files.getValue(name)}.xml"), NEWS_FEEDS.single { it.name == name })

    @Test
    fun everyFeedParses() {
        for (feed in NEWS_FEEDS) {
            val items = parse(feed.name)
            assertTrue(feed.name, items.isNotEmpty())
            items.forEach {
                assertTrue(it.title.isNotBlank())
                assertTrue(it.url.startsWith("https://"))
                assertFalse("balises retirées", '<' in it.title || '<' in it.excerpt.orEmpty())
                assertTrue((it.excerpt?.length ?: 0) <= 225)
            }
        }
    }

    @Test
    fun dates() {
        val expected = Instant.parse("2026-12-26T18:16:49Z").toEpochMilli()
        assertEquals(expected, NewsFeeds.parseDate("Sat, 26 Dec 2026 13:16:49 EST", false))
        assertEquals(expected, NewsFeeds.parseDate("Sat, 26 Dec 2026 18:16:49 GMT", false))
        assertEquals(expected, NewsFeeds.parseDate("Sat, 26 Dec 2026 18:16:49 +0000", false))
        assertEquals("RDS : heure universelle mal étiquetée", expected, NewsFeeds.parseDate("Sat, 26 Dec 2026 18:16:49 -0400", true))
        assertNull(NewsFeeds.parseDate("hier", false))
    }

    @Test
    fun filterKeepsTheTeamOnly() {
        fun item(title: String) = NewsItem(title, "x", "https://x", 0)
        assertTrue(NewsFeeds.isAboutCanadiens(item("Une reprise atypique pour le Canadien"), emptyList()))
        assertTrue(NewsFeeds.isAboutCanadiens(item("Canadien 3 – Blue Jackets 4 (P)"), emptyList()))
        assertTrue(NewsFeeds.isAboutCanadiens(item("Verra-t-on davantage Zachary Bolduc?"), listOf("Zachary Bolduc")))
        assertFalse(NewsFeeds.isAboutCanadiens(item("NCAA | Le hockey canadien doit saisir l’occasion"), emptyList()))
        assertFalse(NewsFeeds.isAboutCanadiens(item("La Tchéquie écrase la Norvège"), emptyList()))
        assertFalse(NewsFeeds.isAboutCanadiens(item("WPG vs MIN | 26/12/2026 | Résumé"), emptyList()))
        assertTrue("L'agrégateur est filtré", NEWS_FEEDS.none { it.dedicated && "google" in it.url })
    }

    @Test
    fun duplicatesAreRemovedAndDirectSourceWins() {
        val direct = NewsItem("Un but refusé garde le pointage égal", "RDS", "https://rds/a", 2, "extrait")
        val copy = NewsItem("Un but refusé garde le pointage égal", "Google", "https://g/b", 3)
        val other = NewsItem("Tout autre chose ce soir", "Google", "https://g/c", 1)
        assertEquals(listOf(direct, other), NewsFeeds.dedupe(listOf(copy, other, direct)))
    }

    @Test
    fun oneBrokenFeedDoesNotBreakTheOthers() = runBlocking {
        val fetcher = TextFetcher { url ->
            val feed = NEWS_FEEDS.single { it.url == url }
            when (feed.name) {
                "RDS" -> throw HttpStatusException(500, url)
                "La Presse" -> "<html>panne"
                else -> Fixtures.text("${files.getValue(feed.name)}.xml")
            }
        }
        val items = NewsFeeds(fetcher).latest()
        assertTrue(items.isNotEmpty())
        assertEquals(items.sortedByDescending { it.publishedMillis }, items)
        assertTrue(items.none { it.source == "RDS" })
    }

    @Test
    fun injuriesAndTransactions() {
        val injuries = EspnApi.parseInjuries(Fixtures.text("espn-injuries.json"), EspnApi.CANADIENS)
        assertEquals(listOf("Ivan Demidov", "Kaiden Guhle"), injuries.map { it.player })
        assertEquals("Upper Body", injuries[1].bodyPart)
        assertNull(injuries[1].side)
        val moves = EspnApi.parseTransactions(Fixtures.text("espn-transactions.json"), EspnApi.CANADIENS)
        assertEquals("2026-12-22", moves.single().date)
        assertTrue(EspnApi.parseInjuries("{}", EspnApi.CANADIENS).isEmpty())
    }

    @Test
    fun updates() {
        val body = """{"tag_name":"v1.2.0","assets":[{"name":"PaletteLive-1.2.0.apk","browser_download_url":"$REPOSITORY_URL/releases/download/v1.2.0/PaletteLive-1.2.0.apk","digest":"sha256:abc"}]}"""
        assertEquals("1.2.0", UpdateChecker.parse(body, "1.1.9")?.version)
        assertTrue(UpdateChecker.parse(body, "1.0.0")!!.url.endsWith(".apk"))
        assertEquals("abc", UpdateChecker.parse(body, "1.0.0")!!.sha256)
        // Un fichier hébergé ailleurs n'est jamais proposé.
        val elsewhere = UpdateChecker.parse(body.replace(REPOSITORY_URL, "https://example.com"), "1.0.0")!!
        assertEquals("$REPOSITORY_URL/releases/latest", elsewhere.url)
        assertNull(UpdateChecker.parse(body, "1.2.0"))
        assertNull(UpdateChecker.parse(body, "1.10.0"))
    }
}
