package seyir.app

import com.lagradost.cloudstream3.SearchResponse
import seyir.app.tmdb.DiscoverEntry
import seyir.app.tmdb.TitleMeta
import seyir.shared.releaseYearOrNull as sharedReleaseYearOrNull

typealias MediaTypeFilter = seyir.shared.MediaTypeFilter
typealias RatingFilter = seyir.shared.RatingFilter
typealias SearchSort = seyir.shared.SearchSort

fun SearchResponse.releaseYearOrNull(): Int? = sharedReleaseYearOrNull()
fun metaKeyFor(title: String, year: Int?, typeName: String?): String = seyir.shared.metaKeyFor(title, year, typeName)
fun titleMetaKeyFor(title: String): String = seyir.shared.titleMetaKeyFor(title)
fun lookupMeta(meta: Map<String, TitleMeta>, title: String, year: Int?, typeName: String?): TitleMeta? =
    seyir.shared.lookupMeta(meta, title, year, typeName)
fun availableGenres(metaMap: Collection<TitleMeta>, extraGenres: Collection<String> = emptyList()): List<String> =
    seyir.shared.availableGenres(metaMap, extraGenres)
fun TitleMeta?.matchesGenre(genreFilter: String?): Boolean =
    if (genreFilter == null) true else this?.genres?.any { it.equals(genreFilter, ignoreCase = true) } == true
fun filterAndSortDiscover(raw: List<DiscoverEntry>, genreFilter: String?, ratingFilter: RatingFilter, sort: SearchSort): List<DiscoverEntry> =
    seyir.shared.filterAndSortDiscover(raw, genreFilter, ratingFilter, sort)
