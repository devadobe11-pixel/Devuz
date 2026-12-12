package seyir.app.tmdb

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CinemetaClientTest {
    @Test
    fun lookupFetchesCatalogThenMetaAndCachesResponses() = runBlocking {
        val requests = mutableListOf<Request>()
        val catalogJson = """{"metas":[{"id":"tt0372784","name":"Batman Begins","releaseInfo":"2005"}]}"""
        val metaJson = """{"meta":{"id":"tt0372784","name":"Batman Begins","releaseInfo":"2005","imdbRating":"8.2","genres":["Action","Crime"]}}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            requests += req
            val payload = if ("/meta/" in req.url.encodedPath) metaJson else catalogJson
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()

        val dir = Files.createTempDirectory("cinemeta-test").toFile()
        try {
            val client = CinemetaClient(http = { http }, cacheDir = dir, baseUrl = "https://cinemeta.test")
            val first = client.lookup("Batman Begins", 2005, "Movie")
            assertNotNull(first)
            assertEquals(8.2, first.rating)
            assertEquals(listOf("Action", "Crime"), first.genres)
            assertEquals(2005, first.year)

            // Second lookup hits in-memory/disk cache cleanly
            val second = client.lookup("Batman Begins", 2005, "Movie")
            assertEquals(first, second)
            assertEquals(2, requests.size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun discoverFetchesGenreCatalog() = runBlocking {
        val requests = mutableListOf<Request>()
        val payload = """{"metas":[{"id":"tt0468569","name":"The Dark Knight","releaseInfo":"2008","imdbRating":"9.1","genres":["Action","Crime"]}]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(payload.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val dir = Files.createTempDirectory("cinemeta-discover-test").toFile()
        try {
            val client = CinemetaClient(http = { http }, cacheDir = dir, baseUrl = "https://cinemeta.test")
            val items = client.discover(listOf(TmdbKind.Movie), genre = "Action", pages = 1)
            assertEquals(1, items.size)
            assertEquals("The Dark Knight", items.single().title)
            assertEquals(9.1, items.single().rating)
            assertTrue(requests.single().url.encodedPath.contains("genre=Action"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun tmdbParseSearchMapsGenreIds() {
        val json = """{"results":[{"id":1,"title":"Dune","release_date":"2021-09-15","genre_ids":[878,12],"vote_average":8.0,"vote_count":10}]}"""
        val parsed = TmdbClient.parseSearch(json, TmdbKind.Movie)
        assertEquals(listOf("Sci-Fi", "Adventure"), parsed.single().genres)
    }

    @Test
    fun parseAniListExtractsAnimeScoreGenresAndPoster() {
        val json = """{"data":{"Page":{"media":[{"title":{"english":"Frieren","romaji":"Sousou no Frieren"},"averageScore":91,"startDate":{"year":2023},"genres":["Adventure","Drama"],"coverImage":{"large":"https://img/f.jpg"}}]}}}"""
        val items = CinemetaClient.parseAniList(json)
        assertEquals(1, items.size)
        assertEquals("Frieren", items.single().title)
        assertEquals("Anime", items.single().typeName)
        assertEquals(9.1, items.single().rating)
        assertEquals(2023, items.single().year)
        assertEquals(listOf("Adventure", "Drama"), items.single().genres)
    }
}
