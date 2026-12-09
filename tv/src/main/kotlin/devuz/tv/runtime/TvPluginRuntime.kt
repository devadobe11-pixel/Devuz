package devuz.tv.runtime

import android.content.Context
import android.util.Log
import com.fasterxml.jackson.module.kotlin.convertValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.insecureApp
import com.lagradost.cloudstream3.network.CloudflareKiller
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.extractorApis
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import seyir.core.net.FragmentingSocketFactory
import seyir.core.net.JsonDohDns
import seyir.core.net.SplitFallbackInterceptor
import seyir.shared.PluginRepository
import seyir.shared.RepositoryPlugin
import seyir.shared.RepositorySpecs
import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class LoadedTvPlugin(
    val manifest: BasePlugin.Manifest,
    val file: File,
    val instance: BasePlugin,
    val apis: List<MainAPI>,
)

class TvPluginRuntime(private val context: Context) {
    private val mapper = jacksonObjectMapper()
    private val pluginsDir = File(context.filesDir, "plugins").apply { mkdirs() }
    private val loaded = mutableListOf<LoadedTvPlugin>()

    @Volatile
    var dohEnabled: Boolean = true

    @Volatile
    var fragmentTlsEnabled: Boolean = true

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(16, 3, TimeUnit.MINUTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .dns(JsonDohDns(enabled = { dohEnabled }))
        .socketFactory(FragmentingSocketFactory(enabled = { fragmentTlsEnabled }))
        .addInterceptor(SplitFallbackInterceptor(enabled = { fragmentTlsEnabled }))
        .addInterceptor(CloudflareKiller.global)
        .build()

    // Faster connect/read timeouts for ExoPlayer streaming so stalled sources fail over quickly.
    val streamHttp: OkHttpClient = okHttp.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    init {
        CloudStreamApp.context = context.applicationContext
        app.baseClient = okHttp
        insecureApp.baseClient = okHttp
    }

    val plugins: List<LoadedTvPlugin> get() = synchronized(loaded) { loaded.toList() }

    val apis: List<MainAPI>
        get() = synchronized(loaded) { loaded.flatMap { it.apis }.distinctBy { it.name } }

    fun loadAllInstalled(): List<LoadedTvPlugin> {
        val files = pluginsDir.listFiles { f -> f.isFile && (f.extension == "cs3" || f.extension == "jar") }
            .orEmpty()
            .sortedBy { it.name }
        val result = files.mapNotNull { file ->
            runCatching { loadFile(file) }
                .onFailure { Log.w(TAG, "Failed loading plugin ${file.name}", it) }
                .getOrNull()
        }
        APIHolder.initAll()
        return result
    }

    private fun loadFile(file: File): LoadedTvPlugin {
        val manifest = readManifest(file)
        val className = manifest.pluginClassName
            ?: error("Missing pluginClassName in manifest.json")
        require(hasClassesDex(file)) { "${manifest.name ?: file.name} has no classes.dex" }

        // Android 14+ forbids loading writable dex files; mark read-only first
        file.setWritable(false)
        val classLoader = DexClassLoader(file.absolutePath, null, null, context.classLoader)
        val instance = classLoader.loadClass(className).getDeclaredConstructor().newInstance() as BasePlugin
        val identity = file.absolutePath
        instance.filename = identity
        if (instance is Plugin) instance.load(context) else instance.load()

        val apis = APIHolder.apis.filter { it.sourcePlugin == identity }
        val plugin = LoadedTvPlugin(manifest, file, instance, apis)
        synchronized(loaded) {
            loaded.removeAll { it.file.absolutePath == identity }
            loaded += plugin
        }
        return plugin
    }

    fun uninstall(plugin: LoadedTvPlugin) {
        runCatching { plugin.instance.beforeUnload() }
        val identity = plugin.file.absolutePath
        plugin.apis.forEach { APIHolder.removePluginMapping(it) }
        APIHolder.allProviders.removeAll { it.sourcePlugin == identity }
        extractorApis.removeAll { it.sourcePlugin == identity }
        synchronized(loaded) { loaded.remove(plugin) }
        plugin.file.setWritable(true)
        plugin.file.delete()
    }

    suspend fun resolveRepositoryInput(rawInput: String): String = withContext(Dispatchers.IO) {
        val normalized = RepositorySpecs.normalizeRepositoryInput(rawInput)
        require(normalized.isNotEmpty()) { "Enter a shortcode or repository URL." }
        val shortHost = URI(RepositorySpecs.SHORTCODE_BASE_URL).host
        val normalizedHost = runCatching { URI(normalized).host }.getOrNull()
        val target = when {
            RepositorySpecs.isShortcode(normalized) -> "${RepositorySpecs.SHORTCODE_BASE_URL}/$normalized"
            normalizedHost != null && normalizedHost.equals(shortHost, ignoreCase = true) -> normalized
            else -> return@withContext normalized
        }
        var current = target
        val noRedirectClient = okHttp.newBuilder().followRedirects(false).followSslRedirects(false).build()
        repeat(6) {
            val req = Request.Builder().url(current).build()
            noRedirectClient.newCall(req).execute().use { res ->
                val loc = res.header("Location")
                if (res.code !in REDIRECT_CODES || loc.isNullOrBlank()) {
                    if (current != target && res.isSuccessful) return@withContext current
                    error("Shortcode '$normalized' was not found.")
                }
                val next = URI(current).resolve(loc).toString()
                if (next.startsWith("${RepositorySpecs.SHORTCODE_BASE_URL}/404", ignoreCase = true)) {
                    error("Shortcode '$normalized' was not found.")
                }
                if (URI(next).host != shortHost) return@withContext next
                current = next
            }
        }
        error("Too many redirects resolving '$normalized'.")
    }

    suspend fun fetchRepository(repoUrl: String): PluginRepository = withContext(Dispatchers.IO) {
        val resolved = resolveRepositoryInput(repoUrl)
        val candidates = RepositorySpecs.repositoryUrls(resolved)
        val (matchedUrl, text) = candidates.firstNotNullOfOrNull { candidate ->
            runCatching { getText(candidate) }.getOrNull()?.let { candidate to it }
        } ?: error("Could not read repository: ${candidates.first()}")

        val root = mapper.readTree(text)
        val lists = when {
            root.isArray -> listOf(matchedUrl to root)
            root.has("pluginLists") -> root.path("pluginLists").map { node ->
                val listUrl = URI(matchedUrl).resolve(node.asText()).toString()
                val listText = getText(listUrl) ?: error("Could not read plugin list: $listUrl")
                listUrl to mapper.readTree(listText)
            }
            else -> error("Not a valid CloudStream repository (missing pluginLists).")
        }
        val items = lists.flatMap { (listUrl, node) ->
            mapper.convertValue<List<RepositoryPlugin>>(node).map {
                it.copy(url = URI(listUrl).resolve(it.url).toString())
            }
        }.distinctBy { it.internalName }
        PluginRepository(
            url = resolved,
            name = root.path("name").asText("").ifBlank { runCatching { URI(matchedUrl).host }.getOrNull() ?: resolved },
            description = root.path("description").asText("").ifBlank { null },
            plugins = items,
        )
    }

    suspend fun installOrUpdate(entry: RepositoryPlugin): LoadedTvPlugin = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "dl-${System.currentTimeMillis()}.cs3")
        try {
            val req = Request.Builder().url(entry.url).build()
            val digest = MessageDigest.getInstance("SHA-256")
            okHttp.newCall(req).execute().use { res ->
                check(res.isSuccessful) { "Download failed (HTTP ${res.code})" }
                res.body.byteStream().use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                        }
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            require(RepositorySpecs.checksumMatches(entry.sha256, sha)) {
                "SHA-256 mismatch for ${entry.name ?: entry.internalName}"
            }
            val manifest = readManifest(tmp)
            require(hasClassesDex(tmp)) { "${manifest.name ?: entry.internalName} cannot run on Android (missing classes.dex)" }

            val target = File(pluginsDir, "${RepositorySpecs.safeFileName(entry.internalName)}.cs3")
            plugins.firstOrNull { it.file.absolutePath == target.absolutePath }?.let(::uninstall)
            target.setWritable(true)
            tmp.copyTo(target, overwrite = true)
            val loadedPlugin = loadFile(target)
            APIHolder.initAll()
            loadedPlugin
        } finally {
            tmp.delete()
        }
    }

    private fun getText(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme !in setOf("http", "https")) return null
        val req = Request.Builder().url(url).build()
        return okHttp.newCall(req).execute().use { res ->
            if (res.isSuccessful) res.body.string() else null
        }
    }

    private fun readManifest(file: File): BasePlugin.Manifest =
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("manifest.json") ?: error("Missing manifest.json in ${file.name}")
            zip.getInputStream(entry).use { mapper.readValue(it) }
        }

    private fun hasClassesDex(file: File): Boolean =
        runCatching { ZipFile(file).use { it.getEntry("classes.dex") != null } }.getOrDefault(false)

    companion object {
        private const val TAG = "TvPluginRuntime"
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
