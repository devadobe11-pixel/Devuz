package seyir.shared

import seyir.core.AppRelease
import seyir.core.AppUpdate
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
    }
}
