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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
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
                httpClientFactory = { OkHttpClient() }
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
}
