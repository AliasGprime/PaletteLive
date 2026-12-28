package io.github.aliasgprime.palettelive.widget

import android.content.Context
import android.graphics.Bitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withTimeoutOrNull

/** Logos du widget, chargés depuis la LNH et gardés en mémoire. Le widget exige des images déjà prêtes. */
class WidgetLogos(private val context: Context) {
    private val ready = ConcurrentHashMap<String, Bitmap>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    fun get(url: String?): Bitmap? = url?.let(ready::get)

    /** Charge ce qui manque. Vrai si au moins un logo vient d'arriver. */
    suspend fun load(urls: List<String>): Boolean {
        var added = false
        for (url in urls) {
            val now = System.currentTimeMillis()
            if (ready.containsKey(url) || now - (failedAt[url] ?: 0) < RETRY) continue
            val bitmap = withTimeoutOrNull(8_000) { fetch(url) }
            if (bitmap == null) failedAt[url] = now else {
                ready[url] = bitmap
                added = true
            }
        }
        return added
    }

    private suspend fun fetch(url: String): Bitmap? {
        val request = ImageRequest.Builder(context).data(url).size(WIDTH, HEIGHT).scale(Scale.FIT).allowHardware(false).build()
        return SingletonImageLoader.get(context).execute(request).image?.toBitmap()?.trimmed()
    }

    private companion object {
        const val WIDTH = 240
        const val HEIGHT = 160
        const val RETRY = 60_000L
    }
}

/** Retire les bords transparents, pour que chaque logo occupe toute sa place. */
internal fun Bitmap.trimmed(): Bitmap {
    val pixels = IntArray(width * height)
    getPixels(pixels, 0, width, 0, 0, width, height)
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    for (y in 0 until height) for (x in 0 until width) {
        if (pixels[y * width + x] ushr 24 > 16) {
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
        }
    }
    return if (right < left) this else Bitmap.createBitmap(this, left, top, right - left + 1, bottom - top + 1)
}
