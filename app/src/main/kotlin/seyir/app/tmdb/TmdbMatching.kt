package seyir.app.tmdb

import java.util.Locale

typealias TmdbKind = seyir.shared.TmdbKind
typealias TmdbInfo = seyir.shared.TmdbInfo
typealias TitleMeta = seyir.shared.TitleMeta
typealias DiscoverEntry = seyir.shared.DiscoverEntry

fun TitleMeta?.hasData(): Boolean = this != null && (rating != null || genres.isNotEmpty())

/** Eklentinin verdiği alanlara TMDB'den eksikler eklenmiş hâl; [fromTmdb] işaretleri kaynağı bildirir. */
data class MergedDetail(
    val posterUrl: String?,
    val backdropUrl: String?,
    val plot: String?,
    val year: Int?,
    val score: Double?,
    val posterFromTmdb: Boolean,
    val backdropFromTmdb: Boolean,
    val scoreFromTmdb: Boolean,
)

fun normalizeTitle(text: String): String = seyir.shared.normalizeCatalogTitle(text)
fun yearInName(name: String): Int? = seyir.shared.yearInName(name)
fun kindsFor(typeName: String?, episodeCount: Int = 0): List<TmdbKind> = seyir.shared.kindsFor(typeName, episodeCount)
fun pickBest(candidates: List<TmdbInfo>, title: String, year: Int? = null): TmdbInfo? = seyir.shared.pickBest(candidates, title, year)

/**
 * Eklentinin verdiği değerler her zaman önceliklidir; yalnız boş ya da yok olanlar [tmdb]'den doldurulur.
 *
 * @param providerBackdrop eklentinin yatay arka planı (afişle aynıysa çağıran null vermelidir)
 */
fun mergeDetail(
    providerPoster: String?,
    providerBackdrop: String?,
    providerPlot: String?,
    providerYear: Int?,
    providerScore: Double?,
    tmdb: TmdbInfo?,
): MergedDetail {
    val poster = providerPoster?.takeIf { it.isNotBlank() }
    val backdrop = providerBackdrop?.takeIf { it.isNotBlank() }
    val plot = providerPlot?.takeIf { it.isNotBlank() }
    val score = providerScore?.takeIf { it > 0.0 }
    val year = providerYear?.takeIf { it > 0 }
    return MergedDetail(
        posterUrl = poster ?: tmdb?.posterUrl,
        backdropUrl = backdrop ?: tmdb?.backdropUrl,
        plot = plot ?: tmdb?.overview?.takeIf { it.isNotBlank() },
        year = year ?: tmdb?.year,
        score = score ?: tmdb?.rating,
        posterFromTmdb = poster == null && tmdb?.posterUrl != null,
        backdropFromTmdb = backdrop == null && tmdb?.backdropUrl != null,
        scoreFromTmdb = score == null && tmdb?.rating != null,
    )
}

/** TMDB'nin `language` parametresi: arayüz Türkçeyse tr-TR, değilse en-US. */
fun tmdbLanguage(locale: Locale): String = if (locale.language == "tr") "tr-TR" else "en-US"

/**
 * Anahtarın v4 okuma erişim belirteci (JWT, `Authorization: Bearer`) mi yoksa v3 API anahtarı
 * (32 onaltılı hane, `api_key` sorgu parametresi) mı olduğunu biçimden ayırır.
 */
fun isBearerToken(key: String): Boolean = key.trim().let { it.startsWith("eyJ") && it.count { c -> c == '.' } == 2 }
