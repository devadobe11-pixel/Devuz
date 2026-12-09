package devuz.tv

import devuz.tv.data.TvBookmark
import devuz.tv.data.TvStore
import devuz.tv.data.TvWatchEntry
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TvStoreTest {
    @Test
    fun `persists installId watch progress and bookmarks`() {
        val dir = Files.createTempDirectory("devuz-tv-store").toFile()
        try {
            val first = TvStore(dir)
            val id = first.state.settings.installId
            assertTrue(id.isNotBlank())

            first.recordProgress(
                TvWatchEntry(
                    provider = "TestSite",
                    loadUrl = "https://example.com/show",
                    showName = "Show",
                    itemTitle = "S1 E1",
                    itemData = "https://example.com/ep1",
                    season = 1,
                    episode = 1,
                    positionMs = 50_000L,
                    durationMs = 100_000L,
                )
            )
            assertTrue(first.toggleBookmark(TvBookmark("TestSite", "https://example.com/show", "Show")))
            assertTrue(first.isBookmarked("TestSite", "https://example.com/show"))

            first.update {
                it.copy(
                    settings = it.settings.copy(
                        watchPartyNickname = "Tester",
                        prefer1080pOnPhone = false,
                        recentSearches = listOf("Dhindora"),
                    )
                )
            }
            val reloaded = TvStore(dir)
            assertEquals(id, reloaded.state.settings.installId)
            assertEquals("Tester", reloaded.state.settings.watchPartyNickname)
            assertFalse(reloaded.state.settings.prefer1080pOnPhone)
            assertEquals(listOf("Dhindora"), reloaded.state.settings.recentSearches)
            assertEquals(1, reloaded.state.history.size)
            assertEquals(0.5f, reloaded.state.history.first().progress)
            assertFalse(reloaded.toggleBookmark(TvBookmark("TestSite", "https://example.com/show", "Show")))
            assertFalse(reloaded.isBookmarked("TestSite", "https://example.com/show"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
