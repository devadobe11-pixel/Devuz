package devuz.tv

import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import devuz.tv.data.TvBookmark
import devuz.tv.data.TvStore
import devuz.tv.data.TvWatchEntry
import devuz.tv.runtime.extractPluginAssets
import devuz.tv.runtime.isTelevisionEnvironment
import devuz.tv.ui.VideoQualityCandidate
import devuz.tv.ui.preferredPlayerSurfaceType
import devuz.tv.ui.rankVideoQualityCandidates
import devuz.tv.ui.videoHeightLabel
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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
            // Same show, different episode replaces the old episode banner cleanly.
            first.recordProgress(
                TvWatchEntry(
                    provider = "TestSite",
                    loadUrl = "https://example.com/show",
                    showName = "Show",
                    itemTitle = "S1 E2",
                    itemData = "https://example.com/ep2",
                    season = 1,
                    episode = 2,
                    positionMs = 25_000L,
                    durationMs = 100_000L,
                )
            )
            assertEquals(1, first.state.history.size)
            assertEquals("S1 E2", first.state.history.first().itemTitle)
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
            assertEquals(0.25f, reloaded.state.history.first().progress)
            reloaded.clearHistory()
            assertTrue(reloaded.state.history.isEmpty())
            assertFalse(reloaded.toggleBookmark(TvBookmark("TestSite", "https://example.com/show", "Show")))
            assertFalse(reloaded.isBookmarked("TestSite", "https://example.com/show"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `stops link collection after grace window or max timeout`() {
        assertFalse(shouldStopCollectingLinks(hasAnyLink = true, firstLinkAtMs = 1_000L, startedAtMs = 0L, nowMs = 4_500L, graceMs = 4_000L, maxMs = 25_000L))
        assertTrue(shouldStopCollectingLinks(hasAnyLink = true, firstLinkAtMs = 1_000L, startedAtMs = 0L, nowMs = 5_000L, graceMs = 4_000L, maxMs = 25_000L))
        assertFalse(shouldStopCollectingLinks(hasAnyLink = false, firstLinkAtMs = 0L, startedAtMs = 0L, nowMs = 24_000L, graceMs = 4_000L, maxMs = 25_000L))
        assertTrue(shouldStopCollectingLinks(hasAnyLink = false, firstLinkAtMs = 0L, startedAtMs = 0L, nowMs = 25_000L, graceMs = 4_000L, maxMs = 25_000L))
        assertEquals(45_000L, TvViewModel.LINK_MAX_MS)
        assertFalse(shouldStopCollectingLinks(hasAnyLink = false, firstLinkAtMs = 0L, startedAtMs = 0L, nowMs = 25_000L, graceMs = TvViewModel.LINK_GRACE_MS, maxMs = TvViewModel.LINK_MAX_MS))
        assertTrue(shouldStopCollectingLinks(hasAnyLink = true, firstLinkAtMs = 25_000L, startedAtMs = 0L, nowMs = 27_500L, graceMs = TvViewModel.LINK_GRACE_MS, maxMs = TvViewModel.LINK_MAX_MS))
    }

    @OptIn(UnstableApi::class)
    @Test
    fun `detects standard and AOSP Leanback televisions`() {
        assertTrue(isTelevisionEnvironment(Configuration.UI_MODE_TYPE_TELEVISION, hasLeanback = false, hasTouchscreen = false))
        assertTrue(isTelevisionEnvironment(Configuration.UI_MODE_TYPE_NORMAL, hasLeanback = true, hasTouchscreen = false))
        assertFalse(isTelevisionEnvironment(Configuration.UI_MODE_TYPE_NORMAL, hasLeanback = true, hasTouchscreen = true))
        assertFalse(isTelevisionEnvironment(Configuration.UI_MODE_TYPE_NORMAL, hasLeanback = false, hasTouchscreen = true))
        assertEquals(SURFACE_TYPE_SURFACE_VIEW, preferredPlayerSurfaceType(isTv = true))
        assertEquals(SURFACE_TYPE_TEXTURE_VIEW, preferredPlayerSurfaceType(isTv = false))
    }

    @Test
    fun `extracts plugin assets safely and rejects zip traversal`() {
        val dir = Files.createTempDirectory("devuz-assets-test").toFile()
        try {
            val archive = File(dir, "plugin.cs3")
            ZipOutputStream(archive.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("assets/scrapers/test.js"))
                zip.write("console.log(1);".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets/../escaped.txt"))
                zip.write("bad".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets/../../escaped-root.txt"))
                zip.write("bad".toByteArray())
                zip.closeEntry()
            }
            val dest = File(dir, "out")
            assertEquals(1, extractPluginAssets(archive, dest))
            assertTrue(File(dest, "assets/scrapers/test.js").isFile)
            assertFalse(File(dest, "escaped.txt").exists())
            assertFalse(File(dir, "escaped-root.txt").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `rankVideoQualityCandidates deduplicates heights prefers selected and formats labels`() {
        val candidates = listOf(
            VideoQualityCandidate(height = 720, bitrate = 2_500_000, selected = false, payload = "720"),
            VideoQualityCandidate(height = 1080, bitrate = 8_000_000, selected = false, payload = "1080-high"),
            VideoQualityCandidate(height = 1080, bitrate = 4_000_000, selected = true, payload = "1080-sel"),
            VideoQualityCandidate(height = 2160, bitrate = 16_000_000, selected = false, payload = "4k"),
            VideoQualityCandidate(height = 0, bitrate = 1_000, selected = false, payload = "bad"),
        )
        val ranked = rankVideoQualityCandidates(candidates)
        assertEquals(listOf("4k", "1080-sel", "720"), ranked.map { it.payload })
        assertEquals(listOf("4K", "1080p", "720p"), ranked.map { videoHeightLabel(it.height) })
        assertTrue(ranked[1].selected)
    }
}
