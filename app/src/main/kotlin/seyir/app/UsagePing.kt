package seyir.app

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import seyir.core.AppDirs
import seyir.core.SeyirLog
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Fire-and-forget anonymous startup ping for aggregate DAU / install version counts. */
internal object UsagePing {
    private const val TAG = "UsagePing"
    const val DEFAULT_PING_URL = "https://devuz-watch-party.devuz-watch-party.workers.dev/ping"

    private val mapper = jacksonObjectMapper()
    private val client by lazy {
        HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build()
    }

    fun currentOs(): String {
        if (AppDirs.isWindows) return "windows"
        val name = System.getProperty("os.name").orEmpty().lowercase()
        return if ("mac" in name || "darwin" in name) "macos" else "linux"
    }

    fun send(
        installId: String,
        version: String,
        os: String = currentOs(),
        endpoint: String = DEFAULT_PING_URL,
        httpClient: HttpClient = client,
    ): Boolean = runCatching {
        if (installId.isBlank()) return@runCatching false
        val body = mapper.writeValueAsString(mapOf("installId" to installId, "version" to version, "os" to os))
        val request = HttpRequest.newBuilder(URI.create(endpoint))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.discarding())
        response.statusCode() in 200..299
    }.onFailure { err ->
        SeyirLog.d(TAG, "Kullanım sayacı gönderilemedi: ${err.message}")
    }.getOrDefault(false)
}
