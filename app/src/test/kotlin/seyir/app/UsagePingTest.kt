package seyir.app

import com.sun.net.httpserver.HttpServer
import seyir.app.data.AppSettings
import seyir.app.data.SettingsStore
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UsagePingTest {
    @Test
    fun `send posts installId version and os cleanly`() {
        var method = ""
        var body = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ping") { ex ->
            method = ex.requestMethod
            body = ex.requestBody.readBytes().decodeToString()
            ex.sendResponseHeaders(204, -1)
            ex.close()
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/ping"
            assertTrue(UsagePing.send("id-123", "1.0.9", "windows", endpoint = url))
            assertEquals("POST", method)
            assertTrue(body.contains("\"installId\":\"id-123\""))
            assertTrue(body.contains("\"version\":\"1.0.9\""))
            assertTrue(body.contains("\"os\":\"windows\""))

            assertFalse(UsagePing.send("", "1.0.9", "windows", endpoint = url))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `unreachable endpoint fails quietly without throwing`() {
        assertFalse(UsagePing.send("id-123", "1.0.9", endpoint = "http://127.0.0.1:1/ping"))
    }

    @Test
    fun `shareAnonymousUsage defaults true and persists toggle`() {
        val dir = Files.createTempDirectory("seyir-usage-test").toFile()
        try {
            val store = SettingsStore(File(dir, "settings.json"), cipher = null)
            assertTrue(store.current.shareAnonymousUsage)
            assertEquals("", AppSettings().installId)
            store.update { it.copy(shareAnonymousUsage = false, installId = "abc") }
            val reloaded = SettingsStore(File(dir, "settings.json"), cipher = null)
            assertFalse(reloaded.current.shareAnonymousUsage)
            assertEquals("abc", reloaded.current.installId)
        } finally {
            dir.deleteRecursively()
        }
    }
}
