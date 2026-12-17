package seyir.core

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdateTest {
    @Test
    fun comparesVersions() {
        assertTrue(AppUpdate.isNewer("v1.0.1", "1.0.0"))
        assertTrue(AppUpdate.isNewer("1.10.0", "1.9.9"))
        assertTrue(AppUpdate.isNewer("2", "1.9"))
        assertFalse(AppUpdate.isNewer("1.0", "1.0.0"))
        assertFalse(AppUpdate.isNewer("v1.0.0", "1.0.0"))
        assertFalse(AppUpdate.isNewer("1.0.0-beta", "1.0.0"))
        assertFalse(AppUpdate.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun comparesPrereleases() {
        // Ön sürüm kullanan, aynı numaralı son sürümü ve sonraki ön sürümleri görür
        assertTrue(AppUpdate.isNewer("1.0.0", "1.0.0-beta.4"))
        assertTrue(AppUpdate.isNewer("v1.0.0-beta.5", "1.0.0-beta.4"))
        assertTrue(AppUpdate.isNewer("1.0.0-beta.10", "1.0.0-beta.9"))
        assertTrue(AppUpdate.isNewer("1.0.0-rc.1", "1.0.0-beta.9"))
        assertTrue(AppUpdate.isNewer("1.0.0-beta.1", "1.0.0-beta"))
        assertFalse(AppUpdate.isNewer("1.0.0-beta.4", "1.0.0-beta.4"))
        assertFalse(AppUpdate.isNewer("1.0.0-beta.3", "1.0.0-beta.4"))
        assertTrue(AppUpdate.isPrerelease("1.0.0-beta.4"))
        assertFalse(AppUpdate.isPrerelease("1.0.0+build.7"))
    }

    @Test
    fun picksNewestReleaseFromList() {
        val json = jacksonObjectMapper().readTree(
            """[{"tag_name":"v1.0.0-beta.6","draft":true},
                {"tag_name":"v1.0.0-beta.5","prerelease":true},
                {"tag_name":"v0.9.0"},
                {"tag_name":"v1.0.0-beta.4","prerelease":true}]"""
        )
        assertEquals("1.0.0-beta.5", AppUpdate.newestRelease(json, includePrereleases = true)?.version)
        assertEquals("0.9.0", AppUpdate.newestRelease(json, includePrereleases = false)?.version)
    }

    @Test
    fun parsesReleaseAndPicksInstaller() {
        val json = jacksonObjectMapper().readTree(
            """{"tag_name":"v1.1.0","name":"Seyir 1.1.0","body":"Yenilikler","html_url":"https://github.com/o/r/releases/tag/v1.1.0",
               "assets":[{"name":"seyir_1.1.0_amd64.deb","url":"https://api.github.com/a/1"},
                         {"name":"Seyir-1.1.0.exe","url":"https://api.github.com/a/2","browser_download_url":"https://github.com/o/r/releases/download/v1.1.0/Seyir-1.1.0.exe"},
                         {"name":"Seyir-1.1.0.msi","url":"https://api.github.com/a/3"}]}"""
        )
        val release = AppUpdate.parseRelease(json)!!
        assertEquals("1.1.0", release.version)
        assertEquals("https://github.com/o/r/releases/download/v1.1.0/Seyir-1.1.0.exe", release.assets["Seyir-1.1.0.exe"])
        assertEquals("Seyir-1.1.0.msi", AppUpdate.installerFor(release, windows = true)?.key)
        assertNull(AppUpdate.installerFor(release, windows = false))
        assertNull(AppUpdate.parseRelease(jacksonObjectMapper().readTree("""{"message":"Not Found"}""")))
    }

    @Test
    fun detectsPlatformAssetReadinessAndWindowsSums() {
        val emptyRelease = AppRelease("1.0.4", "Devuz 1.0.4", null, "https://github.com/o/r/1.0.4", emptyMap())
        assertFalse(AppUpdate.hasPlatformAsset(emptyRelease, "Windows 11"))
        assertFalse(AppUpdate.hasPlatformAsset(emptyRelease, "Mac OS X"))
        assertFalse(AppUpdate.hasPlatformAsset(emptyRelease, "Linux"))

        val built = emptyRelease.copy(
            assets = mapOf(
                "Devuz-1.0.4.exe" to "https://api.github.com/a/1",
                "SHA256SUMS-windows.txt" to "https://api.github.com/a/2",
                "Devuz-1.0.4-macos-arm64.dmg" to "https://api.github.com/a/3",
                "devuz_1.0.4_amd64.deb" to "https://api.github.com/a/4",
            ),
        )
        assertTrue(AppUpdate.hasPlatformAsset(built, "Windows 11"))
        assertTrue(AppUpdate.hasPlatformAsset(built, "Mac OS X"))
        assertTrue(AppUpdate.hasPlatformAsset(built, "Linux"))
        assertEquals("SHA256SUMS-windows.txt", AppUpdate.checksumAssetFor(built)?.key)

        val multi = built.copy(
            assets = built.assets + mapOf(
                "Devuz-1.0.4-macos-x64.dmg" to "https://api.github.com/a/5",
                "SHA256SUMS-macos.txt" to "https://api.github.com/a/6",
                "devuz-linux-x64.flatpak" to "https://api.github.com/a/7",
                "SHA256SUMS-flatpak.txt" to "https://api.github.com/a/8",
                "SHA256SUMS-linux.txt" to "https://api.github.com/a/9",
            ),
        )
        assertEquals("Devuz-1.0.4-macos-arm64.dmg", AppUpdate.packageFor(multi, "Mac OS X", "aarch64")?.name)
        assertEquals("Devuz-1.0.4-macos-x64.dmg", AppUpdate.packageFor(multi, "Mac OS X", "x86_64")?.name)
        assertEquals("SHA256SUMS-macos.txt", AppUpdate.checksumAssetFor(multi, UpdatePackageKind.MACOS_DMG)?.key)
        assertEquals(
            "devuz-linux-x64.flatpak",
            AppUpdate.packageFor(multi, "Linux", "amd64", UpdatePackageKind.LINUX_FLATPAK)?.name,
        )
        assertEquals("SHA256SUMS-flatpak.txt", AppUpdate.checksumAssetFor(multi, UpdatePackageKind.LINUX_FLATPAK)?.key)
        assertEquals(
            "devuz_1.0.4_amd64.deb",
            AppUpdate.packageFor(multi, "Linux", "amd64", UpdatePackageKind.LINUX_DEB)?.name,
        )
        assertEquals("SHA256SUMS-linux.txt", AppUpdate.checksumAssetFor(multi, UpdatePackageKind.LINUX_DEB)?.key)
    }

    @Test
    fun parsesGitLabReleasesAndFiltersUpcomingOrPrerelease() {
        val json = jacksonObjectMapper().readTree(
            """[
                {"tag_name":"1.0.6","name":"Devuz 1.0.6","upcoming_release":true,"_links":{"self":"https://gitlab.com/o/r/-/releases/1.0.6"},"assets":{"links":[{"name":"Devuz-1.0.6.exe","direct_asset_url":"https://gitlab.com/o/r/-/releases/1.0.6/downloads/Devuz-1.0.6.exe"}]}},
                {"tag_name":"1.0.6-beta.1","name":"Devuz 1.0.6 Beta","_links":{"self":"https://gitlab.com/o/r/-/releases/1.0.6-beta.1"},"assets":{"links":[]}},
                {"tag_name":"1.0.5","name":"Devuz 1.0.5","description":"GitLab notes","_links":{"self":"https://gitlab.com/o/r/-/releases/1.0.5"},
                 "assets":{"links":[
                   {"name":"Devuz-1.0.5.exe","url":"https://gitlab.com/pkg/Devuz-1.0.5.exe","direct_asset_url":"https://gitlab.com/o/r/-/releases/1.0.5/downloads/Devuz-1.0.5.exe"},
                   {"name":"SHA256SUMS-windows.txt","direct_asset_url":"https://gitlab.com/o/r/-/releases/1.0.5/downloads/SHA256SUMS-windows.txt"}
                 ]}}
            ]"""
        )
        val stable = AppUpdate.newestRelease(json, includePrereleases = false)!!
        assertEquals("1.0.5", stable.version)
        assertEquals("GitLab notes", stable.notes)
        assertEquals("https://gitlab.com/o/r/-/releases/1.0.5", stable.pageUrl)
        assertEquals("https://gitlab.com/o/r/-/releases/1.0.5/downloads/Devuz-1.0.5.exe", stable.assets["Devuz-1.0.5.exe"])
        assertEquals("1.0.6-beta.1", AppUpdate.newestRelease(json, includePrereleases = true)?.version)
    }
}
