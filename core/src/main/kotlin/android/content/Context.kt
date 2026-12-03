package android.content

import seyir.core.AppDirs
import java.io.File

/**
 * Desktop replacement for android.content.Context used by CloudStream plugins.
 */
open class Context {
    open fun getApplicationContext(): Context = this

    open fun getPackageName(): String = "com.lagradost.cloudstream3"

    open fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        FileSharedPreferences.forName(name)

    open fun getFilesDir(): File = File(AppDirs.data, "plugin-files").apply { mkdirs() }

    open fun getCacheDir(): File = File(AppDirs.data, "cache/plugins").apply { mkdirs() }

    open fun getSystemService(name: String): Any? = when (name) {
        "activity" -> android.app.ActivityManager()
        else -> null
    }
}
