package app.tikr.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Suche nach neuen Versionen der GitHub-APK (#47). Fragt ohne Konto die Releases des öffentlichen
 * Repositorys ab; GitHub sieht dabei nur die IP-Adresse, keine Daten aus tikr.
 */
object UpdateCheck {
    const val RELEASES_URL = "https://api.github.com/repos/schrodt/tikr/releases?per_page=20"
    private const val PAGE_PREFIX = "https://github.com/schrodt/tikr/"

    /** Apps, die Updates selbst melden. Wurde tikr darüber installiert, sucht tikr nicht selbst. */
    val STORES = setOf(
        "com.android.vending",
        "org.fdroid.fdroid",
        "org.fdroid.basic",
        "com.looker.droidify",
        "com.machiavelli.fdroid",
        "com.aurora.adroid",
        "dev.imranr.obtainium",
        "dev.imranr.obtainium.fdroid",
    )

    data class Release(val version: String, val url: String)

    /** Version als vergleichbare Zahl (wie der versionCode im Build), null bei unbekanntem Format. */
    fun code(version: String): Long? {
        val m = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.\-]+))?$""").find(version.trim()) ?: return null
        val (major, minor, patch, pre) = m.destructured
        val stage = if (pre.isEmpty()) {
            99L
        } else {
            val n = Regex("""\d+""").find(pre)?.value?.toLongOrNull()?.coerceAtMost(9) ?: 0
            when {
                pre.startsWith("rc", ignoreCase = true) -> 50 + n
                pre.startsWith("beta", ignoreCase = true) -> 30 + n
                else -> 10 + n
            }
        }
        return (major.toLong() * 10_000 + minor.toLong() * 100 + patch.toLong()) * 100 + stage
    }

    fun isNewer(candidate: String, installed: String): Boolean {
        val a = code(candidate) ?: return false
        val b = code(installed) ?: return false
        return a > b
    }

    @Serializable
    private data class Asset(val name: String = "")

    @Serializable
    private data class GitHubRelease(
        @SerialName("tag_name") val tag: String = "",
        @SerialName("html_url") val url: String = "",
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** Neuestes Release, das neuer als [installed] ist und eine APK hat; null, wenn tikr aktuell ist. */
    fun newest(body: String, installed: String, prereleases: Boolean): Release? =
        json.decodeFromString<List<GitHubRelease>>(body)
            .filter { !it.draft && it.url.startsWith(PAGE_PREFIX) }
            .filter { prereleases || (!it.prerelease && '-' !in it.tag) }
            .filter { r -> r.assets.any { it.name.endsWith(".apk") } }
            .filter { isNewer(it.tag, installed) }
            .maxByOrNull { code(it.tag)!! }
            ?.let { Release(it.tag.removePrefix("v"), it.url) }

    /** Fragt GitHub ab. Wirft bei fehlendem Netz, Rate-Limit oder anderen Fehlern. */
    fun fetch(http: OkHttpClient, installed: String, prereleases: Boolean, url: String = RELEASES_URL): Release? {
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "tikr")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return newest(response.body.string(), installed, prereleases)
        }
    }
}
