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
import seyir.core.UpdatePackage
import seyir.core.UpdatePackageKind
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
 * Checks GitLab and GitHub Releases for new Devuz releases (at startup, every 30 min while running, or manually),
 * waits until the current OS build package is attached, and downloads/verifies the matching installer or package
 * against its signed/published `SHA256SUMS-*` list in the background on Windows, macOS, and Linux.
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

    /** Release shown in the bottom banner: waits until platform packages are downloaded and verified. */
    val ready: AppRelease?
        get() = available?.takeIf { AppUpdate.packageFor(it) == null || readyVersion == it.version }

    private var dismissedVersion by mutableStateOf<String?>(null)
    @Volatile
    private var readyFile: File? = null
    private var stagingJob: Job? = null
    @Volatile
    private var stagingVersion: String? = null
    @Volatile
    private var fallbackReleases: List<AppRelease> = emptyList()

    /** True when the user dismissed the currently available release banner for this session. */
    var dismissed: Boolean
        get() = available != null && dismissedVersion == available?.version
        set(value) {
            dismissedVersion = if (value) available?.version else null
        }

    internal var apiBaseUrl: String = GITLAB_API_BASE
    internal var githubApiBaseUrl: String? = GITHUB_API_BASE
    internal var checkIntervalMs: Long = CHECK_INTERVAL_MS
    internal var httpClientFactory: () -> OkHttpClient = { Network.client.newBuilder().callTimeout(60, TimeUnit.SECONDS).build() }
    internal var autoStage: Boolean = true
    private val defaultCacheDir: File = File(AppDirs.data, "cache/update")
    internal var updateCacheDir: File = defaultCacheDir
    internal var installerLauncher: ((File) -> Unit)? = null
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

    private data class FeedResult(val release: AppRelease?, val error: String? = null)

    private fun fetchFeed(url: String, accept: String, prerelease: Boolean, t: seyir.app.i18n.UiStrings): FeedResult =
        runCatching {
            val request = Request.Builder().url(url).header("Accept", accept).build()
            client().newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> FeedResult(null)
                    !response.isSuccessful -> FeedResult(null, t.releaseInfoFailed(response.code))
                    else -> FeedResult(AppUpdate.newestRelease(mapper.readTree(response.body.string()), includePrereleases = prerelease))
                }
            }
        }.getOrElse {
            SeyirLog.w(TAG, "Güncelleme denetlenemedi ($url)", it)
            FeedResult(null, t.updateCheckFailed(it.message))
        }

    internal suspend fun checkNow(manual: Boolean): String {
        if (!checkingNow.compareAndSet(false, true)) return I18n.current.upToDate(currentVersion)
        checking = true
        val t = I18n.current
        return try {
            val prerelease = AppUpdate.isPrerelease(currentVersion)
            val project = URLEncoder.encode(REPOSITORY, StandardCharsets.UTF_8)
            val feeds = buildList {
                add(fetchFeed("${apiBaseUrl.trimEnd('/')}/projects/$project/releases?per_page=30", "application/json", prerelease, t))
                githubApiBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }?.let { gh ->
                    add(fetchFeed("$gh/repos/$GITHUB_REPOSITORY/releases?per_page=30", "application/vnd.github+json", prerelease, t))
                }
            }
            val releases = feeds.mapNotNull { it.release }
            val newer = releases.filter { AppUpdate.isNewer(it.version, currentVersion) }
            val newestOrder = Comparator<AppRelease> { a, b ->
                when {
                    AppUpdate.isNewer(a.version, b.version) -> 1
                    AppUpdate.isNewer(b.version, a.version) -> -1
                    else -> 0
                }
            }
            val readyRelease = newer.filter { AppUpdate.hasPlatformAsset(it) }.maxWithOrNull(newestOrder)
            val pendingRelease = newer.maxWithOrNull(newestOrder)
            val message = when {
                readyRelease != null -> {
                    fallbackReleases = newer.filter { AppUpdate.hasPlatformAsset(it) && it.version == readyRelease.version }
                    if (readyVersion != readyRelease.version) clearStaged()
                    available = readyRelease
                    if (manual) dismissedVersion = null
                    val pkg = AppUpdate.packageFor(readyRelease)
                    when {
                        pkg == null -> t.releaseAnnounced(readyRelease.version)
                        readyVersion == readyRelease.version -> t.releaseReady(readyRelease.version)
                        else -> {
                            if (autoCheckEnabled() || manual) startStaging(readyRelease)
                            t.releaseDownloading(readyRelease.version)
                        }
                    }
                }
                pendingRelease != null -> {
                    available = null
                    clearStaged()
                    if (manual) t.releaseBuilding(pendingRelease.version) else t.upToDate(currentVersion)
                }
                releases.isNotEmpty() -> {
                    available = null
                    clearStaged()
                    t.upToDate(currentVersion)
                }
                feeds.any { it.error != null } -> feeds.firstNotNullOf { it.error }
                else -> {
                    available = null
                    t.noReleaseYet
                }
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
                stageWithFallback(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SeyirLog.w(TAG, "Güncelleme arka planda hazırlanamadı: ${e.message}")
            } finally {
                if (stagingVersion == release.version) stagingVersion = null
            }
        }
    }

    private suspend fun stageWithFallback(primary: AppRelease): File {
        val candidates = buildList {
            add(primary)
            fallbackReleases.filterTo(this) { it !== primary && it.version == primary.version }
        }
        var firstError: Exception? = null
        for (candidate in candidates) {
            try {
                val file = stageNow(candidate)
                available = candidate
                return file
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (firstError == null) firstError = e
                if (candidate != candidates.last()) {
                    SeyirLog.w(TAG, "Birincil güncelleme kaynağı başarısız, yedek deneniyor: ${e.message}")
                }
            }
        }
        throw firstError ?: IllegalStateException("No update source")
    }

    /** Downloads (or reuses cached) OS package for [release] and verifies its SHA-256 (+ signature if present). */
    internal suspend fun stageNow(release: AppRelease): File {
        val pkg = AppUpdate.packageFor(release) ?: throw IllegalStateException("No platform update package")
        val safeName = File(pkg.name).name
        check(safeName == pkg.name && !safeName.contains('/') && !safeName.contains('\\')) { "Geçersiz dosya adı: ${pkg.name}" }

        val t = I18n.current
        val sumsEntry = AppUpdate.checksumAssetFor(release, pkg.kind)
            ?: throw VerificationRefused(t.updateAssetMissing("SHA256SUMS"))
        val sums = downloadSmall(sumsEntry.value, MAX_SUMS_BYTES)
        val sigUrl = release.assets[UpdateIntegrity.SIGNATURE_ASSET]?.takeIf { sumsEntry.key == UpdateIntegrity.SUMS_ASSET }
        val signature = sigUrl?.let { downloadSmall(it, MAX_SIGNATURE_BYTES) }

        val dir = cacheDirFor(pkg.kind).apply { mkdirs() }
        val target = File(dir, safeName)
        if (target.isFile && verifyInstaller(target, sums, signature, pkg.name, sumsEntry.key) == UpdateVerification.Ok) {
            pruneOldUpdateFiles(dir, safeName)
            readyFile = target
            readyVersion = release.version
            return target
        }

        val part = File(dir, "$safeName.part")
        client().newBuilder().callTimeout(30, TimeUnit.MINUTES).build().newCall(assetRequest(pkg.url)).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body.byteStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        }
        val verdict = verifyInstaller(part, sums, signature, pkg.name, sumsEntry.key)
        if (verdict != UpdateVerification.Ok) {
            part.delete()
            SeyirLog.w(TAG, "Güncelleme doğrulanamadı: $verdict")
            throw VerificationRefused(refusalMessage(verdict))
        }
        target.delete()
        check(part.renameTo(target)) { "Dosya yeniden adlandırılamadı: $part" }
        pruneOldUpdateFiles(dir, safeName)
        readyFile = target
        readyVersion = release.version
        return target
    }

    private fun cacheDirFor(kind: UpdatePackageKind): File =
        if (kind == UpdatePackageKind.LINUX_FLATPAK && updateCacheDir === defaultCacheDir) {
            // Host Software/Discover needs access to xdg-download rather than sandboxed app-data.
            File(System.getProperty("user.home"), "Downloads/Devuz")
        } else {
            updateCacheDir
        }

    private fun pruneOldUpdateFiles(dir: File, keepName: String) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != keepName && f.name != "$keepName.part") f.delete()
        }
    }

    private fun verifyInstaller(file: File, sums: ByteArray, signature: ByteArray?, name: String, sumsAsset: String): UpdateVerification {
        val actualHash = UpdateIntegrity.sha256Hex(file)
        return if (signature != null) {
            UpdateIntegrity.verify(sums, signature, name, actualHash)
        } else {
            UpdateIntegrity.verifyListedHash(sums, name, actualHash, sumsAsset)
        }
    }

    fun willSelfRestart(release: AppRelease): Boolean = when (AppUpdate.packageFor(release)?.kind) {
        UpdatePackageKind.WINDOWS_INSTALLER -> true
        UpdatePackageKind.LINUX_TARBALL -> writableLinuxAppDir() != null
        else -> false
    }

    /**
     * Installs or opens the verified update package for the current OS (silent relaunch on Windows /
     * writable Linux tarball; native package/DMG/Flatpak handoff on macOS & distro packages).
     */
    fun install(onError: (String) -> Unit) {
        val release = available ?: return
        val pkg = AppUpdate.packageFor(release)
        if (pkg == null) {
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
                val target = readyFile?.takeIf { readyVersion == release.version && it.isFile } ?: stageWithFallback(release)
                val activePkg = AppUpdate.packageFor(available ?: release) ?: pkg
                SeyirLog.i(TAG, "Kurulum doğrulandı, güncelleme başlatılıyor: $target (${activePkg.kind})")
                val customLauncher = installerLauncher
                if (customLauncher != null) {
                    customLauncher(target)
                    onShutdown()
                    exitApp()
                } else if (launchPlatformUpdate(target, activePkg)) {
                    onShutdown()
                    exitApp()
                } else {
                    installing = false
                }
            }.onFailure {
                SeyirLog.w(TAG, "Güncelleme kurulamadı", it)
                installing = false
                onError(if (it is VerificationRefused) it.message.orEmpty() else I18n.current.updateDownloadFailed(it.message))
            }
        }
    }

    private fun launchPlatformUpdate(target: File, pkg: UpdatePackage): Boolean = when (pkg.kind) {
        UpdatePackageKind.WINDOWS_INSTALLER -> {
            launchSilentInstaller(target)
            true
        }
        UpdatePackageKind.MACOS_DMG -> {
            ProcessBuilder("open", target.absolutePath).start()
            false
        }
        UpdatePackageKind.LINUX_FLATPAK -> {
            xdgOpen(target)
            false
        }
        UpdatePackageKind.LINUX_DEB -> launchPrivilegedLinuxPackage(target, listOf("apt-get", "install", "-y", "--reinstall", target.absolutePath))
        UpdatePackageKind.LINUX_RPM -> launchPrivilegedLinuxPackage(
            target,
            if (File("/usr/bin/dnf").isFile) listOf("dnf", "install", "-y", target.absolutePath)
            else listOf("rpm", "-Uvh", target.absolutePath),
        )
        UpdatePackageKind.LINUX_TARBALL -> {
            val installDir = writableLinuxAppDir()
            if (installDir != null) {
                launchLinuxTarballSwap(target, installDir)
                true
            } else {
                xdgOpen(target.parentFile ?: target)
                false
            }
        }
        UpdatePackageKind.ANDROID_APK -> false
    }

    private fun launchPrivilegedLinuxPackage(target: File, installCmd: List<String>): Boolean {
        val pkexec = listOf("/usr/bin/pkexec", "/bin/pkexec").firstOrNull { File(it).canExecute() }
        if (pkexec != null) {
            runCatching {
                ProcessBuilder(listOf(pkexec) + installCmd)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                return false
            }
        }
        xdgOpen(target.parentFile ?: target)
        return false
    }

    private fun xdgOpen(path: File) {
        runCatching {
            ProcessBuilder("xdg-open", path.absolutePath)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        }.getOrElse {
            Desktop.getDesktop().open(path)
        }
    }

    private fun launchLinuxTarballSwap(tarball: File, installDir: File) {
        val pid = ProcessHandle.current().pid()
        val exe = ProcessHandle.current().info().command().orElse(null)
        fun shQuote(v: String) = "'" + v.replace("'", "'\"'\"'") + "'"
        val script = buildString {
            append("while kill -0 $pid 2>/dev/null; do sleep 0.3; done; ")
            append("tar -xzf ${shQuote(tarball.absolutePath)} --strip-components=1 -C ${shQuote(installDir.absolutePath)} ")
            if (!exe.isNullOrBlank()) {
                append("&& nohup ${shQuote(exe)} >/dev/null 2>&1 &")
            }
        }
        ProcessBuilder("/bin/sh", "-c", script)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    private fun writableLinuxAppDir(): File? {
        val cmd = ProcessHandle.current().info().command().orElse(null)?.let(::File) ?: return null
        val binDir = cmd.parentFile ?: return null
        val appDir = if (binDir.name == "bin") binDir.parentFile else return null
        return appDir?.takeIf { java.nio.file.Files.isWritable(it.toPath()) }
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

    private fun assetRequest(url: String): Request =
        Request.Builder().url(url).apply {
            if (url.contains("://api.github.com/", ignoreCase = true)) header("Accept", "application/octet-stream")
        }.build()

    /** Küçük bir sürüm dosyasını (özet listesi, imza) belleğe indirir; [limit]'i aşarsa hata verir. */
    private fun downloadSmall(url: String, limit: Long): ByteArray {
        client().newCall(assetRequest(url)).execute().use { response ->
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
        private const val GITHUB_API_BASE = "https://api.github.com"
        private const val CHECK_INTERVAL_MS = 30L * 60_000L
        private const val MAX_SUMS_BYTES = 64L * 1024
        private const val MAX_SIGNATURE_BYTES = 1024L
        /** Sürümlerin yayımlandığı depo. */
        const val REPOSITORY = "devadobe11/devuz"
        const val GITHUB_REPOSITORY = "devadobe11-pixel/Devuz"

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
