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
import java.io.FileNotFoundException
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.tools.ToolProvider
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    @Test
    fun pluginResourcesAndCs3CopyAssetsExposeBundledAssets() {
        val cs3 = File(tempDir, "bundle.cs3")
        ZipOutputStream(cs3.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("assets/soryn/catalog.js"))
            zip.write("function hi(){return 1;}".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("res/layout/ignored.xml"))
            zip.write("<LinearLayout/>".toByteArray())
            zip.closeEntry()
        }
        val src = File(tempDir, "src").apply { mkdirs() }
        val out = File(tempDir, "out").apply { mkdirs() }
        val java = File(src, "demo/AssetPlugin.java").apply {
            parentFile.mkdirs()
            writeText(
                """
                package demo;
                import android.content.Context;
                import com.lagradost.cloudstream3.plugins.Plugin;
                public class AssetPlugin extends Plugin {
                    public String loaded;
                    @Override public void load(Context ctx) throws Exception {
                        byte[] bytes = getResources().getAssets().open("soryn/catalog.js").readAllBytes();
                        loaded = new String(bytes);
                    }
                }
                """.trimIndent(),
            )
        }
        val code = ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, "-classpath", System.getProperty("java.class.path"), "-d", out.path, java.path)
        assertEquals(0, code)

        val jar = File(tempDir, "plugin.jar")
        ZipOutputStream(jar.outputStream()).use { outZip ->
            val cls = File(out, "demo/AssetPlugin.class")
            outZip.putNextEntry(ZipEntry("demo/AssetPlugin.class"))
            outZip.write(cls.readBytes())
            outZip.closeEntry()
            ZipFile(cs3).use { sourceZip -> Cs3Converter.copyAssets(sourceZip, outZip) }
        }

        URLClassLoader(arrayOf(jar.toURI().toURL()), javaClass.classLoader).use { cl ->
            val plugin = cl.loadClass("demo.AssetPlugin").getDeclaredConstructor().newInstance() as Plugin
            plugin.load(Context())
            assertEquals("function hi(){return 1;}", plugin.javaClass.getField("loaded").get(plugin))
            assertEquals(listOf("catalog.js"), plugin.getResources().getAssets().list("soryn").toList())
            assertFailsWith<FileNotFoundException> { plugin.getResources().getAssets().open("../manifest.json") }
        }
        assertFalse((Context().getSystemService("activity") as ActivityManager).isLowRamDevice())
        assertTrue(Context().getResources().getAssets().list("missing").isEmpty())
    }

    @Test
    fun androidUtilAndPhisherBundleShimsBehaveCorrectly() {
        val target = File(tempDir, "atomic.json")
        val af = android.util.AtomicFile(target)
        val out = af.startWrite()
        out.write("""{"ok":true,"n":42}""".toByteArray())
        af.finishWrite(out)
        val text = String(af.readFully())
        android.util.JsonReader(text.reader()).use { jr ->
            jr.beginObject()
            assertEquals("ok", jr.nextName())
            assertTrue(jr.nextBoolean())
            assertEquals("n", jr.nextName())
            assertEquals(42, jr.nextInt())
            jr.endObject()
        }
        assertTrue(androidx.appcompat.app.AppCompatActivity() is android.app.Activity)
        assertTrue(android.os.SystemClock.elapsedRealtime() >= 1_000L)
        assertTrue(android.os.SystemClock.uptimeMillis() >= 1_000L)
        assertEquals(
            android.app.UiModeManager.UI_MODE_TYPE_NORMAL,
            (Context().getSystemService("uimode") as android.app.UiModeManager).getCurrentModeType(),
        )
        var clicked = 0
        val click = android.content.DialogInterface.OnClickListener { _, which -> clicked += which }
        val multi = android.content.DialogInterface.OnMultiChoiceClickListener { _, which, _ -> clicked += which }
        val dlg = object : android.content.DialogInterface {
            override fun cancel() {}
            override fun dismiss() {}
        }
        click.onClick(dlg, 1)
        multi.onClick(dlg, 2, true)
        assertEquals(3, clicked)
        val app = CloudStreamApp.context as android.app.Application
        val callbacks = object : android.app.Application.ActivityLifecycleCallbacks {}
        app.registerActivityLifecycleCallbacks(callbacks)
        app.unregisterActivityLifecycleCallbacks(callbacks)
        val audio = Context().getSystemService("audio") as android.media.AudioManager
        assertTrue(audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) > 0)
        assertTrue(PluginCompatibility.isOptionalAndroidUiClass("android/app/Application"))
        assertTrue(PluginCompatibility.isOptionalAndroidUiClass("android/app/Application\$ActivityLifecycleCallbacks"))
        assertTrue(PluginCompatibility.isOptionalAndroidUiClass("android/media/AudioManager"))
        assertTrue(Cs3Converter.isReplacedAndroidBundle("com/phisher98/cf/CfSilentSolver.class"))
        assertFalse(Cs3Converter.isReplacedAndroidBundle("com/phisher98/cf/CfWebViewDialog.class"))
        assertFalse(Cs3Converter.isReplacedAndroidBundle("com/phisher98/cf/CfTools.class"))
    }
}
