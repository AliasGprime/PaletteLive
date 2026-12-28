package io.github.aliasgprime.palettelive.data.other

import io.github.aliasgprime.palettelive.data.TextFetcher
import io.github.aliasgprime.palettelive.data.nhl.TolerantJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val REPOSITORY_URL = "https://github.com/AliasGprime/PaletteLive"

@Serializable
data class AppUpdate(val version: String, val url: String, val sha256: String? = null)

/** Cherche la dernière version publiée sur GitHub. N'envoie aucune donnée personnelle. */
class UpdateChecker(private val fetcher: TextFetcher) {
    @Serializable
    private data class AssetDto(val name: String = "", @SerialName("browser_download_url") val url: String = "", val digest: String? = null)

    @Serializable
    private data class ReleaseDto(
        @SerialName("tag_name") val tag: String = "",
        val assets: List<AssetDto> = emptyList(),
    )

    suspend fun newerThan(current: String): AppUpdate? = parse(fetcher.get(LATEST), current)

    companion object {
        private const val LATEST = "https://api.github.com/repos/AliasGprime/PaletteLive/releases/latest"

        fun parse(body: String, current: String): AppUpdate? {
            val release = TolerantJson.decodeFromString(ReleaseDto.serializer(), body)
            val version = release.tag.removePrefix("v")
            if (compare(version, current) <= 0) return null
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") }?.takeIf { it.url.startsWith("$REPOSITORY_URL/") }
                ?: return AppUpdate(version, "$REPOSITORY_URL/releases/latest")
            return AppUpdate(version, apk.url, apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"))
        }

        fun compare(a: String, b: String): Int {
            fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val left = parts(a)
            val right = parts(b)
            for (i in 0 until maxOf(left.size, right.size)) {
                val diff = (left.getOrElse(i) { 0 }).compareTo(right.getOrElse(i) { 0 })
                if (diff != 0) return diff
            }
            return 0
        }
    }
}
