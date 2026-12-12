package devuz.tv.data

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import seyir.shared.DEFAULT_WATCH_PARTY_SERVER
import java.io.File
import java.util.UUID

@JsonIgnoreProperties(ignoreUnknown = true)
data class TvSettings(
    val repositories: List<String> = emptyList(),
    val pluginSources: Map<String, String> = emptyMap(),
    val disabledProviders: Set<String> = emptySet(),
    val homeProvider: String = "",
    val installId: String = "",
    val shareAnonymousUsage: Boolean = true,
    val checkAppUpdates: Boolean = true,
    val dnsOverHttps: Boolean = true,
    val fragmentTls: Boolean = true,
    val prefer1080pOnPhone: Boolean = true,
    val defaultQuality: String = "",
    val recentSearches: List<String> = emptyList(),
    val watchPartyNickname: String = "",
    val watchPartyServerUrl: String = DEFAULT_WATCH_PARTY_SERVER,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TvWatchEntry(
    val provider: String,
    val loadUrl: String,
    val showName: String,
    val posterUrl: String? = null,
    val itemTitle: String,
    val itemData: String,
    val season: Int? = null,
    val episode: Int? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val finished: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    @get:JsonIgnore
    val key: String get() = "$provider|$itemData"

    @get:JsonIgnore
    val showKey: String get() = "$provider|${loadUrl.ifBlank { itemData }}"

    @get:JsonIgnore
    val progress: Float? get() = durationMs.takeIf { it > 0L }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) }
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class TvBookmark(
    val provider: String,
    val url: String,
    val name: String,
    val posterUrl: String? = null,
    val type: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TvStateFile(
    val settings: TvSettings = TvSettings(),
    val history: List<TvWatchEntry> = emptyList(),
    val bookmarks: List<TvBookmark> = emptyList(),
)

class TvStore(private val rootDir: File) {
    val cacheRoot: File = File(rootDir, "cache")
    private val file = File(rootDir, "tv_state.json")
    private val mapper = jacksonObjectMapper().enable(SerializationFeature.INDENT_OUTPUT)

    @Volatile
    var state: TvStateFile = readInitial()
        private set

    private fun readInitial(): TvStateFile {
        val raw = runCatching {
            if (file.isFile) mapper.readValue<TvStateFile>(file) else TvStateFile()
        }.getOrDefault(TvStateFile())
        val dedupedHistory = raw.history.distinctBy { it.showKey }
        val loaded = if (dedupedHistory.size != raw.history.size) raw.copy(history = dedupedHistory) else raw
        val needsId = loaded.settings.installId.isBlank()
        val initial = if (needsId) {
            loaded.copy(settings = loaded.settings.copy(installId = UUID.randomUUID().toString()))
        } else loaded
        if (needsId || loaded !== raw) writeAtomically(initial)
        return initial
    }

    @Synchronized
    fun update(transform: (TvStateFile) -> TvStateFile): TvStateFile {
        val next = transform(state)
        state = next
        writeAtomically(next)
        return next
    }

    fun recordProgress(entry: TvWatchEntry) {
        update { cur ->
            val filtered = cur.history.filterNot { it.showKey == entry.showKey || it.key == entry.key }
            cur.copy(history = (listOf(entry) + filtered).take(MAX_HISTORY))
        }
    }

    fun removeHistoryEntry(keyOrShowKey: String) {
        update { cur ->
            cur.copy(history = cur.history.filterNot { it.showKey == keyOrShowKey || it.key == keyOrShowKey })
        }
    }

    fun clearHistory() {
        update { it.copy(history = emptyList()) }
    }

    fun toggleBookmark(bookmark: TvBookmark): Boolean {
        var added = false
        update { cur ->
            val exists = cur.bookmarks.any { it.provider == bookmark.provider && it.url == bookmark.url }
            added = !exists
            val next = if (exists) {
                cur.bookmarks.filterNot { it.provider == bookmark.provider && it.url == bookmark.url }
            } else {
                listOf(bookmark) + cur.bookmarks
            }
            cur.copy(bookmarks = next)
        }
        return added
    }

    fun isBookmarked(provider: String, url: String): Boolean =
        state.bookmarks.any { it.provider == provider && it.url == url }

    private fun writeAtomically(value: TvStateFile) {
        runCatching {
            rootDir.mkdirs()
            val tmp = File(rootDir, "tv_state.tmp")
            mapper.writeValue(tmp, value)
            if (!tmp.renameTo(file)) {
                file.writeBytes(tmp.readBytes())
                tmp.delete()
            }
        }
    }

    companion object {
        private const val MAX_HISTORY = 120
    }
}
