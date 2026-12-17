package seyir.shared

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchQuality
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import seyir.core.AppRelease
import seyir.core.AppUpdate
import seyir.core.hls.QualityTarget
import seyir.core.net.JsonDohDns
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedTests {
    @Test
    fun `androidApkFor and hasPlatformAsset recognize Android TV APK and checksums`() {
        val release = AppRelease(
            version = "1.0.10",
            name = "Devuz 1.0.10",
            notes = null,
            pageUrl = "https://github.com/o/r/releases/tag/1.0.10",
            assets = mapOf(
                "Devuz-tv.apk" to "https://example.com/Devuz-tv.apk",
                "SHA256SUMS-android-tv.txt" to "https://example.com/SHA256SUMS-android-tv.txt",
            ),
        )
        assertTrue(AppUpdate.hasPlatformAsset(release, "Android"))
        assertFalse(AppUpdate.hasPlatformAsset(release, "Windows 11"))
        assertTrue(
            AppUpdate.hasPlatformAsset(
                release.copy(assets = mapOf("devuz-linux-x64.flatpak" to "https://example.com/f")),
                "Linux",
            )
        )
        assertEquals("Devuz-tv.apk", AppUpdate.androidApkFor(release)?.key)
        assertEquals("SHA256SUMS-android-tv.txt", AppUpdate.checksumAssetFor(release, android = true)?.key)

        val unified = release.copy(
            assets = mapOf(
                "Devuz-legacy.apk" to "https://example.com/Devuz-legacy.apk",
                "Devuz.apk" to "https://example.com/Devuz.apk",
                "SHA256SUMS-android.txt" to "https://example.com/SHA256SUMS-android.txt",
            )
        )
        assertEquals("Devuz.apk", AppUpdate.androidApkFor(unified)?.key)
        assertEquals("SHA256SUMS-android.txt", AppUpdate.checksumAssetFor(unified, android = true)?.key)
    }

    @Test
    fun `RepositorySpecs normalizes shortcodes and repo urls`() {
        assertEquals("3737", RepositorySpecs.normalizeRepositoryInput("cloudstreamrepo://3737"))
        assertTrue(RepositorySpecs.isShortcode("megarepo"))
        assertFalse(RepositorySpecs.isShortcode("github.com/a/b"))
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/user/repo/builds/repo.json",
                "https://raw.githubusercontent.com/user/repo/master/repo.json",
                "https://raw.githubusercontent.com/user/repo/main/repo.json",
                "https://raw.githubusercontent.com/user/repo/builds/plugins.json",
            ),
            RepositorySpecs.repositoryUrls("https://github.com/user/repo"),
        )
        assertEquals(RepositorySpecs.MEGA_PROVIDER_NOTICE, RepositorySpecs.unsupportedMetaPluginReason("MegaProvider"))
        assertEquals(
            RepositorySpecs.MEGA_PROVIDER_NOTICE,
            RepositorySpecs.unsupportedMetaPluginReason("Other", listOf("com.lagradost.cloudstream3.plugins.RepositoryManager")),
        )
        assertEquals(null, RepositorySpecs.unsupportedMetaPluginReason("CineStream"))
    }

    @Test
    fun `WatchPartyProtocol matches equivalent repo urls and room codes`() {
        assertTrue(WatchPartyProtocol.sameRepoUrl("https://github.com/u/r/", "http://www.github.com/u/r"))
        assertFalse(WatchPartyProtocol.sameRepoUrl("https://github.com/u/r1", "https://github.com/u/r2"))
        assertEquals("ABC-123", WatchPartyProtocol.formatRoomCode("abc 123"))
    }

    @Test
    fun `JsonDohDns parses A and AAAA answers preferring IPv4`() {
        val sample = """
            {
              "Status": 0,
              "Answer": [
                {"name": "example.com", "type": 28, "data": "2606:4700::1"},
                {"name": "example.com", "type": 1, "data": "104.21.80.8"},
                {"name": "example.com", "type": 5, "data": "cname.example."}
              ]
            }
        """.trimIndent()
        val ips = JsonDohDns.parseAnswers(sample).map { it.hostAddress }
        assertEquals(listOf("104.21.80.8", "2606:4700:0:0:0:0:0:1"), ips)
    }

    @Test
    fun `orderedLinks pushes CAM prints last and discovers best clean match`() {
        val cam = kotlinx.coroutines.runBlocking {
            newExtractorLink("SrcCam", "HD-CAM 1080p", "https://ex/cam.m3u8", ExtractorLinkType.M3U8) { quality = Qualities.P1080.value }
        }
        val hd = kotlinx.coroutines.runBlocking {
            newExtractorLink("SrcHd", "Main 720p", "https://ex/hd.m3u8", ExtractorLinkType.M3U8) { quality = Qualities.P720.value }
        }
        val fourK = kotlinx.coroutines.runBlocking {
            newExtractorLink("Src4k", "Main 4K", "https://ex/4k.m3u8", ExtractorLinkType.M3U8) { quality = Qualities.P2160.value }
        }
        val ordered = orderedLinks(listOf(cam, hd, fourK))
        assertEquals(listOf("https://ex/4k.m3u8", "https://ex/hd.m3u8", "https://ex/cam.m3u8"), ordered.map { it.url })
        assertEquals("CAM", linkBadge(cam))
        assertEquals("4K", linkBadge(fourK))

        val api = object : MainAPI() { override var name = "P1" }
        val entry = DiscoverEntry(title = "Dune", typeName = "Movie", year = 2021)
        val camItem = api.newMovieSearchResponse("Dune HDCAM", "https://ex/cam", TvType.Movie) {
            quality = SearchQuality.HdCam
            year = 2021
        }
        val cleanItem = api.newMovieSearchResponse("Dune", "https://ex/hd", TvType.Movie) {
            quality = SearchQuality.HD
            year = 2021
        }
        assertEquals(2, DiscoverMatching.autoPlayTier(entry, camItem))
        assertEquals(0, DiscoverMatching.autoPlayTier(entry, cleanItem))
        assertEquals(cleanItem.url, DiscoverMatching.bestMatchForDiscover(entry, listOf(camItem, cleanItem))?.url)

        // Multi-audience ordering: 1080p cap puts 1080p & 720p ahead of 2160p, while CAM stays last
        val capped1080 = orderedLinks(listOf(fourK, hd, cam), QualityTarget.MaxHeight(1080))
        assertEquals(listOf("https://ex/hd.m3u8", "https://ex/4k.m3u8", "https://ex/cam.m3u8"), capped1080.map { it.url })

        // Candidate comparator: Highest prefers 4K multi-variant HLS, 720p cap prefers stream offering 720p
        val multi4k = CandidateQualityProfile(listOf(2160, 1080, 720), maxCleanQuality = 2160, minCleanQuality = 720, hasMultiQuality = true, subtitleCount = 10)
        val single1080 = CandidateQualityProfile(listOf(1080), maxCleanQuality = 1080, minCleanQuality = 1080, hasMultiQuality = false, subtitleCount = 1)
        val multi720 = CandidateQualityProfile(listOf(720, 480), maxCleanQuality = 720, minCleanQuality = 480, hasMultiQuality = true, subtitleCount = 2)
        assertEquals(multi4k, listOf(single1080, multi4k, multi720).sortedWith(discoverCandidateComparator(QualityTarget.Highest)).first())
        assertEquals(multi720, listOf(single1080, multi720).sortedWith(discoverCandidateComparator(QualityTarget.MaxHeight(720))).first())
    }
}
