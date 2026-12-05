package seyir.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import seyir.app.i18n.I18n
import seyir.core.AppDirs
import seyir.core.AppRelease
import seyir.core.AppUpdate
import seyir.core.SeyirLog
import seyir.core.UpdateIntegrity
import seyir.core.UpdateVerification
import seyir.core.net.Network
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Checks GitLab Releases for new Devuz releases (at startup, every 30 min while running, or manually),
 * waits until the current OS build package is attached, and on Windows downloads and verifies the `.exe`/`.msi`
 * against `SHA256SUMS-windows.txt` (plus `.sig` when present) before launching it.
 */
class UpdateService internal constructor(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val autoCheckEnabled: () -> Boolean,
    private val onShutdown: () -> Unit,
    val currentVersion: String = readEmbeddedVersion(),
) {
    constructor(controller: AppController) : this(
        controller.scope,
        { controller.settings.checkAppUpdates },
        controller::shutdown,
    )
    var available by mutableStateOf<AppRelease?>(null)
        private set
    var readyVersion by mutableStateOf<String?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var installing by mutableStateOf(false)
        private set

    /** Release shown in the bottom banner: waits until Windows installers are downloaded and verified. */
    val ready: AppRelease?
        get() = available?.takeIf { AppUpdate.installerFor(it) == null || readyVersion == it.version }

    private var dismissedVersion by mutableStateOf<String?>(null)
    @Volatile
    private var readyFile: File? = null
    private var stagingJob: Job? = null
    @Volatile
    private var stagingVersion: String? = null

    /** True when the user dismissed the currently available release banner for this session. */
    var dismissed: Boolean
        get() = available != null && dismissedVersion == available?.version
        set(value) {
            dismissedVersion = if (value) available?.version else null
        }

    internal var apiBaseUrl: String = GITLAB_API_BASE
    internal var checkIntervalMs: Long = CHECK_INTERVAL_MS
    internal var httpClientFactory: () -> OkHttpClient = { Network.client.newBuilder().callTimeout(60, TimeUnit.SECONDS).build() }
    internal var autoStage: Boolean = true
    internal var updateCacheDir: File = File(AppDirs.data, "cache/update")
    internal var installerLauncher: (File) -> Unit = ::launchSilentInstaller
    internal var exitApp: () -> Unit = { exitProcess(0) }

    private val mapper = jacksonObjectMapper()
    private val checkingNow = AtomicBoolean(false)
    private val pollingStarted = AtomicBoolean(false)

    private fun client() = httpClientFactory()

    /** Doğrulama başarısız: ileti kullanıcıya olduğu gibi gösterilir ("indirilemedi" ön eki eklenmez). */
    private class VerificationRefused(message: String) : IOException(message)

    /** Starts initial and periodic background update checks once cleanly. */
    fun startPolling() {
        if (!pollingStarted.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            if (autoCheckEnabled()) checkNow(manual = false)
            while (isActive) {
                delay(checkIntervalMs)
                if (autoCheckEnabled()) checkNow(manual = false)
            }
        }
    }

    /** Manually triggers a release check and returns a short status message to [onResult]. */
    fun check(onResult: (String) -> Unit = {}) {
        if (checkingNow.get()) return
        scope.launch(Dispatchers.IO) {
            val message = checkNow(manual = true)
            onResult(message)
        }
    }

    internal suspend fun checkNow(manual: Boolean): String {
        if (!checkingNow.compareAndSet(false, true)) return I18n.current.upToDate(currentVersion)
        checking = true
        val t = I18n.current
        return try {
            val message = runCatching {
                val prerelease = AppUpdate.isPrerelease(currentVersion)
                val project = URLEncoder.encode(REPOSITORY, StandardCharsets.UTF_8)
                val request = Request.Builder()
                    .url("${apiBaseUrl.trimEnd('/')}/projects/$project/releases?per_page=30")
                    .header("Accept", "application/json")
                    .build()
                client().newCall(request).execute().use { response ->
                    when {
                        response.code == 404 -> {
                            available = null
                            t.noReleaseYet
                        }
                        !response.isSuccessful -> t.releaseInfoFailed(response.code)
                        else -> {
                            val json = mapper.readTree(response.body.string())
                            val release = AppUpdate.newestRelease(json, includePrereleases = prerelease)
                            when {
                                release == null && json.isArray && json.isEmpty -> {
                                    available = null
                                    t.noReleaseYet
                                }
                                release == null || !AppUpdate.isNewer(release.version, currentVersion) -> {
                                    available = null
                                    clearStaged()
                                    t.upToDate(currentVersion)
                                }
                                !AppUpdate.hasPlatformAsset(release) -> {
                                    // Avoid notifying users while CI is still compiling and uploading packages
                                    available = null
                                    clearStaged()
                                    if (manual) t.releaseBuilding(release.version) else t.upToDate(currentVersion)
                                }
                                else -> {
                                    if (readyVersion != release.version) clearStaged()
                                    available = release
                                    if (manual) dismissedVersion = null
                                    val installer = AppUpdate.installerFor(release)
                                    when {
                                        installer == null -> t.releaseAnnounced(release.version)
                                        readyVersion == release.version -> t.releaseReady(release.version)
                                        else -> {
                                            if (autoCheckEnabled() || manual) startStaging(release)
                                            t.releaseDownloading(release.version)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }.getOrElse {
                SeyirLog.w(TAG, "Güncelleme denetlenemedi", it)
                t.updateCheckFailed(it.message)
            }
            SeyirLog.i(TAG, message)
            message
        } finally {
            checking = false
            checkingNow.set(false)
        }
    }

    @Synchronized
    private fun clearStaged() {
        stagingJob?.cancel()
        stagingJob = null
        stagingVersion = null
        readyFile = null
        readyVersion = null
    }

    @Synchronized
    private fun startStaging(release: AppRelease) {
        if (!autoStage || (readyVersion == release.version && readyFile?.isFile == true)) return
        if (stagingVersion == release.version && stagingJob?.isActive == true) return
        stagingJob?.cancel()
        stagingVersion = release.version
        stagingJob = scope.launch(Dispatchers.IO) {
            try {
                stageNow(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SeyirLog.w(TAG, "Güncelleme arka planda hazırlanamadı: ${e.message}")
            } finally {
                if (stagingVersion == release.version) stagingVersion = null
            }
        }
    }

    /** Downloads (or reuses cached) Windows installer for [release] and verifies its SHA-256 (+ signature if present). */
    internal suspend fun stageNow(release: AppRelease): File {
        val installer = AppUpdate.installerFor(release) ?: throw IllegalStateException("No Windows installer")
        val safeName = File(installer.key).name
        check(safeName == installer.key && !safeName.contains('/') && !safeName.contains('\\')) { "Geçersiz dosya adı: ${installer.key}" }

        val t = I18n.current
        val sumsEntry = AppUpdate.checksumAssetFor(release)
            ?: throw VerificationRefused(t.updateAssetMissing("SHA256SUMS-windows.txt"))
        val sums = downloadSmall(sumsEntry.value, MAX_SUMS_BYTES)
        val sigUrl = release.assets[UpdateIntegrity.SIGNATURE_ASSET]?.takeIf { sumsEntry.key == UpdateIntegrity.SUMS_ASSET }
        val signature = sigUrl?.let { downloadSmall(it, MAX_SIGNATURE_BYTES) }

        val dir = updateCacheDir.apply { mkdirs() }
        val target = File(dir, safeName)
        if (target.isFile && verifyInstaller(target, sums, signature, installer.key, sumsEntry.key) == UpdateVerification.Ok) {
            readyFile = target
            readyVersion = release.version
            return target
        }

        val part = File(dir, "$safeName.part")
        val request = Request.Builder().url(installer.value).build()
        client().newBuilder().callTimeout(30, TimeUnit.MINUTES).build().newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        }
        val verdict = verifyInstaller(part, sums, signature, installer.key, sumsEntry.key)
        if (verdict != UpdateVerification.Ok) {
            part.delete()
            SeyirLog.w(TAG, "Güncelleme doğrulanamadı: $verdict")
            throw VerificationRefused(refusalMessage(verdict))
        }
        target.delete()
        check(part.renameTo(target)) { "Dosya yeniden adlandırılamadı: $part" }
        readyFile = target
        readyVersion = release.version
        return target
    }

    private fun verifyInstaller(file: File, sums: ByteArray, signature: ByteArray?, name: String, sumsAsset: String): UpdateVerification {
        val actualHash = UpdateIntegrity.sha256Hex(file)
        return if (signature != null) {
            UpdateIntegrity.verify(sums, signature, name, actualHash)
        } else {
            UpdateIntegrity.verifyListedHash(sums, name, actualHash, sumsAsset)
        }
    }

    /**
     * Launches the verified Windows installer silently after Devuz exits and restarts Devuz afterward;
     * on macOS/Linux opens the release page instead.
     */
    fun install(onError: (String) -> Unit) {
        val release = available ?: return
        val installer = AppUpdate.installerFor(release)
        if (installer == null) {
            if (UrlPolicy.isSecureRemote(release.pageUrl)) {
                runCatching { Desktop.getDesktop().browse(URI(release.pageUrl)) }
                    .onFailure { onError(I18n.current.browserNotFound) }
            }
            return
        }
        if (installing) return
        installing = true
        scope.launch(Dispatchers.IO) {
            runCatching {
                val target = readyFile?.takeIf { readyVersion == release.version && it.isFile } ?: stageNow(release)
                SeyirLog.i(TAG, "Kurulum doğrulandı, sessiz güncelleme başlatılıyor: $target")
                installerLauncher(target)
                onShutdown()
                exitApp()
            }.onFailure {
                SeyirLog.w(TAG, "Güncelleme kurulamadı", it)
                installing = false
                onError(if (it is VerificationRefused) it.message.orEmpty() else I18n.current.updateDownloadFailed(it.message))
            }
        }
    }

    private fun launchSilentInstaller(target: File) {
        val pid = ProcessHandle.current().pid()
        val script = buildApplyScript(pid, target, currentAppExecutable())
        val encoded = Base64.getEncoder().encodeToString(script.toByteArray(Charsets.UTF_16LE))
        ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    /** [UpdateVerification] sonucunu kullanıcıya gösterilecek metne çevirir. */
    private fun refusalMessage(verdict: UpdateVerification): String {
        val t = I18n.current
        return when (verdict) {
            UpdateVerification.Ok -> ""
            is UpdateVerification.MissingAsset -> t.updateAssetMissing(verdict.name)
            UpdateVerification.BadSignature -> t.updateSignatureInvalid
            is UpdateVerification.NotListed -> t.updateNotListed(verdict.name)
            is UpdateVerification.HashMismatch -> t.updateHashMismatch(verdict.name)
        }
    }

    /** Küçük bir sürüm dosyasını (özet listesi, imza) belleğe indirir; [limit]'i aşarsa hata verir. */
    private fun downloadSmall(url: String, limit: Long): ByteArray {
        val request = Request.Builder().url(url).build()
        client().newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body
            check(body.contentLength() <= limit) { "Dosya beklenenden büyük" }
            val data = body.byteStream().readNBytes((limit + 1).toInt())
            check(data.size <= limit) { "Dosya beklenenden büyük" }
            return data
        }
    }

    companion object {
        private const val TAG = "UpdateService"
        private const val GITLAB_API_BASE = "https://gitlab.com/api/v4"
        private const val CHECK_INTERVAL_MS = 30L * 60_000L
        private const val MAX_SUMS_BYTES = 64L * 1024
        private const val MAX_SIGNATURE_BYTES = 1024L
        /** Sürümlerin yayımlandığı depo. */
        const val REPOSITORY = "devadobe11/devuz"

        private fun readEmbeddedVersion(): String =
            UpdateService::class.java.getResourceAsStream("/seyir/version.txt")
                ?.use { it.readBytes().decodeToString().trim() } ?: "0.0.0"

        internal fun currentAppExecutable(): File? =
            ProcessHandle.current().info().command().orElse(null)
                ?.let(::File)
                ?.takeIf { it.isFile && it.name.equals("Devuz.exe", ignoreCase = true) }

        /** PowerShell command run hidden after exit: wait for parent + launcher stub, install silently, relaunch app. */
        internal fun buildApplyScript(pid: Long, installer: File, relaunchExe: File?): String {
            fun psQuote(value: String) = "'" + value.replace("'", "''") + "'"
            val inst = psQuote(installer.absolutePath)
            val startInstall = if (installer.extension.equals("msi", ignoreCase = true)) {
                "Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', $inst, '/qn', '/norestart') -Wait -PassThru"
            } else {
                "Start-Process -FilePath $inst -ArgumentList @('/qn', '/norestart') -Wait -PassThru"
            }
            val exeQuoted = relaunchExe?.let { psQuote(it.absolutePath) }
            return buildString {
                append("\$p = Get-Process -Id $pid -ErrorAction SilentlyContinue; ")
                append("if (\$p) { \$p.WaitForExit(15000) | Out-Null }; ")
                if (exeQuoted != null) {
                    append("\$n = 0; while (\$n -lt 30 -and (Get-Process -ErrorAction SilentlyContinue | Where-Object { \$_.Path -eq $exeQuoted })) { Start-Sleep -Milliseconds 400; \$n++ }; ")
                }
                append("Start-Sleep -Milliseconds 400; ")
                append("\$r = $startInstall; ")
                if (exeQuoted != null) {
                    append("if (\$r.ExitCode -eq 0 -and (Test-Path -LiteralPath $exeQuoted)) { Start-Process -FilePath $exeQuoted }")
                }
            }
        }
    }
}
