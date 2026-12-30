package io.github.aliasgprime.palettelive.data

import io.github.aliasgprime.palettelive.BuildConfig
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request

/** Réponse HTTP reçue, mais avec un code d'erreur. */
class HttpStatusException(val code: Int, url: String) : IOException("HTTP $code : $url")

fun interface TextFetcher {
    /** Renvoie le corps d'une réponse 2xx. Les redirections sont suivies. */
    suspend fun get(url: String): String

    /** Temps qu'il restait, à la dernière lecture, avant que le serveur renouvelle cette réponse. `null` s'il ne le dit pas. */
    fun remainingMillis(url: String): Long? = null
}

/** Durée de vie annoncée par le serveur, moins l'âge de la copie reçue. */
fun remainingLife(cacheControl: String?, age: String?): Long? {
    val life = cacheControl?.split(',')?.map { it.trim() }?.firstOrNull { it.startsWith("max-age=") }
        ?.removePrefix("max-age=")?.toLongOrNull() ?: return null
    return (life - (age?.trim()?.toLongOrNull() ?: 0)).coerceAtLeast(0) * 1000
}

class HttpFetcher(private val client: OkHttpClient = defaultClient()) : TextFetcher {
    private val remaining = ConcurrentHashMap<String, Long>()

    override fun remainingMillis(url: String): Long? = remaining[url]

    override suspend fun get(url: String): String = runInterruptible(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("User-Agent", "PaletteLive/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            // Une erreur 404 de l'API peut contenir du HTML : le code passe avant le contenu.
            if (!response.isSuccessful) throw HttpStatusException(response.code, url)
            val life = remainingLife(response.header("Cache-Control"), response.header("Age"))
            if (life != null) remaining[url] = life else remaining.remove(url)
            response.body.string()
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .build()
    }
}
