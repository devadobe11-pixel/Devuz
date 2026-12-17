package devuz.tv.runtime

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import seyir.core.AppRelease
import seyir.core.AppUpdate
import seyir.core.UpdateIntegrity
import seyir.core.UpdateVerification
import java.io.File
import java.net.URLEncoder

object TvUsagePing {
    private const val TAG = "TvUsagePing"
    private const val ENDPOINT = "https://devuz-watch-party.devuz-watch-party.workers.dev/ping"
    private val mapper = jacksonObjectMapper()

    suspend fun send(installId: String, version: String, client: OkHttpClient, isTv: Boolean) = withContext(Dispatchers.IO) {
        if (installId.isBlank()) return@withContext
        runCatching {
            val os = if (isTv) "android-tv" else "android"
            val payload = mapper.writeValueAsString(mapOf("installId" to installId, "version" to version, "os" to os))
            val req = Request.Builder()
                .url(ENDPOINT)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().close()
        }.onFailure { Log.d(TAG, "Usage ping failed: ${it.message}") }
    }
}

class TvUpdateService(private val context: Context, private val client: OkHttpClient, val currentVersion: String) {
    private val mapper = jacksonObjectMapper()
    private val updateDir: File get() = File(context.cacheDir, "update")

    suspend fun checkLatestReleases(): List<AppRelease> = withContext(Dispatchers.IO) {
        val includePre = AppUpdate.isPrerelease(currentVersion)
        val project = URLEncoder.encode(GITLAB_REPO, "UTF-8")
        val feeds = listOf(
            "https://gitlab.com/api/v4/projects/$project/releases?per_page=20" to "application/json",
            "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=20" to "application/vnd.github+json",
        )
        val candidates = feeds.mapNotNull { (url, accept) ->
            runCatching {
                val req = Request.Builder().url(url).header("Accept", accept).build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) null
                    else AppUpdate.newestRelease(mapper.readTree(res.body.string()), includePrereleases = includePre)
                }
            }.getOrNull()
        }
            .filter { AppUpdate.isNewer(it.version, currentVersion) && AppUpdate.androidApkFor(it) != null }
            .sortedWith { a, b ->
                when {
                    AppUpdate.isNewer(a.version, b.version) -> -1
                    AppUpdate.isNewer(b.version, a.version) -> 1
                    else -> 0
                }
            }
        val newestVersion = candidates.firstOrNull()?.version
        if (newestVersion == null) pruneUpdateCache(keepName = null)
        candidates.filter { it.version == newestVersion }
    }

    suspend fun checkLatest(): AppRelease? = checkLatestReleases().firstOrNull()

    suspend fun stageWithFallback(candidates: List<AppRelease>): File = withContext(Dispatchers.IO) {
        var firstError: Throwable? = null
        for (release in candidates) {
            val result = runCatching { downloadAndVerifyApk(release) }
            if (result.isSuccess) return@withContext result.getOrThrow()
            val err = result.exceptionOrNull()
            if (firstError == null) firstError = err
            Log.w(TAG, "Update source failed for ${release.version}: ${err?.message}")
        }
        throw firstError ?: IllegalStateException("No Android APK update source")
    }

    suspend fun downloadAndVerifyApk(release: AppRelease): File = withContext(Dispatchers.IO) {
        val apkEntry = AppUpdate.androidApkFor(release) ?: error("No Android APK in ${release.version}")
        val sumsEntry = AppUpdate.checksumAssetFor(release, android = true) ?: error("Missing SHA256SUMS-android.txt")
        val sums = downloadBytes(sumsEntry.value)
        val dir = updateDir.apply { mkdirs() }
        val safeName = File(apkEntry.key).name
        val target = File(dir, safeName)
        if (target.isFile && UpdateIntegrity.verifyListedHash(sums, apkEntry.key, UpdateIntegrity.sha256Hex(target), sumsEntry.key) == UpdateVerification.Ok) {
            pruneUpdateCache(safeName)
            return@withContext target
        }

        val part = File(dir, "$safeName.part")
        val req = Request.Builder().url(apkEntry.value).apply {
            if (apkEntry.value.contains("://api.github.com/", ignoreCase = true)) header("Accept", "application/octet-stream")
        }.build()
        client.newCall(req).execute().use { res ->
            check(res.isSuccessful) { "APK download failed (HTTP ${res.code})" }
            res.body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        }
        val verdict = UpdateIntegrity.verifyListedHash(sums, apkEntry.key, UpdateIntegrity.sha256Hex(part), sumsEntry.key)
        check(verdict == UpdateVerification.Ok) { "Update verification failed: $verdict" }
        target.delete()
        check(part.renameTo(target)) { "Could not stage APK" }
        pruneUpdateCache(safeName)
        target
    }

    private fun pruneUpdateCache(keepName: String?) {
        updateDir.listFiles()?.forEach { f ->
            if (f.isFile && (keepName == null || (f.name != keepName && f.name != "$keepName.part"))) f.delete()
        }
    }

    fun canRequestPackageInstalls(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun manageUnknownSourcesIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun installApkIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun downloadBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).apply {
            if (url.contains("://api.github.com/", ignoreCase = true)) header("Accept", "application/octet-stream")
        }.build()
        return client.newCall(req).execute().use { res ->
            check(res.isSuccessful) { "HTTP ${res.code}" }
            res.body.bytes()
        }
    }

    companion object {
        private const val TAG = "TvUpdateService"
        private const val GITLAB_REPO = "devadobe11/devuz"
        private const val GITHUB_REPO = "devadobe11-pixel/Devuz"

        fun isTvDevice(context: Context): Boolean {
            val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
            val pm = context.packageManager
            return isTelevisionEnvironment(
                uiMode = uiMode,
                hasLeanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
                hasTouchscreen = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN),
            )
        }
    }
}

internal fun isTelevisionEnvironment(uiMode: Int, hasLeanback: Boolean, hasTouchscreen: Boolean): Boolean =
    uiMode == Configuration.UI_MODE_TYPE_TELEVISION || (hasLeanback && !hasTouchscreen)
