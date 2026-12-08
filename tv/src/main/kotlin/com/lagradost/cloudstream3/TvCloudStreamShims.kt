package com.lagradost.cloudstream3

import android.app.Activity
import android.content.Context
import android.widget.Toast
import com.lagradost.cloudstream3.utils.DataStore.getKey
import com.lagradost.cloudstream3.utils.DataStore.getKeys
import com.lagradost.cloudstream3.utils.DataStore.removeKey
import com.lagradost.cloudstream3.utils.DataStore.removeKeys
import com.lagradost.cloudstream3.utils.DataStore.setKey
import com.lagradost.cloudstream3.utils.Event
import java.lang.ref.WeakReference

open class MainActivity {
    companion object {
        const val TAG = "MAINACT"
        const val ANIMATED_OUTLINE: Boolean = false
        var lastError: String? = null
        val afterPluginsLoadedEvent = Event<Boolean>()

        fun setLastError(context: Context) {}
    }
}

object CommonActivity {
    private var activityRef = WeakReference<Activity>(null)
    var activity: Activity?
        get() = activityRef.get()
        set(value) { activityRef = WeakReference(value) }

    fun setActivityInstance(newActivity: Activity?) {
        activity = newActivity
    }

    fun showToast(message: CharSequence? = null, duration: Int? = null) {
        val text = message?.toString()?.takeIf { it.isNotBlank() } ?: return
        val act = activity ?: return
        act.runOnUiThread {
            Toast.makeText(act, text, duration ?: Toast.LENGTH_SHORT).show()
        }
    }
}

open class CloudStreamApp {
    companion object {
        private var appContext: Context? = null
        var context: Context?
            get() = appContext
            set(value) { appContext = value?.applicationContext ?: value }

        fun Context.getActivity(): Activity? = CommonActivity.activity ?: (this as? Activity)

        fun <T : Any> getKeyClass(path: String, valueType: Class<T>): T? = context?.getKey(path, valueType)
        fun <T : Any> setKeyClass(path: String, value: T) { context?.setKey(path, value) }
        fun <T> setKey(path: String, value: T) { context?.setKey(path, value) }
        fun <T> setKey(folder: String, path: String, value: T) { context?.setKey(folder, path, value) }
        fun getKeys(folder: String): List<String>? = context?.getKeys(folder)
        fun removeKey(folder: String, path: String) { context?.removeKey(folder, path) }
        fun removeKey(path: String) { context?.removeKey(path) }
        fun removeKeys(folder: String): Int? = context?.removeKeys(folder)

        inline fun <reified T : Any> getKey(path: String, defVal: T? = null): T? =
            context?.getKey(path, defVal) ?: defVal

        inline fun <reified T : Any> getKey(folder: String, path: String, defVal: T? = null): T? =
            context?.getKey(folder, path, defVal) ?: defVal

        fun openBrowser(url: String, fallbackWebView: Boolean = false, fragment: Any? = null) {}
        fun openBrowser(url: String, activity: Activity?) {}
    }
}
