package io.github.aliasgprime.palettelive.data.other

import android.util.Xml
import androidx.core.text.HtmlCompat
import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.model.NewsItem
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser

data class FeedDefinition(
    val name: String,
    val url: String,
    /** Le flux ne parle que des Canadiens : aucun filtre n'est nécessaire. */
    val dedicated: Boolean = false,
    val english: Boolean = false,
    /** Les dates de RDS sont en temps universel, mais portent un décalage de −0400. */
    val datesAreUtc: Boolean = false,
)

val NEWS_FEEDS = listOf(
    FeedDefinition(
        "RDS",
        "https://www.rds.ca/arc/outboundfeeds/rss/category/hockey/canadiens/?outputType=xml",
        dedicated = true,
        datesAreUtc = true,
    ),
    FeedDefinition("La Presse", "https://www.lapresse.ca/sports/hockey/rss"),
    FeedDefinition("Radio-Canada", "https://ici.radio-canada.ca/info/rss/sports/hockey"),
    FeedDefinition("Le Journal de Montréal", "https://www.journaldemontreal.com/sports/hockey/rss.xml"),
    FeedDefinition(
        "Google Actualités",
        "https://news.google.com/rss/search?q=%22Canadiens+de+Montr%C3%A9al%22+when:7d&hl=fr-CA&gl=CA&ceid=CA:fr",
        // La recherche ramène aussi des articles sur d'autres équipes : on filtre comme pour les médias généraux.
    ),
    FeedDefinition("HabsWorld", "https://habsworld.net/feed/", dedicated = true, english = true),
)

class NewsFeeds(private val fetcher: TextFetcher, private val feeds: List<FeedDefinition> = NEWS_FEEDS) {

    /** Chaque flux est lu séparément : on n'échoue que si tous les flux échouent. */
    suspend fun latest(playerNames: Collection<String> = emptyList()): List<NewsItem> = coroutineScope {
        val results = feeds.map { feed ->
            async {
                try {
                    val body = fetcher.get(feed.url)
                    Result.success(withContext(Dispatchers.Default) { parse(body, feed) })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }.awaitAll()
        if (results.all { it.isFailure }) throw results.first().exceptionOrNull()!!
        val items = feeds.zip(results).flatMap { (feed, result) ->
            result.getOrDefault(emptyList()).filter { feed.dedicated || isAboutCanadiens(it, playerNames) }
        }
        dedupe(items).take(MAX_ITEMS)
    }

    companion object {
        private const val MAX_ITEMS = 60
        private const val EXCERPT_LENGTH = 220

        fun parse(xml: String, feed: FeedDefinition): List<NewsItem> {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(xml.reader())
            val items = mutableListOf<NewsItem>()
            var fields: MutableMap<String, String>? = null
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG) {
                    if (parser.name == "item") {
                        fields = mutableMapOf()
                    } else if (fields != null && parser.name in WANTED) {
                        val name = parser.name
                        fields.putIfAbsent(name, readText(parser))
                    }
                } else if (parser.eventType == XmlPullParser.END_TAG && parser.name == "item") {
                    fields?.let { toItem(it, feed) }?.let(items::add)
                    fields = null
                }
            }
            return items
        }

        private val WANTED = setOf("title", "link", "pubDate", "description", "source")

        private fun readText(parser: XmlPullParser): String {
            val out = StringBuilder()
            var depth = 1
            while (depth > 0) {
                when (parser.next()) {
                    XmlPullParser.TEXT -> out.append(parser.text)
                    XmlPullParser.START_TAG -> depth++
                    XmlPullParser.END_TAG -> depth--
                    XmlPullParser.END_DOCUMENT -> return out.toString()
                }
            }
            return out.toString()
        }

        private fun toItem(fields: Map<String, String>, feed: FeedDefinition): NewsItem? {
            var title = plain(fields["title"]).ifBlank { return null }
            val link = fields["link"]?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return null
            val published = parseDate(fields["pubDate"], feed.datesAreUtc) ?: return null
            val aggregated = feed.url.startsWith("https://news.google.com")
            val source = if (aggregated) plain(fields["source"]).ifBlank { feed.name } else feed.name
            if (aggregated) title = title.removeSuffix(" - $source").trim()
            val excerpt = if (aggregated) null else plain(fields["description"]).ifBlank { null }?.let(::shorten)
            return NewsItem(title, source, link, published, excerpt, feed.english)
        }

        private fun plain(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
                .replace('\uFFFC', ' ').replace(Regex("[\\s\\u00A0]+"), " ").trim()
        }

        private fun shorten(text: String): String {
            if (text.length <= EXCERPT_LENGTH) return text
            return text.take(EXCERPT_LENGTH).substringBeforeLast(' ').trimEnd(',', '.', ';', ':') + "…"
        }

        fun parseDate(raw: String?, utc: Boolean): Long? {
            val text = raw?.trim() ?: return null
            if (utc) {
                val local = text.substringBeforeLast(' ')
                runCatching {
                    return LocalDateTime.parse(local, DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss", Locale.ENGLISH))
                        .toInstant(ZoneOffset.UTC).toEpochMilli()
                }
            }
            val normalized = text.replace(" EST", " -0500").replace(" EDT", " -0400").replace(" UTC", " GMT")
            return runCatching {
                ZonedDateTime.parse(normalized, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            }.getOrNull()
        }

        // « Canadien » avec une majuscule désigne l'équipe dans les pages de hockey; l'adjectif prend
        // une minuscule. On écarte les tournures qui parlent d'une personne ou du pays.
        private val TEAM = Regex(
            """\bCanadiens\b|\b(?:le|du|au|Le|Du|Au) Canadien\b|\bCanadien de Montréal\b|^Canadien \d|– Canadien\b|\bTricolore\b|\bCH\b|\bHabs\b|\bBleu-Blanc-Rouge\b""",
        )

        fun isAboutCanadiens(item: NewsItem, playerNames: Collection<String>): Boolean {
            val text = item.title + " " + item.excerpt.orEmpty()
            return TEAM.containsMatchIn(text) || playerNames.any { it.contains(' ') && text.contains(it) }
        }

        fun normalize(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), " ").trim()

        /** Retire les doublons par adresse et par titre, y compris les titres presque identiques. */
        fun dedupe(items: List<NewsItem>): List<NewsItem> {
            val kept = mutableListOf<NewsItem>()
            val words = mutableListOf<Set<String>>()
            // Les sources directes, avec extrait, passent avant l'agrégateur.
            for (item in items.sortedBy { it.excerpt == null }) {
                val tokens = normalize(item.title).split(' ').filter { it.length > 2 }.toSet()
                val duplicate = kept.indices.any { i ->
                    kept[i].url.substringBefore('?') == item.url.substringBefore('?') || similar(words[i], tokens)
                }
                if (!duplicate) {
                    kept += item
                    words += tokens
                }
            }
            return kept.sortedByDescending { it.publishedMillis }
        }

        private fun similar(a: Set<String>, b: Set<String>): Boolean {
            if (a.isEmpty() || b.isEmpty()) return a == b
            val common = a.count { it in b }
            return common.toDouble() / (a.size + b.size - common) >= 0.8
        }
    }
}
