package seyir.app

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import seyir.app.tmdb.TitleMeta
import seyir.app.ui.rankAndFilterResults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchFiltersTest {
    @Test
    fun ratingBracketsFilterInclusiveAndExcludeUnrated() {
        assertFalse(RatingFilter.SevenPlus.matches(null))
        assertFalse(RatingFilter.SevenPlus.matches(6.9))
        assertTrue(RatingFilter.SevenPlus.matches(7.0))
        assertTrue(RatingFilter.SevenPlus.matches(9.2))

        assertFalse(RatingFilter.EightToNine.matches(7.9))
        assertTrue(RatingFilter.EightToNine.matches(8.0))
        assertTrue(RatingFilter.EightToNine.matches(8.6))
        assertTrue(RatingFilter.EightToNine.matches(9.0))
        assertFalse(RatingFilter.EightToNine.matches(9.1))
    }

    @Test
    fun rankAndFilterAppliesTypeGenreRatingAndSort() {
        val api = object : MainAPI() { override var name = "P1" }
        val m1 = api.newMovieSearchResponse("Alpha", "https://ex/1", TvType.Movie) { year = 2020 }
        val m2 = api.newMovieSearchResponse("Beta", "https://ex/2", TvType.Movie) { year = 2023 }
        val s1 = api.newTvSeriesSearchResponse("Gamma Show", "https://ex/3", TvType.TvSeries) { year = 2022 }
        val raw = listOf(SearchProviderResult(0, "P1", listOf(m1, m2, s1)))
        val meta = mapOf(
            metaKeyFor("Alpha", 2020, "Movie") to TitleMeta(rating = 8.4, genres = listOf("Action", "Drama"), year = 2020),
            metaKeyFor("Beta", 2023, "Movie") to TitleMeta(rating = 7.3, genres = listOf("Comedy"), year = 2023),
            metaKeyFor("Gamma Show", 2022, "TvSeries") to TitleMeta(rating = 8.8, genres = listOf("Action"), year = 2022),
        )
        val filtered = rankAndFilterResults(
            query = "a",
            results = raw,
            typeFilter = MediaTypeFilter.Movies,
            genreFilter = null,
            ratingFilter = RatingFilter.EightToNine,
            sort = SearchSort.RatingDesc,
            meta = meta,
            providerTypes = mapOf("P1" to setOf("Movie", "TvSeries")),
        )
        assertEquals(listOf("Alpha"), filtered.single().items.map { it.name })

        val sortedNewest = rankAndFilterResults(
            query = "a",
            results = raw,
            typeFilter = MediaTypeFilter.All,
            genreFilter = "Action",
            ratingFilter = RatingFilter.All,
            sort = SearchSort.YearDesc,
            meta = meta,
            providerTypes = mapOf("P1" to setOf("Movie", "TvSeries")),
        )
        assertEquals(listOf("Gamma Show", "Alpha"), sortedNewest.single().items.map { it.name })
    }

    @Test
    fun discoverFilterRespectsRatingBracketAndGenres() {
        val raw = listOf(
            seyir.app.tmdb.DiscoverEntry("A", "Movie", 2020, rating = 9.1, genres = listOf("Drama")),
            seyir.app.tmdb.DiscoverEntry("B", "Movie", 2022, rating = 8.4, genres = listOf("Action", "Drama")),
            seyir.app.tmdb.DiscoverEntry("C", "Movie", 2024, rating = 6.5, genres = listOf("Action")),
        )
        assertEquals(listOf("A"), filterAndSortDiscover(raw, null, RatingFilter.NinePlus, SearchSort.RatingDesc).map { it.title })
        assertEquals(listOf("B"), filterAndSortDiscover(raw, "Action", RatingFilter.EightToNine, SearchSort.Relevance).map { it.title })
        assertTrue(availableGenres(emptyList()).contains("Comedy"))
    }

    @Test
    fun keywordSearchKeepsUnratedFallbackAheadOfDroppingMatches() {
        val api = object : MainAPI() { override var name = "AnimeP" }
        val ratedHit = api.newTvSeriesSearchResponse("Attack on Titan", "https://ex/1", TvType.Anime) { year = 2013 }
        val unratedHit = api.newTvSeriesSearchResponse("Attack on Titan Dub", "https://ex/2", TvType.Anime)
        val lowRated = api.newTvSeriesSearchResponse("Attack on Titan Live", "https://ex/3", TvType.Anime)
        val raw = listOf(SearchProviderResult(0, "AnimeP", listOf(unratedHit, lowRated, ratedHit)))
        val meta = mapOf(
            metaKeyFor("Attack on Titan", 2013, "Anime") to TitleMeta(rating = 9.1, genres = listOf("Action"), year = 2013),
            metaKeyFor("Attack on Titan Live", null, "Anime") to TitleMeta(rating = 5.0, genres = listOf("Action"), year = 2015),
        )
        val ranked = rankAndFilterResults(
            query = "Attack on Titan",
            results = raw,
            typeFilter = MediaTypeFilter.Anime,
            genreFilter = null,
            ratingFilter = RatingFilter.NinePlus,
            sort = SearchSort.Relevance,
            meta = meta,
            providerTypes = mapOf("AnimeP" to setOf("Anime")),
        )
        // Rated 9.1 item is sorted first, unrated dub stays visible after it, low-rated 5.0 item is excluded
        assertEquals(listOf("Attack on Titan", "Attack on Titan Dub"), ranked.single().items.map { it.name })
        assertEquals(0, SearchService.titleMatchRank("Attack on Titan", "Attack on Titan"))
        assertEquals(1, SearchService.titleMatchRank("Attack on Titan", "Attack on Titan Dub"))

        val entry = seyir.app.tmdb.DiscoverEntry("Dune", "Movie", year = 2021)
        val exact = api.newMovieSearchResponse("Dune", "https://ex/d1", TvType.Movie) { year = 2021 }
        val nearYear = api.newMovieSearchResponse("Dune", "https://ex/d2", TvType.Movie) { year = 2022 }
        val noYear = api.newMovieSearchResponse("Dune", "https://ex/d3", TvType.Movie)
        val wrongYear = api.newMovieSearchResponse("Dune", "https://ex/d4", TvType.Movie) { year = 1984 }
        assertEquals(0, SearchService.autoPlayTier(entry, exact))
        assertEquals(0, SearchService.autoPlayTier(entry, nearYear))
        assertEquals(1, SearchService.autoPlayTier(entry, noYear))
        assertEquals(2, SearchService.autoPlayTier(entry, wrongYear))
        assertEquals("https://ex/d1", SearchService.bestMatchForDiscover(entry, listOf(wrongYear, noYear, exact))?.url)

        val camHit = api.newMovieSearchResponse("Dune", "https://ex/cam", TvType.Movie) {
            year = 2021
            quality = com.lagradost.cloudstream3.SearchQuality.HdCam
        }
        val hdHit = api.newMovieSearchResponse("Dune", "https://ex/hd", TvType.Movie) {
            year = 2021
            quality = com.lagradost.cloudstream3.SearchQuality.HD
        }
        val fourKHit = api.newMovieSearchResponse("Dune", "https://ex/4k", TvType.Movie) {
            year = 2021
            quality = com.lagradost.cloudstream3.SearchQuality.FourK
        }
        assertEquals(2, SearchService.autoPlayTier(entry, camHit))
        assertEquals(0, SearchService.autoPlayTier(entry, hdHit))
        assertEquals("https://ex/4k", SearchService.bestMatchForDiscover(entry, listOf(camHit, hdHit, fourKHit))?.url)

        val camTitleFalsePos = api.newMovieSearchResponse("Cam", "https://ex/camfilm", TvType.Movie) { year = 2018 }
        assertFalse(seyir.app.ui.isCamSearchResponse(camTitleFalsePos, "Cam"))
        val camTitleTruePos = api.newMovieSearchResponse("Dune (HDCAM)", "https://ex/camdune", TvType.Movie)
        assertTrue(seyir.app.ui.isCamSearchResponse(camTitleTruePos, "Dune"))

        kotlinx.coroutines.runBlocking {
            val t = com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO
            val cam1080 = com.lagradost.cloudstream3.utils.newExtractorLink("S", "1080p HDCAM", "https://ex/1", t) { quality = 1080 }
            val clean720 = com.lagradost.cloudstream3.utils.newExtractorLink("S", "720p WEB-DL", "https://ex/2", t) { quality = 720 }
            val unknown4k = com.lagradost.cloudstream3.utils.newExtractorLink("S", "Fast 4K UHD", "https://ex/3", t)
            assertEquals(2160, seyir.app.ui.qualityOf(unknown4k))
            assertEquals(listOf("https://ex/3", "https://ex/2", "https://ex/1"), seyir.app.ui.orderedLinks(listOf(cam1080, clean720, unknown4k)).map { it.url })
        }
    }
}
