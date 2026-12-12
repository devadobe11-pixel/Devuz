package seyir.app.tmdb

import okhttp3.OkHttpClient
import seyir.core.AppDirs
import seyir.core.SeyirLog
import seyir.core.net.Network
import seyir.shared.CinemetaCatalogClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Desktop wrapper binding AppDirs cache + Network OkHttp + SeyirLog onto shared [CinemetaCatalogClient]. */
class CinemetaClient(
    http: () -> OkHttpClient = { Network.client },
    cacheDir: File = File(AppDirs.data, "cache/cinemeta"),
    ttlMillis: Long = TimeUnit.DAYS.toMillis(7),
    now: () -> Long = System::currentTimeMillis,
    baseUrl: String = "https://v3-cinemeta.strem.io",
) : CinemetaCatalogClient(http, cacheDir, { SeyirLog.d("Cinemeta", it) }, ttlMillis, now, baseUrl) {
    companion object {
        fun parseAniList(json: String): List<DiscoverEntry> = CinemetaCatalogClient.parseAniList(json)
        fun parseMeta(json: String): TitleMeta? = CinemetaCatalogClient.parseMeta(json)
        internal fun parseReleaseYear(raw: String?): Int? = CinemetaCatalogClient.parseReleaseYear(raw)
    }
}
