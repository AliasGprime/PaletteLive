package io.github.aliasgprime.palettelive

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.svg.SvgDecoder
import io.github.aliasgprime.palettelive.data.HttpFetcher
import io.github.aliasgprime.palettelive.data.Repository
import io.github.aliasgprime.palettelive.data.nhl.NhlApi
import io.github.aliasgprime.palettelive.data.other.EspnApi
import io.github.aliasgprime.palettelive.data.other.NewsFeeds
import io.github.aliasgprime.palettelive.data.other.UpdateChecker
import io.github.aliasgprime.palettelive.data.store.AppDatabase
import io.github.aliasgprime.palettelive.data.store.SettingsStore
import io.github.aliasgprime.palettelive.live.AlertCenter
import io.github.aliasgprime.palettelive.live.AlertProcessor
import io.github.aliasgprime.palettelive.live.AlertTexts
import io.github.aliasgprime.palettelive.live.Notifier
import io.github.aliasgprime.palettelive.live.SyncWorker
import io.github.aliasgprime.palettelive.ui.Labels
import io.github.aliasgprime.palettelive.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Objets partagés, créés une seule fois. Remplace un cadre d'injection de dépendances. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val http = HttpFetcher.defaultClient()
    private val fetcher = HttpFetcher(http)
    val dao = AppDatabase.open(context).dao()
    val settings = SettingsStore(context)
    private val espn = EspnApi(fetcher)
    val repository = Repository(NhlApi(fetcher, BuildConfig.NHL_API), NewsFeeds(fetcher), espn, espn, dao)
    val updates = UpdateChecker(fetcher)
    val labels = Labels(context.resources)
    val notifier = Notifier(context)
    val widget = WidgetUpdater(context, repository, settings, labels)
    private val texts = AlertTexts(context.resources, labels)
    val processor = AlertProcessor(dao, texts, notifier)
    val alerts = AlertCenter(context, repository, settings, processor, texts, notifier, widget)

    fun start(context: Context) {
        notifier.createChannels()
        scope.launch {
            SyncWorker.enqueue(context)
            repository.schedule().cached()
            launch { alerts.watch() }
            widget.watch()
        }
    }

    /** Au plus une vérification par jour. Un échec est sans conséquence : on réessaiera demain. */
    suspend fun checkForUpdate(now: Long = System.currentTimeMillis()) {
        val current = settings.current()
        if (now - current.lastUpdateCheck in 0 until DAY) return
        try {
            val update = updates.newerThan(BuildConfig.VERSION_NAME)
            settings.setUpdate(now, update?.version, update?.url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            settings.setUpdate(now, current.updateVersion, current.updateUrl)
        }
    }

    private companion object {
        const val DAY = 24 * 3_600_000L
    }
}

class PaletteLiveApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start(this)
    }

    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { container.http }))
            add(SvgDecoder.Factory())
        }
        .build()
}

val Context.container: AppContainer get() = (applicationContext as PaletteLiveApp).container
