package seyir.core

import android.app.ActivityManager
import android.content.Context
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.WebView
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainActivity
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.syncproviders.AccountManager
import com.lagradost.cloudstream3.syncproviders.SyncRepo
import com.lagradost.cloudstream3.utils.DataStore.getSharedPrefs
import com.phisher98.cf.CfSite
import com.phisher98.donation.DonationManager
import kotlinx.coroutines.runBlocking
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import java.io.File
import java.nio.file.Files
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import javax.tools.ToolProvider
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CloudStreamShimsTest {
    private val tempDir = Files.createTempDirectory("seyir-shims-test").toFile()

    @AfterTest
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    @Test
    fun sharedPreferencesAndCloudStreamShimsWorkTogether() {
        val prev = System.getProperty("seyir.data")
        System.setProperty("seyir.data", tempDir.absolutePath)
        try {
            val prefs = Context().getSharedPreferences("test_prefs_${System.nanoTime()}", 0)
            prefs.edit().putString("domain", "https://example.com").putInt("count", 3).apply()
            assertEquals("https://example.com", prefs.getString("domain", null))
            assertEquals(3, prefs.getInt("count", 0))

            assertTrue(CloudStreamApp.context != null)
            CloudStreamApp.setKey("shim_key", "shim_val")
            assertEquals("shim_val", CloudStreamApp.getKey<String>("shim_key"))
            assertTrue(CloudStreamApp.context!!.getSharedPrefs().contains("shim_key"))
            assertNull(SyncRepo(AccountManager.simklApi).authUser())
            assertEquals(0, MainActivity.afterPluginsLoadedEvent.size)
            CommonActivity.showToast("ok")
            DonationManager.checkAndShow("Demo")
            CfSite("demo")

            val cm = CookieManager.getInstance()
            cm.setCookie("https://example.com/path", "cf_clearance=abc")
            assertEquals("cf_clearance=abc", cm.getCookie("https://example.com/other"))
        } finally {
            if (prev == null) System.clearProperty("seyir.data") else System.setProperty("seyir.data", prev)
        }
    }

    @Test
    fun optionalAndroidUiIgnoredWhileNonUiMissingClassStillBlocked() {
        assertTrue(PluginCompatibility.isOptionalAndroidUiClass("androidx/compose/runtime/Composer"))
        assertTrue(PluginCompatibility.isOptionalAndroidUiClass("android/widget/TextView"))
        assertFalse(PluginCompatibility.isOptionalAndroidUiClass("com/lagradost/cloudstream3/plugins/RepositoryManager"))

        val src = File(tempDir, "src").apply { mkdirs() }
        val out = File(tempDir, "out").apply { mkdirs() }
        val java = File(src, "demo/Main.java").apply {
            parentFile.mkdirs()
            writeText(
                """
                package demo;
                public class Main {
                    android.content.SharedPreferences p;
                    android.util.LruCache<String, String> cache = new android.util.LruCache<>(2);
                    int pid = android.os.Process.myPid();
                }
                """.trimIndent(),
            )
        }
        val code = ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, "-classpath", System.getProperty("java.class.path"), "-d", out.path, java.path)
        assertEquals(0, code)
        val jar = File(tempDir, "ok.jar")
        JarOutputStream(jar.outputStream()).use { zip ->
            val cls = File(out, "demo/Main.class")
            zip.putNextEntry(JarEntry("demo/Main.class"))
            zip.write(cls.readBytes())
            zip.closeEntry()
        }
        val report = PluginCompatibility.check(jar)
        assertTrue(report.compatible, "Missing: ${report.missingClasses}")
    }

    @Test
    fun dex2jarLookalikeRewrittenAndPluginOpenSettingsExists() {
        val cw = ClassWriter(0)
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "demo/Fake", null, "java/lang/Object", null)
        cw.visitField(Opcodes.ACC_PUBLIC, "x", "Ljava/util/Object;", null, null).visitEnd()
        cw.visitEnd()
        val fixed = Cs3Converter.fixDex2jarLookalikes(cw.toByteArray())
        val refs = PluginCompatibility.referencedClasses(fixed)
        assertFalse("java/util/Object" in refs)
        assertTrue("java/lang/Object" in refs)

        val p = object : Plugin() {}
        p.openSettings = {}
        assertTrue(p.openSettings != null)

        val am = Context().getSystemService("activity") as ActivityManager
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        assertTrue(mem.totalMem > 0)
        WebView(Context()).getSettings().javaScriptEnabled = true
        assertTrue(android.os.Process.myPid() > 0)
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        val cache = LruCache<String, Int>(2)
        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.get("a"))
        cache.put("c", 3)
        assertNull(cache.get("b"))
        assertEquals(listOf("a", "c"), cache.snapshot().keys.toList())

        val paginatedApi = object : MainAPI() {
            override var name = "Paged"
            override suspend fun search(query: String, page: Int): SearchResponseList? =
                newSearchResponseList(listOf(newMovieSearchResponse("Hit $query", "https://example.com/1")))
        }
        val items = runBlocking { paginatedApi.search("Aashram", 1)?.items.orEmpty() }
        assertEquals(listOf("Hit Aashram"), items.map(SearchResponse::name))
    }
}
