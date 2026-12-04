package seyir.app

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import seyir.core.PluginLoader
import seyir.app.testplugin.SamplePlugin
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginManagerTest {
    private val root: File = Files.createTempDirectory("seyir-manager-test").toFile()
    private val userDir = File(root, "plugins").apply { mkdirs() }
    private val shadowDir = File(root, "shadow")
    private val sources = PluginSources(File(root, "sources.json"))
    private val manager = PluginManager(
        PluginLoader(), sources, { userDir }, shadowDir, retireDelayMs = 0, offers = PluginOffers(File(root, "offers.json")),
    )

    @AfterTest
    fun cleanup() {
        manager.plugins.forEach { runCatching { manager.uninstall(it) } }
        root.deleteRecursively()
    }

    // ---- saf işlevler ----

    @Test
    fun `repositoryUrls github adresini ham adreslere cevirir`() {
        val raw = "https://raw.githubusercontent.com/sahip/depo"
        val expected = listOf("$raw/builds/repo.json", "$raw/master/repo.json", "$raw/main/repo.json", "$raw/builds/plugins.json")
        assertEquals(expected, PluginManager.repositoryUrls("https://github.com/sahip/depo"))
        assertEquals(expected, PluginManager.repositoryUrls("  https://github.com/sahip/depo/  "))
        assertEquals(expected, PluginManager.repositoryUrls("https://www.github.com/sahip/depo.git"))
        assertEquals(expected, PluginManager.repositoryUrls("https://github.com/sahip/depo/tree/main/alt"))
    }

    @Test
    fun `repositoryUrls http github adresini https ham adrese yukseltir`() {
        assertTrue(PluginManager.repositoryUrls("http://github.com/sahip/depo").all { it.startsWith("https://raw.githubusercontent.com/") })
    }

    @Test
    fun `repositoryUrls ote adresleri oldugu gibi birakir`() {
        assertEquals(listOf("https://example.com/plugins.json"), PluginManager.repositoryUrls("https://example.com/plugins.json/"))
        assertEquals(listOf("C:\\depo\\plugins.json"), PluginManager.repositoryUrls("C:\\depo\\plugins.json"))
        val rawCodefloe = "https://codefloe.com/eclipsia/cloudstream/raw/branch/main/repo.json"
        assertEquals(listOf(rawCodefloe), PluginManager.repositoryUrls(rawCodefloe))
    }

    @Test
    fun `repositoryUrls codefloe ve codeberg adreslerini ham adreslere cevirir`() {
        val raw = "https://codefloe.com/eclipsia/cloudstream/raw/branch"
        assertEquals(
            listOf("$raw/builds/repo.json", "$raw/main/repo.json", "$raw/master/repo.json", "$raw/builds/plugins.json"),
            PluginManager.repositoryUrls("https://codefloe.com/eclipsia/cloudstream"),
        )
        val cb = "https://codeberg.org/sahip/depo/raw/branch"
        assertEquals(
            listOf("$cb/builds/repo.json", "$cb/main/repo.json", "$cb/master/repo.json", "$cb/builds/plugins.json"),
            PluginManager.repositoryUrls("http://codeberg.org/sahip/depo/"),
        )
    }

    @Test
    fun `checksumMatches ozet yoksa gecer varsa karsilastirir`() {
        val digest = "a".repeat(64)
        assertTrue(PluginManager.checksumMatches(null, digest))
        assertTrue(PluginManager.checksumMatches(digest, digest))
        assertTrue(PluginManager.checksumMatches(digest.uppercase(), digest))
        assertFalse(PluginManager.checksumMatches("b".repeat(64), digest))
        // Geçerli bir sha256 olmayan değer, özet vermemek sayılmaz
        assertFalse(PluginManager.checksumMatches("kisa", digest))
        assertFalse(PluginManager.checksumMatches("", digest))
    }

    @Test
    fun `erisim anahtari yalniz https github adreslerine eklenir`() {
        val ok = PluginManager.authHeadersFor("https://raw.githubusercontent.com/a/b/builds/repo.json", " gizli ")
        assertEquals(mapOf("Authorization" to "token gizli"), ok)
        assertTrue(PluginManager.authHeadersFor("https://example.com/repo.json", "gizli").isEmpty())
        assertTrue(PluginManager.authHeadersFor("https://github.com.example.com/x", "gizli").isEmpty())
        assertTrue(PluginManager.authHeadersFor("http://github.com/x", "gizli").isEmpty())
        assertTrue(PluginManager.authHeadersFor("https://github.com/x", null).isEmpty())
        assertTrue(PluginManager.authHeadersFor("https://github.com/x", "  ").isEmpty())
    }

    // ---- kurulum ----

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** Test eklentisinin sınıfını ve manifestini içeren bir jar yazar. */
    private fun pluginJar(name: String, version: Int, withClass: Boolean = true): File {
        val file = File(root, "$name-$version-${System.nanoTime()}.jar")
        ZipOutputStream(file.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("manifest.json"))
            out.write("""{"name":"$name","version":$version,"pluginClassName":"${SamplePlugin::class.java.name}"}""".toByteArray())
            out.closeEntry()
            if (withClass) {
                val path = SamplePlugin::class.java.name.replace('.', '/') + ".class"
                out.putNextEntry(ZipEntry(path))
                out.write(SamplePlugin::class.java.classLoader.getResourceAsStream(path)!!.readBytes())
                out.closeEntry()
            }
        }
        return file
    }

    private fun entry(jar: File, name: String, version: Int, sha: String? = sha256(jar)) =
        RepositoryPlugin(url = jar.path, internalName = name, version = version, sha256 = sha)

    @Test
    fun `sha256 uyusmazsa kurulum reddedilir`() {
        val jar = pluginJar("Demo", 1)
        val error = assertFailsWith<IllegalStateException> {
            runBlocking { manager.install(entry(jar, "Demo", 1, sha = "0".repeat(64)), "https://example.com/plugins.json") }
        }
        assertTrue(error.message!!.contains("sha256"))
        assertTrue(manager.plugins.isEmpty())
        assertTrue(userDir.listFiles().isNullOrEmpty())
        assertNull(sources.get("Demo"))
    }

    @Test
    fun `sha256 yoksa ve varsa dogruysa kurulur ve kaynak kaydedilir`() {
        val repo = "https://example.com/plugins.json"
        runBlocking { manager.install(entry(pluginJar("Demo", 1), "Demo", 1, sha = null), repo) }
        assertEquals(1, manager.installedVersion("Demo"))
        runBlocking { manager.install(entry(pluginJar("Other", 1), "Other", 1), repo) }
        assertEquals(1, manager.installedVersion("Other"))
        assertEquals(repo, sources.get("Demo"))
    }

    @Test
    fun `gecersiz jar kurulmaz ve eski surum yerinde kalir`() {
        runBlocking { manager.install(entry(pluginJar("Demo", 1), "Demo", 1)) }
        val installedBytes = File(userDir, "Demo.jar").readBytes()
        val broken = pluginJar("Demo", 2, withClass = false)
        assertFailsWith<IllegalArgumentException> { runBlocking { manager.install(entry(broken, "Demo", 2)) } }
        assertEquals(1, manager.installedVersion("Demo"))
        assertTrue(installedBytes.contentEquals(File(userDir, "Demo.jar").readBytes()))
    }

    @Test
    fun `yeni surum eskinin yerine gecer ve kopya jar birikmez`() {
        runBlocking { manager.install(entry(pluginJar("Demo", 1), "Demo", 1)) }
        runBlocking { manager.install(entry(pluginJar("Demo", 2), "Demo", 2)) }
        assertEquals(1, manager.plugins.size)
        assertEquals(2, manager.installedVersion("Demo"))
        assertEquals(1, shadowDir.listFiles().orEmpty().size)
        manager.uninstall(manager.plugins.single())
        assertTrue(manager.plugins.isEmpty())
        assertEquals(0, shadowDir.listFiles().orEmpty().size)
        assertNull(sources.get("Demo"))
    }

    @Test
    fun `toplu kurulum basarisizlari nedeniyle bildirir`() {
        val good = entry(pluginJar("Good", 1), "Good", 1)
        val bad = entry(pluginJar("Bad", 1), "Bad", 1, sha = "1".repeat(64))
        val report = runBlocking { manager.installSelected(listOf(good, bad), "https://example.com/plugins.json") }
        assertEquals(listOf("Good"), report.installed)
        assertTrue(report.failures.getValue("Bad").contains("sha256"))
        assertEquals(1, manager.plugins.size)
    }

    // ---- kaynak sabitleme ----

    private fun writeRepo(dirName: String, name: String, version: Int, jar: File): String {
        val dir = File(root, dirName).apply { mkdirs() }
        jar.copyTo(File(dir, "$name.jar"), overwrite = true)
        File(dir, "plugins.json").writeText(
            """[{"url":"$name.jar","internalName":"$name","version":$version,"sha256":"${sha256(jar)}"}]"""
        )
        return File(dir, "plugins.json").path
    }

    @Test
    fun `guncelleme yalniz eklentinin kendi deposundan yapilir`() {
        val repoA = writeRepo("a", "Demo", 1, pluginJar("Demo", 1))
        val repoB = writeRepo("b", "Demo", 5, pluginJar("Demo", 5))
        runBlocking { manager.installAll(manager.fetchRepository(repoA)) }
        assertEquals(repoA, sources.get("Demo"))
        // B daha yeni sürümü listeler ama eklentinin kaynağı A; güncelleme olmaz
        assertEquals(emptyList(), runBlocking { manager.updateFrom(listOf(repoA, repoB)) })
        assertEquals(1, manager.installedVersion("Demo"))
        // A yeni sürüm yayımlayınca güncellenir
        writeRepo("a", "Demo", 2, pluginJar("Demo", 2))
        assertEquals(listOf("Demo"), runBlocking { manager.updateFrom(listOf(repoB, repoA)) })
        assertEquals(2, manager.installedVersion("Demo"))
    }

    @Test
    fun `kaynak deposundan cikarilan eklenti isaretlenir`() {
        val repoA = writeRepo("a", "Demo", 1, pluginJar("Demo", 1))
        val repoB = writeRepo("b", "Other", 1, pluginJar("Other", 1))
        runBlocking { manager.installAll(manager.fetchRepository(repoA)) }
        manager.installFile(pluginJar("Local", 1))
        assertEquals(emptySet(), runBlocking { manager.delistedFrom(manager.fetchRepositories(listOf(repoA))) })
        // A artık Demo'yu listelemiyor; dosyadan kurulan ve kaynağı okunmayan depolar sayılmaz
        File(root, "a/plugins.json").writeText("[]")
        assertEquals(setOf("Demo"), runBlocking { manager.delistedFrom(manager.fetchRepositories(listOf(repoA, repoB))) })
        assertEquals(emptySet(), runBlocking { manager.delistedFrom(manager.fetchRepositories(listOf(repoB))) })
    }

    @Test
    fun `dosyadan kurulan eklenti kendiliginden guncellenmez`() {
        manager.installFile(pluginJar("Demo", 1))
        val repo = writeRepo("a", "Demo", 9, pluginJar("Demo", 9))
        assertEquals(PluginSources.LOCAL, sources.get("Demo"))
        assertEquals(emptyList(), runBlocking { manager.updateFrom(listOf(repo)) })
        assertEquals(1, manager.installedVersion("Demo"))
    }

    @Test
    fun `kaynagi bilinmeyen eklenti tek depo listeliyorsa o depoya baglanir`() {
        manager.installFile(pluginJar("Demo", 1))
        sources.remove("Demo")
        val repoA = writeRepo("a", "Demo", 3, pluginJar("Demo", 3))
        assertEquals(listOf("Demo"), runBlocking { manager.updateFrom(listOf(repoA)) })
        assertEquals(repoA, sources.get("Demo"))
    }

    @Test
    fun `kaynagi bilinmeyen eklenti birden fazla depoda varsa guncellenmez`() {
        manager.installFile(pluginJar("Demo", 1))
        sources.remove("Demo")
        val repoA = writeRepo("a", "Demo", 3, pluginJar("Demo", 3))
        val repoB = writeRepo("b", "Demo", 4, pluginJar("Demo", 4))
        assertEquals(emptyList(), runBlocking { manager.updateFrom(listOf(repoA, repoB)) })
        assertEquals(1, manager.installedVersion("Demo"))
    }

    @Test
    fun `guvensiz depo adresi okunmaz`() {
        assertFailsWith<InsecureUrlException> { runBlocking { manager.fetchRepository("http://example.com/plugins.json") } }
    }

    @Test
    fun `fetchRepository retries with client User-Agent when host returns 403 to browser UA`() {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/plugins.json") { exchange ->
            val ua = exchange.requestHeaders.getFirst("User-Agent").orEmpty()
            val (code, body) = if (ua.startsWith("okhttp/")) {
                200 to """[{"url":"Demo.jar","internalName":"Demo","version":1}]""".toByteArray()
            } else {
                403 to "Browser update required".toByteArray()
            }
            exchange.sendResponseHeaders(code, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val repo = runBlocking { manager.fetchRepository("http://localhost:${server.address.port}/plugins.json") }
            assertEquals(listOf("Demo"), repo.plugins.map { it.internalName })
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `normalizeRepositoryInput handles shortcodes, custom scheme, scheme-less urls, and local paths`() {
        assertEquals("3737", PluginManager.normalizeRepositoryInput("3737"))
        assertEquals("megarepo", PluginManager.normalizeRepositoryInput("  cloudstreamrepo://megarepo  "))
        assertEquals("https://github.com/user/repo", PluginManager.normalizeRepositoryInput("github.com/user/repo"))
        assertEquals("https://cutt.ly/cspr", PluginManager.normalizeRepositoryInput("cutt.ly/cspr"))
        assertEquals("https://raw.githubusercontent.com/a/b/repo.json", PluginManager.normalizeRepositoryInput("cloudstreamrepo://https://raw.githubusercontent.com/a/b/repo.json"))
        assertEquals("C:\\depo\\plugins.json", PluginManager.normalizeRepositoryInput("C:\\depo\\plugins.json"))
        assertEquals("/tmp/plugins.json", PluginManager.normalizeRepositoryInput("/tmp/plugins.json"))
    }

    @Test
    fun `resolveRepositoryInput expands shortcodes and rejects missing codes`() {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/3737") { exchange ->
            exchange.responseHeaders.add("Location", "http://localhost:${server.address.port}/target/repo.json")
            exchange.sendResponseHeaders(301, -1)
            exchange.close()
        }
        server.createContext("/target/repo.json") { exchange ->
            val body = """{"name":"Mega","pluginLists":[]}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/missing") { exchange ->
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.createContext("/root") { exchange ->
            exchange.responseHeaders.add("Location", "http://localhost:${server.address.port}/404")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            manager.shortcodeBaseUrl = "http://localhost:${server.address.port}"
            val resolved = runBlocking { manager.resolveRepositoryInput("3737") }
            assertEquals("http://localhost:${server.address.port}/target/repo.json", resolved)
            assertFailsWith<IllegalArgumentException> { runBlocking { manager.resolveRepositoryInput("missing") } }
            assertFailsWith<IllegalArgumentException> { runBlocking { manager.resolveRepositoryInput("root") } }
        } finally {
            server.stop(0)
        }
    }
}
