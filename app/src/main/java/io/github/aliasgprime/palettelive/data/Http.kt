package io.github.aliasgprime.palettelive.data

import io.github.aliasgprime.palettelive.BuildConfig
import java.io.IOException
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
}

class HttpFetcher(private val client: OkHttpClient = defaultClient()) : TextFetcher {
    override suspend fun get(url: String): String = runInterruptible(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            .header("User-Agent", "PaletteLive/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            // Une erreur 404 de l'API peut contenir du HTML : le code passe avant le contenu.
            if (!response.isSuccessful) throw HttpStatusException(response.code, url)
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
