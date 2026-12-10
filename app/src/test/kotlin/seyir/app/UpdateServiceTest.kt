package seyir.app

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import seyir.app.i18n.I18n
import seyir.core.AppDirs
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateServiceTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @AfterTest
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun `checkNow waits for matching OS asset and resets dismissal on newer version`() {
        val osAsset = if (AppDirs.isWindows) "Devuz-1.0.5.exe" else "Devuz-1.0.5.dmg"
        var releasesJson = "[]"
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val projectPath = URLEncoder.encode(UpdateService.REPOSITORY, StandardCharsets.UTF_8)
        server.createContext("/") { exchange ->
            if (exchange.requestURI.rawPath != "/projects/$projectPath/releases") {
                exchange.sendResponseHeaders(404, 0)
                exchange.responseBody.close()
                return@createContext
            }
            val bytes = releasesJson.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val service = UpdateService(
                scope = scope,
                autoCheckEnabled = { true },
                onShutdown = {},
                currentVersion = "1.0.4",
            ).apply {
                apiBaseUrl = "http://localhost:${server.address.port}"
                githubApiBaseUrl = null
                httpClientFactory = { OkHttpClient() }
                autoStage = false
            }

            // Empty GitLab releases list stays quiet and reports no release yet on manual check
            assertEquals(I18n.current.noReleaseYet, runBlocking { service.checkNow(manual = true) })
            assertNull(service.available)

            // Upcoming or asset-less release keeps auto-check quiet and manual check notes build status
            releasesJson = """[{"tag_name":"1.0.5","name":"Devuz 1.0.5","_links":{"self":"https://example.com/1.0.5"},"assets":{"links":[]}}]"""
            runBlocking { service.checkNow(manual = false) }
            assertNull(service.available)
            val buildingMsg = runBlocking { service.checkNow(manual = true) }
            assertEquals(I18n.current.releaseBuilding("1.0.5"), buildingMsg)
            assertNull(service.available)

            // Once matching OS asset is attached to GitLab release, available pops up and dismissing only hides 1.0.5
            val extra = if (AppDirs.isWindows) "" else """,{"name":"devuz_1.0.5_amd64.deb","direct_asset_url":"https://example.com/deb"}"""
            releasesJson = """[{"tag_name":"1.0.5","name":"Devuz 1.0.5","_links":{"self":"https://example.com/1.0.5"},"assets":{"links":[{"name":"$osAsset","direct_asset_url":"https://example.com/dl"}$extra]}}]"""
            runBlocking { service.checkNow(manual = false) }
            assertNotNull(service.available)
            assertEquals("1.0.5", service.available?.version)
            assertFalse(service.dismissed)
            service.dismissed = true
            assertTrue(service.dismissed)

            // Newer version clears per-version dismissal so 1.0.6 notifies immediately
            val nextAsset = osAsset.replace("1.0.5", "1.0.6")
            releasesJson = """[{"tag_name":"1.0.6","name":"Devuz 1.0.6","_links":{"self":"https://example.com/1.0.6"},"assets":{"links":[{"name":"$nextAsset","direct_asset_url":"https://example.com/dl2"},{"name":"devuz_1.0.6_amd64.deb","direct_asset_url":"https://example.com/deb2"}]}}]"""
            runBlocking { service.checkNow(manual = false) }
            assertEquals("1.0.6", service.available?.version)
            assertFalse(service.dismissed)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `stageNow downloads verifies and reuses cached installer before exposing ready`() {
        if (!AppDirs.isWindows) return
        val payload = "dummy-installer-bytes".toByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val sumsText = "$sha256  Devuz-1.0.7.exe\n"
        var installerHits = 0
        val cacheDir = Files.createTempDirectory("seyir-update-stage").toFile()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val projectPath = URLEncoder.encode(UpdateService.REPOSITORY, StandardCharsets.UTF_8)
        server.createContext("/") { exchange ->
            val base = "http://localhost:${server.address.port}"
            val (code, body) = when (exchange.requestURI.rawPath) {
                "/projects/$projectPath/releases" -> 200 to """[{"tag_name":"1.0.7","name":"Devuz 1.0.7","_links":{"self":"$base/rel"},"assets":{"links":[{"name":"Devuz-1.0.7.exe","direct_asset_url":"$base/dl.exe"},{"name":"SHA256SUMS-windows.txt","direct_asset_url":"$base/sums.txt"}]}}]""".toByteArray()
                "/sums.txt" -> 200 to sumsText.toByteArray()
                "/dl.exe" -> {
                    installerHits++
                    200 to payload
                }
                else -> 404 to ByteArray(0)
            }
            exchange.sendResponseHeaders(code, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val service = UpdateService(
                scope = scope,
                autoCheckEnabled = { true },
                onShutdown = {},
                currentVersion = "1.0.6",
            ).apply {
                apiBaseUrl = "http://localhost:${server.address.port}"
                githubApiBaseUrl = null
                httpClientFactory = { OkHttpClient() }
                autoStage = false
                updateCacheDir = cacheDir
            }

            runBlocking { service.checkNow(manual = false) }
            val release = service.available
            assertNotNull(release)
            assertNull(service.readyVersion)
            if (AppDirs.isWindows) assertNull(service.ready)

            val staged = runBlocking { service.stageNow(release) }
            assertEquals("Devuz-1.0.7.exe", staged.name)
            assertEquals("1.0.7", service.readyVersion)
            assertEquals("1.0.7", service.ready?.version)
            assertEquals(1, installerHits)

            // Valid cached file is reused without re-downloading
            runBlocking { service.stageNow(release) }
            assertEquals(1, installerHits)
        } finally {
            server.stop(0)
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun `buildApplyScript runs silent installer and relaunches Devuz exe`() {
        val exe = File("C:\\Users\\O'Brien\\AppData\\Local\\Devuz\\Devuz.exe")
        val installer = File("C:\\Temp\\Devuz-1.0.7.exe")
        val exeScript = UpdateService.buildApplyScript(4242L, installer, exe)
        assertTrue(exeScript.contains("Get-Process -Id 4242"))
        assertTrue(exeScript.contains("O''Brien"))
        assertTrue(exeScript.contains("'/qn', '/norestart'"))
        assertTrue(exeScript.contains("Start-Process -FilePath '${exe.absolutePath.replace("'", "''")}'"))

        val msiScript = UpdateService.buildApplyScript(99L, File("C:\\Temp\\Devuz-1.0.7.msi"), null)
        assertTrue(msiScript.contains("'msiexec.exe'"))
        assertTrue(msiScript.contains("'/i'"))
        assertTrue(msiScript.contains("'/qn', '/norestart'"))
    }

    @Test
    fun `checkNow checks both GitLab and GitHub and prefers newest platform-ready release`() {
        val osAsset = if (AppDirs.isWindows) "Devuz-1.0.9.exe" else if (System.getProperty("os.name").contains("mac", true)) "Devuz-1.0.9-macos-arm64.dmg" else "devuz_1.0.9_amd64.deb"
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val projectPath = URLEncoder.encode(UpdateService.REPOSITORY, StandardCharsets.UTF_8)
        server.createContext("/") { exchange ->
            val base = "http://localhost:${server.address.port}"
            val (code, body) = when (exchange.requestURI.rawPath) {
                "/projects/$projectPath/releases" -> 500 to ByteArray(0)
                "/repos/${UpdateService.GITHUB_REPOSITORY}/releases" -> 200 to """[{"tag_name":"1.0.9","name":"Devuz 1.0.9","html_url":"$base/gh/1.0.9","assets":[{"name":"$osAsset","browser_download_url":"$base/gh/dl"}]}]""".toByteArray()
                else -> 404 to ByteArray(0)
            }
            exchange.sendResponseHeaders(code, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://localhost:${server.address.port}"
            val service = UpdateService(
                scope = scope,
                autoCheckEnabled = { true },
                onShutdown = {},
                currentVersion = "1.0.8",
            ).apply {
                apiBaseUrl = base
                githubApiBaseUrl = base
                httpClientFactory = { OkHttpClient() }
                autoStage = false
            }
            runBlocking { service.checkNow(manual = false) }
            assertEquals("1.0.9", service.available?.version)
            assertEquals("$base/gh/dl", service.available?.assets?.get(osAsset))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `install falls back to secondary feed when primary checksum fails`() {
        if (!AppDirs.isWindows) return
        val payload = "fallback-installer-bytes".toByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val cacheDir = Files.createTempDirectory("seyir-update-fallback").toFile()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val projectPath = URLEncoder.encode(UpdateService.REPOSITORY, StandardCharsets.UTF_8)
        server.createContext("/") { exchange ->
            val base = "http://localhost:${server.address.port}"
            val (code, body) = when (exchange.requestURI.rawPath) {
                "/projects/$projectPath/releases" -> 200 to """[{"tag_name":"1.0.9","name":"Devuz 1.0.9","_links":{"self":"$base/gl"},"assets":{"links":[{"name":"Devuz-1.0.9.exe","direct_asset_url":"$base/gl/dl.exe"},{"name":"SHA256SUMS-windows.txt","direct_asset_url":"$base/gl/html"}]}}]""".toByteArray()
                "/repos/${UpdateService.GITHUB_REPOSITORY}/releases" -> 200 to """[{"tag_name":"1.0.9","name":"Devuz 1.0.9","html_url":"$base/gh","assets":[{"name":"Devuz-1.0.9.exe","browser_download_url":"$base/gh/dl.exe"},{"name":"SHA256SUMS-windows.txt","browser_download_url":"$base/gh/sums.txt"}]}]""".toByteArray()
                "/gl/html" -> 200 to "<html><body>Redirecting...</body></html>".toByteArray()
                "/gh/sums.txt" -> 200 to "$sha256  Devuz-1.0.9.exe\n".toByteArray()
                "/gh/dl.exe" -> 200 to payload
                else -> 404 to ByteArray(0)
            }
            exchange.sendResponseHeaders(code, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://localhost:${server.address.port}"
            var launched: File? = null
            val service = UpdateService(
                scope = scope,
                autoCheckEnabled = { true },
                onShutdown = {},
                currentVersion = "1.0.8",
            ).apply {
                apiBaseUrl = base
                githubApiBaseUrl = base
                httpClientFactory = { OkHttpClient() }
                autoStage = false
                updateCacheDir = cacheDir
                installerLauncher = { launched = it }
                exitApp = {}
            }
            runBlocking { service.checkNow(manual = false) }
            var err: String? = null
            service.install { err = it }
            val deadline = System.currentTimeMillis() + 5_000L
            while (launched == null && err == null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertNull(err)
            assertEquals("Devuz-1.0.9.exe", launched?.name)
            assertEquals("1.0.9", service.readyVersion)
        } finally {
            server.stop(0)
            cacheDir.deleteRecursively()
        }
    }
}
