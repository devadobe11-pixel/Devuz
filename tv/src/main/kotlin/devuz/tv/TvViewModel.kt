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
import devuz.tv.runtime.LoadedTvPlugin
import devuz.tv.runtime.TvPluginRuntime
import devuz.tv.runtime.TvUpdateService
import devuz.tv.runtime.TvUsagePing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import seyir.core.AppRelease
import seyir.core.Playable
import seyir.core.EpisodeLabels
import seyir.core.nextAfter
import seyir.core.playables
import seyir.shared.PluginRepository
import seyir.shared.RepositoryPlugin
import java.io.File

enum class TvNavTab(val label: String) {
    Home("Home"),
    Search("Search"),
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

    private var searchJob: Job? = null
    private var homeJob: Job? = null

    fun startup() {
        scope.launch {
            withContext(Dispatchers.IO) { runtime.loadAllInstalled() }
            refreshProvidersState()
            if (storeState.settings.repositories.isNotEmpty()) refreshRepositories(quiet = true)
            if (storeState.settings.shareAnonymousUsage) {
                TvUsagePing.send(storeState.settings.installId, updateService.currentVersion, runtime.okHttp)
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
        if (q.isEmpty()) return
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

    fun handleVoiceText(spoken: String) {
        val clean = spoken.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        when {
            lower in setOf("home", "go home") -> selectTab(TvNavTab.Home)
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
        screen = TvScreen.Browse
        detailLoaded = null
        detailError = null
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
        val api = runtime.apis.firstOrNull { it.name == provider }
        if (api == null) {
            statusMessage = "Provider '$provider' is unavailable."
            return
        }
        statusMessage = "Loading streams for ${playable.title}..."
        scope.launch {
            val links = mutableListOf<ExtractorLink>()
            val subs = mutableListOf<SubtitleFile>()
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    api.loadLinks(
                        data = playable.data,
                        isCasting = false,
                        subtitleCallback = { synchronized(subs) { subs += it } },
                        callback = { synchronized(links) { links += it } },
                    )
                }
            }.onFailure { statusMessage = it.message ?: "Stream extraction failed." }.isSuccess
            if (!ok) return@launch
            val playableLinks = links
                .filter { it.url.startsWith("http://", true) || it.url.startsWith("https://", true) }
                .sortedByDescending { qualityScore(it) }
                .distinctBy { it.url }
            if (playableLinks.isEmpty()) {
                statusMessage = "No playable HTTP/HLS streams found."
                return@launch
            }
            statusMessage = null
            playerSession = TvPlaybackSession(
                provider = provider,
                loadUrl = loadUrl,
                showName = showName,
                posterUrl = posterUrl,
                playable = playable,
                allItems = allItems,
                links = playableLinks,
                subtitles = subs.distinctBy { it.url },
                resumeMs = resumeMs,
            )
        }
    }

    fun playNextEpisode(current: TvPlaybackSession) {
        val next = current.allItems.nextAfter(current.playable) ?: return
        playItem(
            provider = current.provider,
            loadUrl = current.loadUrl,
            showName = current.showName,
            posterUrl = current.posterUrl,
            playable = next,
            allItems = current.allItems,
            resumeMs = 0L,
        )
    }

    fun saveProgress(session: TvPlaybackSession, positionMs: Long, durationMs: Long) {
        val finished = durationMs > 0L && positionMs >= (durationMs * 0.9).toLong()
        store.recordProgress(
            TvWatchEntry(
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
        )
        storeState = store.state
    }

    fun closePlayer() {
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

    fun installPlugin(entry: RepositoryPlugin) {
        pluginBusy = entry.internalName
        statusMessage = "Installing ${entry.name ?: entry.internalName}..."
        scope.launch {
            runCatching { runtime.installOrUpdate(entry) }
                .onSuccess { loaded ->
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

    fun checkAppUpdates() {
        scope.launch {
            statusMessage = "Checking for Devuz TV updates..."
            val found = updateService.checkLatest()
            availableUpdate = found
            statusMessage = if (found != null) "Update ${found.version} ready to install." else "Devuz TV is up to date (${updateService.currentVersion})."
        }
    }

    fun downloadAndLaunchUpdate(onReadyToInstall: (File) -> Unit) {
        val rel = availableUpdate ?: return
        updatingApp = true
        statusMessage = "Downloading Devuz TV ${rel.version}..."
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
        if (link.quality > 0 && link.quality != Qualities.Unknown.value) return link.quality
        val m = Regex("""(?:\d{3,4}x(\d{3,4}))|(?:\b(\d{3,4})p\b)""").find(link.name) ?: return 0
        return (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() ?: 0
    }
}
