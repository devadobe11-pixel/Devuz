package devuz.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import devuz.tv.data.TvBookmark
import devuz.tv.data.TvStateFile
import devuz.tv.data.TvStore
import devuz.tv.data.TvWatchEntry
import devuz.tv.runtime.AndroidWatchPartyService
import devuz.tv.runtime.LoadedTvPlugin
import devuz.tv.runtime.PlayerSyncSnapshot
import devuz.tv.runtime.TvPluginRuntime
import devuz.tv.runtime.TvUpdateService
import devuz.tv.runtime.TvUsagePing
import devuz.tv.runtime.WatchPartyHostCallbacks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import seyir.core.AppRelease
import seyir.core.Playable
import seyir.core.EpisodeLabels
import seyir.core.nextAfter
import seyir.core.playables
import seyir.shared.PluginRepository
import seyir.shared.RepositoryPlugin
import seyir.shared.WatchPartyMedia
import seyir.shared.WatchPartyProtocol
import java.io.File

enum class TvNavTab(val label: String) {
    Home("Home"),
    Search("Search"),
    WatchParty("Party"),
    Continue("Continue"),
    MyList("My List"),
    Plugins("Plugins"),
    Settings("Settings"),
}

sealed interface TvScreen {
    data object Browse : TvScreen
    data class Detail(val provider: String, val url: String, val fallbackTitle: String = "", val fallbackPoster: String? = null) : TvScreen
}

data class TvSearchGroup(val provider: String, val items: List<SearchResponse>)

data class TvDetailLoaded(val response: LoadResponse, val items: List<Playable>)

data class TvPlaybackSession(
    val provider: String,
    val loadUrl: String,
    val showName: String,
    val posterUrl: String?,
    val playable: Playable,
    val allItems: List<Playable>,
    val links: List<ExtractorLink>,
    val subtitles: List<SubtitleFile>,
    val resumeMs: Long = 0L,
)

class TvViewModel(
    private val scope: CoroutineScope,
    private val runtime: TvPluginRuntime,
    private val store: TvStore,
    private val updateService: TvUpdateService,
    val isTvDevice: Boolean = false,
) {
    var navTab by mutableStateOf(TvNavTab.Home)
    var screen by mutableStateOf<TvScreen>(TvScreen.Browse)
    var playerSession by mutableStateOf<TvPlaybackSession?>(null)

    var storeState by mutableStateOf(store.state)
        private set
    val installedPlugins = mutableStateListOf<LoadedTvPlugin>()
    val enabledApis = mutableStateListOf<MainAPI>()

    var selectedHomeProvider by mutableStateOf("")
    var homeLoading by mutableStateOf(false)
    var homeError by mutableStateOf<String?>(null)
    val homeRows = mutableStateListOf<HomePageList>()

    var searchQuery by mutableStateOf("")
    var searching by mutableStateOf(false)
    val searchGroups = mutableStateListOf<TvSearchGroup>()

    var detailLoading by mutableStateOf(false)
    var detailError by mutableStateOf<String?>(null)
    var detailLoaded by mutableStateOf<TvDetailLoaded?>(null)

    var repoLoading by mutableStateOf(false)
    var pluginBusy by mutableStateOf<String?>(null)
    val loadedRepos = mutableStateListOf<PluginRepository>()
    var statusMessage by mutableStateOf<String?>(null)

    var availableUpdate by mutableStateOf<AppRelease?>(null)
    var updatingApp by mutableStateOf(false)
    var loadingPlayData by mutableStateOf<String?>(null)
    var loadingPlayLabel by mutableStateOf<String?>(null)
    var currentPlaylist by mutableStateOf<List<Playable>>(emptyList())

    val httpClient: OkHttpClient get() = runtime.okHttp
    val streamClient: OkHttpClient get() = runtime.streamHttp
    var playerSnapshotProvider: (() -> PlayerSyncSnapshot?)? = null
    var playerParticipantApplier: ((paused: Boolean, speed: Double, seekToSec: Double?) -> Unit)? = null

    val watchParty: AndroidWatchPartyService = AndroidWatchPartyService(
        scope = scope,
        client = runtime.okHttp,
        host = object : WatchPartyHostCallbacks {
            override fun nickname(): String = storeState.settings.watchPartyNickname
            override fun serverUrl(): String = storeState.settings.watchPartyServerUrl
            override fun knownRepositories(): List<String> = storeState.settings.repositories
            override fun hasProvider(providerName: String): Boolean =
                runtime.apis.any { it.name.equals(providerName, ignoreCase = true) }

            override suspend fun installPluginFromRepo(internalName: String, repoUrl: String) {
                val repo = runtime.fetchRepository(repoUrl)
                val entry = repo.plugins.firstOrNull { it.internalName == internalName }
                    ?: repo.plugins.firstOrNull { (it.name ?: it.internalName).equals(internalName, ignoreCase = true) }
                    ?: error("Plugin \"$internalName\" not found in $repoUrl")
                val loaded = runtime.installOrUpdate(entry)
                withContext(Dispatchers.Main) {
                    recordPluginOrigin(entry.internalName, loaded.apis.map { it.name }, repo.url)
                    updateStore { cur ->
                        cur.copy(settings = cur.settings.copy(repositories = (cur.settings.repositories + repo.url).distinct()))
                    }
                    mergeLoadedRepo(repo)
                    refreshProvidersState()
                }
            }

            override suspend fun openRoomMedia(media: WatchPartyMedia, startSec: Double) {
                val api = runtime.apis.firstOrNull { it.name.equals(media.provider, ignoreCase = true) }
                    ?: error("Provider '${media.provider}' is not installed.")
                val resp = withContext(Dispatchers.IO) { api.load(media.loadUrl) }
                    ?: error("Could not load ${media.showName}")
                val items = resp.playables(TvEpisodeLabels)
                val target = WatchPartyProtocol.pickPlayable(items, media)
                    ?: error("No playable episode found.")
                val resumeMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                val ok = loadAndOpenPlayer(
                    provider = api.name,
                    loadUrl = media.loadUrl,
                    showName = resp.name,
                    posterUrl = resp.posterUrl ?: media.posterUrl,
                    playable = target,
                    allItems = items,
                    resumeMs = resumeMs,
                )
                if (!ok) {
                    val reason = statusMessage ?: "No playable HTTP/HLS streams found."
                    statusMessage = null
                    error(reason)
                }
            }

            override fun currentSnapshot(): PlayerSyncSnapshot? = playerSnapshotProvider?.invoke()

            override fun applyParticipantState(paused: Boolean, speed: Double, seekToSec: Double?) {
                playerParticipantApplier?.invoke(paused, speed, seekToSec)
            }
        },
    )

    private var searchJob: Job? = null
    private var homeJob: Job? = null
    private var playJob: Job? = null
    private var prefetchJob: Job? = null
    @Volatile
    private var prefetchedEpisode: Triple<String, List<ExtractorLink>, List<SubtitleFile>>? = null

    fun startup() {
        runtime.dohEnabled = storeState.settings.dnsOverHttps
        runtime.fragmentTlsEnabled = storeState.settings.fragmentTls
        scope.launch {
            withContext(Dispatchers.IO) { runtime.loadAllInstalled() }
            refreshProvidersState()
            if (storeState.settings.repositories.isNotEmpty()) refreshRepositories(quiet = true)
            if (storeState.settings.shareAnonymousUsage) {
                TvUsagePing.send(storeState.settings.installId, updateService.currentVersion, runtime.okHttp, isTvDevice)
            }
            if (storeState.settings.checkAppUpdates) {
                availableUpdate = updateService.checkLatest()
            }
        }
    }

    private fun refreshProvidersState() {
        installedPlugins.clear()
        installedPlugins.addAll(runtime.plugins)
        val disabled = storeState.settings.disabledProviders
        enabledApis.clear()
        enabledApis.addAll(runtime.apis.filter { it.name !in disabled })
        val preferred = storeState.settings.homeProvider
        selectedHomeProvider = when {
            enabledApis.any { it.name == preferred } -> preferred
            enabledApis.isNotEmpty() -> enabledApis.first().name
            else -> ""
        }
        if (selectedHomeProvider.isNotEmpty()) loadHome(selectedHomeProvider)
        else homeRows.clear()
    }

    fun selectTab(tab: TvNavTab) {
        navTab = tab
        screen = TvScreen.Browse
    }

    fun loadHome(providerName: String) {
        val api = enabledApis.firstOrNull { it.name == providerName } ?: return
        selectedHomeProvider = providerName
        updateStore { it.copy(settings = it.settings.copy(homeProvider = providerName)) }
        homeJob?.cancel()
        homeLoading = true
        homeError = null
        homeJob = scope.launch {
            runCatching {
                val pages = api.mainPage.take(4)
                if (pages.isEmpty()) emptyList()
                else coroutineScope {
                    pages.map { page ->
                        async(Dispatchers.IO) {
                            runCatching {
                                api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages))?.items.orEmpty()
                            }.getOrDefault(emptyList())
                        }
                    }.flatMap { it.await() }
                }
            }.onSuccess { rows ->
                homeRows.clear()
                homeRows.addAll(rows.filter { it.list.isNotEmpty() })
                homeLoading = false
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                homeLoading = false
                homeError = err.message ?: "Failed to load home rows"
            }
        }
    }

    fun runSearch(query: String) {
        val q = query.trim()
        searchQuery = q
        if (q.isEmpty()) {
            searchGroups.clear()
            return
        }
        updateStore { cur ->
            val updated = (listOf(q) + cur.settings.recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(6)
            cur.copy(settings = cur.settings.copy(recentSearches = updated))
        }
        searchJob?.cancel()
        searching = true
        searchGroups.clear()
        val apis = enabledApis.toList()
        searchJob = scope.launch {
            coroutineScope {
                apis.map { api ->
                    async(Dispatchers.IO) {
                        val items = runCatching { api.search(q, 1)?.items.orEmpty() }.getOrDefault(emptyList())
                        if (items.isNotEmpty()) api.name to items else null
                    }
                }.forEach { deferred ->
                    val hit = deferred.await()
                    if (hit != null) searchGroups.add(TvSearchGroup(hit.first, hit.second))
                }
            }
            searching = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searching = false
        searchQuery = ""
        searchGroups.clear()
    }

    fun removeRecentSearch(query: String) {
        updateStore { cur ->
            cur.copy(settings = cur.settings.copy(recentSearches = cur.settings.recentSearches.filterNot { it == query }))
        }
    }

    fun handleVoiceText(spoken: String) {
        val clean = spoken.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        when {
            lower in setOf("home", "go home") -> selectTab(TvNavTab.Home)
            lower in setOf("party", "watch party") -> selectTab(TvNavTab.WatchParty)
            lower in setOf("continue", "continue watching", "resume") -> selectTab(TvNavTab.Continue)
            lower in setOf("my list", "watchlist", "bookmarks") -> selectTab(TvNavTab.MyList)
            lower in setOf("plugins", "addons", "extensions") -> selectTab(TvNavTab.Plugins)
            lower in setOf("settings", "preferences") -> selectTab(TvNavTab.Settings)
            lower == "update" -> {
                selectTab(TvNavTab.Settings)
                checkAppUpdates()
            }
            else -> {
                val query = clean.removePrefix("search ").removePrefix("find ").removePrefix("play ").trim()
                navTab = TvNavTab.Search
                screen = TvScreen.Browse
                runSearch(query.ifEmpty { clean })
            }
        }
    }

    fun openDetail(provider: String, url: String, fallbackTitle: String = "", fallbackPoster: String? = null) {
        screen = TvScreen.Detail(provider, url, fallbackTitle, fallbackPoster)
        detailLoading = true
        detailError = null
        detailLoaded = null
        val api = enabledApis.firstOrNull { it.name == provider } ?: runtime.apis.firstOrNull { it.name == provider }
        if (api == null) {
            detailLoading = false
            detailError = "Provider '$provider' is not loaded."
            return
        }
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { api.load(url) }
            }.onSuccess { resp ->
                detailLoading = false
                if (resp == null) {
                    detailError = "No details returned by $provider."
                } else {
                    val items = resp.playables(TvEpisodeLabels)
                    detailLoaded = TvDetailLoaded(resp, items)
                }
            }.onFailure { err ->
                detailLoading = false
                detailError = err.message ?: "Could not load details."
            }
        }
    }

    fun backFromDetail() {
        cancelPlayLoading()
        statusMessage = null
        screen = TvScreen.Browse
        detailLoaded = null
        detailError = null
    }

    fun cancelPlayLoading() {
        playJob?.cancel()
        playJob = null
        loadingPlayData = null
        loadingPlayLabel = null
        statusMessage = null
    }

    fun playItem(
        provider: String,
        loadUrl: String,
        showName: String,
        posterUrl: String?,
        playable: Playable,
        allItems: List<Playable> = listOf(playable),
        resumeMs: Long = 0L,
    ) {
        if (loadingPlayData == playable.data) return
        playJob?.cancel()
        loadingPlayData = playable.data
        loadingPlayLabel = "Loading streams for ${playable.title}..."
        statusMessage = null
        playJob = scope.launch {
            try {
                loadAndOpenPlayer(provider, loadUrl, showName, posterUrl, playable, allItems, resumeMs)
            } finally {
                if (loadingPlayData == playable.data) {
                    loadingPlayData = null
                    loadingPlayLabel = null
                }
            }
        }
    }

    private suspend fun loadAndOpenPlayer(
        provider: String,
        loadUrl: String,
        showName: String,
        posterUrl: String?,
        playable: Playable,
        allItems: List<Playable>,
        resumeMs: Long,
    ): Boolean {
        val api = runtime.apis.firstOrNull { it.name == provider }
        if (api == null) {
            statusMessage = "Provider '$provider' is unavailable."
            return false
        }
        val cacheKey = "$provider|${playable.data}"
        val cached = prefetchedEpisode?.takeIf { it.first == cacheKey }
        val collected = if (cached != null) {
            prefetchedEpisode = null
            CollectedEpisodeLinks(cached.second, cached.third, null)
        } else {
            collectPlayableLinks(api, playable, graceMs = LINK_GRACE_MS, maxMs = LINK_MAX_MS)
        }
        if (collected.links.isEmpty()) {
            statusMessage = collected.failure?.message ?: "No playable HTTP/HLS streams found."
            return false
        }
        statusMessage = null
        currentPlaylist = allItems
        playerSession = TvPlaybackSession(
            provider = provider,
            loadUrl = loadUrl,
            showName = showName,
            posterUrl = posterUrl,
            playable = playable,
            allItems = allItems,
            links = collected.links,
            subtitles = collected.subtitles,
            resumeMs = resumeMs,
        )
        return true
    }

    fun prefetchNextEpisode(current: TvPlaybackSession) {
        val next = (currentPlaylist.ifEmpty { current.allItems }).nextAfter(current.playable) ?: return
        val cacheKey = "${current.provider}|${next.data}"
        if (prefetchedEpisode?.first == cacheKey || prefetchJob?.isActive == true) return
        val api = runtime.apis.firstOrNull { it.name == current.provider } ?: return
        prefetchJob = scope.launch(Dispatchers.IO) {
            val collected = collectPlayableLinks(api, next, graceMs = 4_000L, maxMs = LINK_MAX_MS)
            if (collected.links.isNotEmpty()) {
                prefetchedEpisode = Triple(cacheKey, collected.links, collected.subtitles)
            }
        }
    }

    fun resumeFromHistory(entry: TvWatchEntry) {
        val target = Playable(
            title = entry.itemTitle,
            data = entry.itemData,
            season = entry.season,
            episode = entry.episode,
            posterUrl = entry.posterUrl,
        )
        playItem(
            provider = entry.provider,
            loadUrl = entry.loadUrl,
            showName = entry.showName,
            posterUrl = entry.posterUrl,
            playable = target,
            allItems = listOf(target),
            resumeMs = entry.positionMs,
        )
        val api = runtime.apis.firstOrNull { it.name == entry.provider } ?: return
        scope.launch(Dispatchers.IO) {
            val items = runCatching { api.load(entry.loadUrl)?.playables(TvEpisodeLabels) }.getOrNull().orEmpty()
            if (items.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    val active = playerSession
                    if (active != null && active.loadUrl == entry.loadUrl && active.playable.data == entry.itemData) {
                        currentPlaylist = items
                    }
                }
            }
        }
    }

    private suspend fun collectPlayableLinks(
        api: MainAPI,
        playable: Playable,
        graceMs: Long,
        maxMs: Long,
    ): CollectedEpisodeLinks {
        val links = mutableListOf<ExtractorLink>()
        val subs = mutableListOf<SubtitleFile>()
        var failure: Throwable? = null
        val job = scope.launch(Dispatchers.IO) {
            runCatching {
                api.loadLinks(
                    data = playable.data,
                    isCasting = false,
                    subtitleCallback = { synchronized(subs) { if (subs.none { s -> s.url == it.url }) subs += it } },
                    callback = {
                        if (it.url.startsWith("http://", true) || it.url.startsWith("https://", true)) {
                            synchronized(links) { if (links.none { cur -> cur.url == it.url }) links += it }
                        }
                    },
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                failure = err
            }
        }
        try {
            val startedAt = System.currentTimeMillis()
            var firstLinkAt = 0L
            while (job.isActive) {
                delay(200L)
                val now = System.currentTimeMillis()
                val hasLink = synchronized(links) { links.isNotEmpty() }
                if (hasLink && firstLinkAt == 0L) firstLinkAt = now
                if (shouldStopCollectingLinks(hasLink, firstLinkAt, startedAt, now, graceMs, maxMs)) break
            }
        } finally {
            job.cancel()
        }
        val ordered = synchronized(links) {
            links.sortedByDescending { qualityScore(it) }.distinctBy { it.url }
        }
        val cleanSubs = synchronized(subs) { subs.distinctBy { it.url } }
        if (ordered.isEmpty()) {
            android.util.Log.w("TvViewModel", "collectPlayableLinks empty for ${api.name} (${playable.title}), failure=${failure?.message}")
        }
        return CollectedEpisodeLinks(ordered, cleanSubs, failure)
    }

    fun partyMediaFor(session: TvPlaybackSession): WatchPartyMedia {
        val plugin = runtime.plugins.firstOrNull { p -> p.apis.any { it.name == session.provider } }
        val internalName = plugin?.file?.nameWithoutExtension ?: session.provider
        val repoUrl = storeState.settings.pluginSources[session.provider]
            ?: storeState.settings.pluginSources[internalName]
            ?: loadedRepos.firstOrNull { repo ->
                repo.plugins.any {
                    it.internalName.equals(internalName, ignoreCase = true) ||
                        (it.name ?: it.internalName).equals(session.provider, ignoreCase = true)
                }
            }?.url
        return WatchPartyMedia(
            pluginInternalName = internalName,
            provider = session.provider,
            repoUrl = repoUrl,
            loadUrl = session.loadUrl,
            showName = session.showName,
            posterUrl = session.posterUrl,
            episodeUrl = session.playable.data,
            episodeTitle = session.playable.title,
            season = session.playable.season,
            episode = session.playable.episode,
        )
    }

    fun playNextEpisode(current: TvPlaybackSession) {
        val items = currentPlaylist.ifEmpty { current.allItems }
        val next = items.nextAfter(current.playable) ?: return
        playItem(
            provider = current.provider,
            loadUrl = current.loadUrl,
            showName = current.showName,
            posterUrl = current.posterUrl,
            playable = next,
            allItems = items,
            resumeMs = 0L,
        )
    }

    fun removeHistoryEntry(entry: TvWatchEntry) {
        scope.launch(Dispatchers.IO) {
            store.removeHistoryEntry(entry.showKey)
            withContext(Dispatchers.Main) { storeState = store.state }
        }
    }

    fun clearHistory() {
        scope.launch(Dispatchers.IO) {
            store.clearHistory()
            withContext(Dispatchers.Main) {
                storeState = store.state
                statusMessage = "Watch history cleared."
            }
        }
    }

    fun saveProgress(session: TvPlaybackSession, positionMs: Long, durationMs: Long) {
        val finished = durationMs > 0L && positionMs >= (durationMs * 0.9).toLong()
        val entry = TvWatchEntry(
            provider = session.provider,
            loadUrl = session.loadUrl,
            showName = session.showName,
            posterUrl = session.posterUrl,
            itemTitle = session.playable.title,
            itemData = session.playable.data,
            season = session.playable.season,
            episode = session.playable.episode,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            finished = finished,
        )
        scope.launch(Dispatchers.IO) {
            store.recordProgress(entry)
            withContext(Dispatchers.Main) { storeState = store.state }
        }
    }

    fun closePlayer() {
        watchParty.close()
        playerSession = null
    }

    fun toggleBookmark(provider: String, url: String, name: String, posterUrl: String?, type: String? = null): Boolean {
        val added = store.toggleBookmark(TvBookmark(provider, url, name, posterUrl, type))
        storeState = store.state
        return added
    }

    fun isBookmarked(provider: String, url: String): Boolean = store.isBookmarked(provider, url)

    fun addRepository(input: String) {
        val raw = input.trim()
        if (raw.isEmpty()) return
        repoLoading = true
        statusMessage = "Adding repository '$raw'..."
        scope.launch {
            runCatching { runtime.fetchRepository(raw) }
                .onSuccess { repo ->
                    updateStore { cur ->
                        val repos = (cur.settings.repositories + repo.url).distinct()
                        cur.copy(settings = cur.settings.copy(repositories = repos))
                    }
                    mergeLoadedRepo(repo)
                    statusMessage = "Added ${repo.name} (${repo.plugins.size} plugins)."
                    repoLoading = false
                }
                .onFailure { err ->
                    statusMessage = err.message ?: "Failed to add repository."
                    repoLoading = false
                }
        }
    }

    fun removeRepository(url: String) {
        updateStore { cur ->
            cur.copy(settings = cur.settings.copy(repositories = cur.settings.repositories.filterNot { it == url }))
        }
        loadedRepos.removeAll { it.url == url }
        statusMessage = "Removed repository."
    }

    fun refreshRepositories(quiet: Boolean = false) {
        val urls = storeState.settings.repositories
        if (urls.isEmpty()) return
        repoLoading = true
        scope.launch {
            val fetched = urls.mapNotNull { u -> runCatching { runtime.fetchRepository(u) }.getOrNull() }
            loadedRepos.clear()
            loadedRepos.addAll(fetched)
            repoLoading = false
            if (!quiet) statusMessage = "Refreshed ${fetched.size} repository list(s)."
        }
    }

    fun installPlugin(entry: RepositoryPlugin, repoUrl: String? = null) {
        pluginBusy = entry.internalName
        statusMessage = "Installing ${entry.name ?: entry.internalName}..."
        scope.launch {
            runCatching { runtime.installOrUpdate(entry) }
                .onSuccess { loaded ->
                    val resolvedRepo = repoUrl ?: loadedRepos.firstOrNull { r -> r.plugins.any { it.internalName == entry.internalName } }?.url
                    if (!resolvedRepo.isNullOrBlank()) {
                        recordPluginOrigin(entry.internalName, loaded.apis.map { it.name }, resolvedRepo)
                    }
                    refreshProvidersState()
                    statusMessage = "Installed ${loaded.manifest.name ?: entry.internalName}."
                    pluginBusy = null
                }
                .onFailure { err ->
                    statusMessage = err.message ?: "Install failed."
                    pluginBusy = null
                }
        }
    }

    private fun recordPluginOrigin(internalName: String, apiNames: List<String>, repoUrl: String) {
        updateStore { cur ->
            val updated = cur.settings.pluginSources.toMutableMap()
            updated[internalName] = repoUrl
            apiNames.forEach { updated[it] = repoUrl }
            cur.copy(settings = cur.settings.copy(pluginSources = updated))
        }
    }

    fun uninstallPlugin(plugin: LoadedTvPlugin) {
        val label = plugin.manifest.name ?: plugin.file.nameWithoutExtension
        scope.launch {
            withContext(Dispatchers.IO) { runtime.uninstall(plugin) }
            refreshProvidersState()
            statusMessage = "Deleted $label."
        }
    }

    fun toggleProviderEnabled(providerName: String) {
        updateStore { cur ->
            val disabled = cur.settings.disabledProviders
            val next = if (providerName in disabled) disabled - providerName else disabled + providerName
            cur.copy(settings = cur.settings.copy(disabledProviders = next))
        }
        refreshProvidersState()
    }

    fun toggleUsagePing() {
        updateStore { cur -> cur.copy(settings = cur.settings.copy(shareAnonymousUsage = !cur.settings.shareAnonymousUsage)) }
    }

    fun toggleAutoUpdate() {
        updateStore { cur -> cur.copy(settings = cur.settings.copy(checkAppUpdates = !cur.settings.checkAppUpdates)) }
    }

    fun toggleDoh() {
        val next = !storeState.settings.dnsOverHttps
        runtime.dohEnabled = next
        updateStore { cur -> cur.copy(settings = cur.settings.copy(dnsOverHttps = next)) }
    }

    fun toggleFragmentTls() {
        val next = !storeState.settings.fragmentTls
        runtime.fragmentTlsEnabled = next
        updateStore { cur -> cur.copy(settings = cur.settings.copy(fragmentTls = next)) }
    }

    fun togglePrefer1080pOnPhone() {
        updateStore { cur -> cur.copy(settings = cur.settings.copy(prefer1080pOnPhone = !cur.settings.prefer1080pOnPhone)) }
    }

    fun updateWatchPartyNickname(name: String) {
        updateStore { cur -> cur.copy(settings = cur.settings.copy(watchPartyNickname = name.take(28))) }
    }

    fun checkAppUpdates() {
        scope.launch {
            statusMessage = "Checking for Devuz updates..."
            val found = updateService.checkLatest()
            availableUpdate = found
            statusMessage = if (found != null) "Update ${found.version} ready to install." else "Devuz is up to date (${updateService.currentVersion})."
        }
    }

    fun downloadAndLaunchUpdate(onReadyToInstall: (File) -> Unit) {
        val rel = availableUpdate ?: return
        updatingApp = true
        statusMessage = "Downloading Devuz ${rel.version}..."
        scope.launch {
            runCatching { updateService.downloadAndVerifyApk(rel) }
                .onSuccess { apk ->
                    updatingApp = false
                    statusMessage = null
                    onReadyToInstall(apk)
                }
                .onFailure { err ->
                    updatingApp = false
                    statusMessage = err.message ?: "Update download failed."
                }
        }
    }

    private fun mergeLoadedRepo(repo: PluginRepository) {
        loadedRepos.removeAll { it.url == repo.url }
        loadedRepos.add(repo)
    }

    private fun updateStore(transform: (TvStateFile) -> TvStateFile) {
        storeState = store.update(transform)
    }

    private object TvEpisodeLabels : EpisodeLabels {
        override fun season(n: Int) = "S$n"
        override fun episode(n: Int) = "E$n"
    }

    private fun qualityScore(link: ExtractorLink): Int {
        val raw = if (link.quality > 0 && link.quality != Qualities.Unknown.value) {
            link.quality
        } else {
            val m = Regex("""(?:\d{3,4}x(\d{3,4}))|(?:\b(\d{3,4})p\b)""").find(link.name)
            (m?.groupValues?.get(1)?.ifEmpty { m.groupValues[2] })?.toIntOrNull() ?: 0
        }
        // Phones frequently drop 4K 10-bit HEVC frames or stall; prefer <= 1080p first when enabled while keeping 4K selectable
        return if (!isTvDevice && storeState.settings.prefer1080pOnPhone && raw > 1080) 900 else raw
    }

    internal companion object {
        const val LINK_GRACE_MS = 2_500L
        const val LINK_MAX_MS = 45_000L
    }
}

private data class CollectedEpisodeLinks(
    val links: List<ExtractorLink>,
    val subtitles: List<SubtitleFile>,
    val failure: Throwable?,
)

internal fun shouldStopCollectingLinks(
    hasAnyLink: Boolean,
    firstLinkAtMs: Long,
    startedAtMs: Long,
    nowMs: Long,
    graceMs: Long = 4_000L,
    maxMs: Long = 25_000L,
): Boolean {
    if (hasAnyLink && firstLinkAtMs > 0L && nowMs - firstLinkAtMs >= graceMs) return true
    return nowMs - startedAtMs >= maxMs
}
