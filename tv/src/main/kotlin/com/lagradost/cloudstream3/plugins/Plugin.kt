package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.content.res.Resources

abstract class Plugin : BasePlugin() {
    var openSettings: ((Context) -> Unit)? = null
    private var pluginRes: Resources? = null

    open fun getResources(): Resources? = pluginRes

    internal fun attachResources(resources: Resources?) {
        pluginRes = resources
    }

    @Throws(Throwable::class)
    open fun load(context: Context) {
        load()
    }
}

open class PluginData(
    val internalName: String = "",
    val filePath: String = "",
)

object PluginManager {
    fun getPluginsOnline(): Array<PluginData> = emptyArray()
    fun unloadPlugin(filePath: String) {}
}
