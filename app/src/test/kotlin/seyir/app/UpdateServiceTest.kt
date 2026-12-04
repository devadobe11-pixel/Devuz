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
        val osAsset = if (AppDirs.isWindows) "Devuz-1.0.4.exe" else "Devuz-1.0.4.dmg"
        var latestJson = """{"tag_name":"1.0.4","name":"Devuz 1.0.4","html_url":"https://example.com/1.0.4","assets":[]}"""
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/repos/${UpdateService.REPOSITORY}/releases/latest") { exchange ->
            val bytes = latestJson.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val service = UpdateService(
                scope = scope,
                autoCheckEnabled = { true },
                githubToken = { "" },
                onShutdown = {},
                currentVersion = "1.0.3",
            ).apply {
                apiBaseUrl = "http://localhost:${server.address.port}"
                httpClientFactory = { OkHttpClient() }
            }

            // While CI is still building (no OS asset yet), auto-check stays quiet and manual check notes build status
            runBlocking { service.checkNow(manual = false) }
            assertNull(service.available)
            val buildingMsg = runBlocking { service.checkNow(manual = true) }
            assertEquals(I18n.current.releaseBuilding("1.0.4"), buildingMsg)
            assertNull(service.available)

            // Once matching OS asset is live on GitHub, available pops up and dismissing only hides 1.0.4
            val extra = if (AppDirs.isWindows) "" else ""","devuz_1.0.4_amd64.deb""""
            latestJson = """{"tag_name":"1.0.4","name":"Devuz 1.0.4","html_url":"https://example.com/1.0.4","assets":[{"name":"$osAsset","url":"https://example.com/dl"}${if (extra.isNotEmpty()) """,{"name":"devuz_1.0.4_amd64.deb","url":"https://example.com/deb"}""" else ""}]}"""
            runBlocking { service.checkNow(manual = false) }
            assertNotNull(service.available)
            assertEquals("1.0.4", service.available?.version)
            assertFalse(service.dismissed)
            service.dismissed = true
            assertTrue(service.dismissed)

            // Newer version clears per-version dismissal so 1.0.5 notifies immediately
            val nextAsset = osAsset.replace("1.0.4", "1.0.5")
            latestJson = """{"tag_name":"1.0.5","name":"Devuz 1.0.5","html_url":"https://example.com/1.0.5","assets":[{"name":"$nextAsset","url":"https://example.com/dl2"},{"name":"devuz_1.0.5_amd64.deb","url":"https://example.com/deb2"}]}"""
            runBlocking { service.checkNow(manual = false) }
            assertEquals("1.0.5", service.available?.version)
            assertFalse(service.dismissed)
        } finally {
            server.stop(0)
        }
    }
}
