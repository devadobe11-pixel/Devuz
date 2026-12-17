package devuz.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import seyir.core.AppRelease
import seyir.core.Playable
import seyir.core.EpisodeLabels
import seyir.core.nextAfter
import seyir.core.playables
import seyir.core.withHardTimeout
import seyir.core.hls.QualityPreference
import seyir.core.hls.QualityTarget
import seyir.shared.CandidateQualityProfile
import seyir.shared.CinemetaCatalogClient
import seyir.shared.DiscoverEntry
import seyir.shared.DiscoverMatching
import seyir.shared.MediaTypeFilter
import seyir.shared.PluginRepository
import seyir.shared.RatingFilter
import seyir.shared.RepositoryPlugin
import seyir.shared.SearchSort
import seyir.shared.TitleMeta
import seyir.shared.WatchPartyMedia
import seyir.shared.WatchPartyProtocol
import seyir.shared.discoverCandidateComparator
import seyir.shared.discoverKey
import seyir.shared.filterAndSortDiscover
import seyir.shared.isCamLink
import seyir.shared.isCamSearchResponse
import seyir.shared.kindsFor
import seyir.shared.lookupMeta
import seyir.shared.matchesGenre
import seyir.shared.metaKeyFor
import seyir.shared.orderedLinks
import seyir.shared.peekM3u8Heights
import seyir.shared.qualityOf
import seyir.shared.releaseYearOrNull
import seyir.shared.searchQualityRank
import seyir.shared.titleMetaKeyFor
import java.io.File
import kotlin.coroutines.coroutineContext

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

data class TvDiscoverHit(val provider: String, val item: SearchResponse, val matchRank: Int)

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
    var searchPending by mutableIntStateOf(0)
    var searchRevision by mutableIntStateOf(0)
    val searchGroups = mutableStateListOf<TvSearchGroup>()
    var searchTypeFilter by mutableStateOf(MediaTypeFilter.All)
    var searchGenreFilter by mutableStateOf<String?>(null)
    var searchComedyPreset by mutableStateOf(false)
    var searchRatingFilter by mutableStateOf(RatingFilter.All)
    var searchSort by mutableStateOf(SearchSort.Relevance)
    var searchProviderFilter by mutableStateOf<Set<String>?>(null)
    val searchMeta = mutableStateMapOf<String, TitleMeta>()
    var searchMetaLoading by mutableStateOf(false)
    var searchMetaRevision by mutableIntStateOf(0)

    val discoverEntries = mutableStateListOf<DiscoverEntry>()
    var discoverLoading by mutableStateOf(false)
    var discoverLoadingMore by mutableStateOf(false)
    var discoverHasMore by mutableStateOf(false)
    private var discoverPage = 1

    var pickedDiscover by mutableStateOf<DiscoverEntry?>(null)
    val discoverHits = mutableStateListOf<TvDiscoverHit>()
    var discoverHitsLoading by mutableStateOf(false)
    var discoverHitsPending by mutableIntStateOf(0)
    var discoverCamOnly by mutableStateOf(false)
    var activeDiscoverTarget by mutableStateOf<DiscoverEntry?>(null)

    var detailLoading by mutableStateOf(false)
    var detailError by mutableStateOf<String?>(null)
    var detailLoaded by mutableStateOf<TvDetailLoaded?>(null)

    var repoLoading by mutableStateOf(false)
    var pluginBusy by mutableStateOf<String?>(null)
    val loadedRepos = mutableStateListOf<PluginRepository>()
    var statusMessage by mutableStateOf<String?>(null)

    var availableUpdate by mutableStateOf<AppRelease?>(null)
    var stagedUpdate by mutableStateOf<AppRelease?>(null)
    var updateBannerDismissed by mutableStateOf(false)
    var updatingApp by mutableStateOf(false)
    private var updateCandidates: List<AppRelease> = emptyList()
    private var stagedApkFile: File? = null
    private var updateStageJob: Job? = null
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

    private val cinemeta by lazy {
        CinemetaCatalogClient(http = { runtime.okHttp }, cacheDir = File(store.cacheRoot, "cinemeta"))
    }
    private var searchJob: Job? = null
    private var metaJob: Job? = null
    private var discoverJob: Job? = null
    private var discoverHitsJob: Job? = null
    private var discoverPlayJob: Job? = null
    private var searchGeneration = 0
    private var discoverGeneration = 0
    private var discoverHitsGeneration = 0
    private var discoverPlayGeneration = 0
    private var homeJob: Job? = null
    private val homeCache = HashMap<String, List<HomePageList>>()
    private var playJob: Job? = null
    private var prefetchJob: Job? = null
    @Volatile
    private var prefetchedEpisode: Triple<String, List<ExtractorLink>, List<SubtitleFile>>? = null

    fun startup() {
        runtime.dohEnabled = storeState.settings.dnsOverHttps
        runtime.fragmentTlsEnabled = storeState.settings.fragmentTls
        // Kick off independent network work alongside DEX plugin loading for faster cold start.
        refreshDiscover()
        if (storeState.settings.repositories.isNotEmpty()) refreshRepositories(quiet = true)
        if (storeState.settings.shareAnonymousUsage) {
            scope.launch { TvUsagePing.send(storeState.settings.installId, updateService.currentVersion, runtime.okHttp, isTvDevice) }
        }
        if (storeState.settings.checkAppUpdates) {
            scope.launch { checkAndStageUpdate(manual = false) }
        }
        scope.launch {
            withContext(Dispatchers.IO) { runtime.loadAllInstalled() }
            refreshProvidersState()
        }
    }

    private fun refreshProvidersState() {
        homeCache.clear()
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

    fun loadHome(providerName: String, force: Boolean = false) {
        val api = enabledApis.firstOrNull { it.name == providerName } ?: return
        selectedHomeProvider = providerName
        if (storeState.settings.homeProvider != providerName) {
            updateStoreAsync { it.copy(settings = it.settings.copy(homeProvider = providerName)) }
        }
        homeJob?.cancel()
        if (!force) {
            homeCache[providerName]?.let { cached ->
                homeRows.clear()
                homeRows.addAll(cached)
                homeLoading = false
                homeError = null
                return
            }
        }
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
                val clean = rows.filter { it.list.isNotEmpty() }
                if (clean.isNotEmpty()) homeCache[providerName] = clean
                homeRows.clear()
                homeRows.addAll(clean)
                homeLoading = false
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                homeLoading = false
                homeError = err.message ?: "Failed to load home rows"
            }
        }
    }

    fun selectSearchType(type: MediaTypeFilter) {
        if (searchTypeFilter == type && !searchComedyPreset) return
        searchTypeFilter = type
        if (searchComedyPreset) {
            searchComedyPreset = false
            searchGenreFilter = null
        }
        refreshSearchOrDiscover()
    }

    fun selectComedyPreset() {
        val next = !searchComedyPreset
        searchComedyPreset = next
        searchTypeFilter = MediaTypeFilter.All
        searchGenreFilter = if (next) "Comedy" else null
        refreshSearchOrDiscover()
    }

    fun applySearchGenre(genre: String?) {
        searchComedyPreset = false
        searchGenreFilter = genre
        refreshSearchOrDiscover()
    }

    fun applySearchRating(rating: RatingFilter) {
        searchRatingFilter = rating
        refreshSearchOrDiscover()
    }

    fun applySearchSort(sort: SearchSort) {
        searchSort = sort
        refreshSearchOrDiscover()
    }

    fun toggleSearchProvider(providerName: String?) {
        searchProviderFilter = if (providerName == null) {
            null
        } else {
            val cur = searchProviderFilter
            when {
                cur == null -> setOf(providerName)
                providerName in cur -> (cur - providerName).ifEmpty { null }
                else -> cur + providerName
            }
        }
        if (searchQuery.isNotBlank()) runSearch(searchQuery)
    }

    fun resetSearchFilters() {
        searchTypeFilter = MediaTypeFilter.All
        searchComedyPreset = false
        searchGenreFilter = null
        searchRatingFilter = RatingFilter.All
        searchSort = SearchSort.Relevance
        searchProviderFilter = null
        refreshSearchOrDiscover()
    }

    private fun refreshSearchOrDiscover() {
        if (searchQuery.isBlank()) {
            refreshDiscover()
        } else {
            if (searchRatingFilter != RatingFilter.All || searchGenreFilter != null || searchSort == SearchSort.RatingDesc) {
                enrichSearchMetadata(searchGeneration)
            }
            searchRevision++
        }
    }

    fun refreshDiscover() {
        if (searchQuery.isNotBlank()) return
        discoverJob?.cancel()
        val generation = ++discoverGeneration
        val typeFilter = searchTypeFilter
        val genreFilter = searchGenreFilter
        val ratingFilter = searchRatingFilter
        val sort = searchSort
        discoverPage = 1
        discoverHasMore = false
        discoverLoading = true
        discoverLoadingMore = false
        discoverJob = scope.launch {
            val entries = runCatching { cinemeta.discoverFiltered(typeFilter, genreFilter, ratingFilter, sort, 1) }.getOrDefault(emptyList())
            if (generation != discoverGeneration || searchQuery.isNotBlank()) return@launch
            discoverEntries.clear()
            discoverEntries.addAll(entries)
            discoverLoading = false
            discoverHasMore = entries.isNotEmpty()
        }
    }

    fun loadMoreDiscover() {
        if (searchQuery.isNotBlank() || discoverLoading || discoverLoadingMore || !discoverHasMore) return
        val generation = discoverGeneration
        val nextPage = discoverPage + 1
        val typeFilter = searchTypeFilter
        val genreFilter = searchGenreFilter
        val ratingFilter = searchRatingFilter
        val sort = searchSort
        discoverLoadingMore = true
        discoverJob = scope.launch {
            val entries = runCatching { cinemeta.discoverFiltered(typeFilter, genreFilter, ratingFilter, sort, nextPage) }.getOrDefault(emptyList())
            if (generation != discoverGeneration || searchQuery.isNotBlank()) return@launch
            val existing = discoverEntries.mapTo(HashSet(), ::discoverKey)
            discoverEntries.addAll(entries.filter { existing.add(discoverKey(it)) })
            discoverPage = nextPage
            discoverHasMore = entries.isNotEmpty() && nextPage < 6
            discoverLoadingMore = false
        }
    }

    fun runSearch(query: String) {
        val q = query.trim()
        searchQuery = q
        searchJob?.cancel()
        metaJob?.cancel()
        val generation = ++searchGeneration
        if (q.isEmpty()) {
            searching = false
            searchPending = 0
            searchGroups.clear()
            searchRevision++
            refreshDiscover()
            return
        }
        updateStoreAsync { cur ->
            val updated = (listOf(q) + cur.settings.recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(6)
            cur.copy(settings = cur.settings.copy(recentSearches = updated))
        }
        val filter = searchProviderFilter
        val apis = enabledApis.filter { (filter == null || it.name in filter) && searchTypeFilter.matchesProvider(it) }
        searching = apis.isNotEmpty()
        searchPending = apis.size
        searchGroups.clear()
        searchRevision++
        if (apis.isEmpty()) return
        searchJob = scope.launch {
            val gate = Semaphore(10)
            coroutineScope {
                for (api in apis) {
                    launch {
                        val items = runCatching {
                            gate.withPermit {
                                withHardTimeout(scope, SEARCH_TIMEOUT_MS) { api.search(q, 1)?.items.orEmpty() }
                            }
                        }.onFailure { err ->
                            if (err is CancellationException && err !is TimeoutCancellationException) coroutineContext.ensureActive()
                        }.getOrDefault(emptyList())
                        if (generation != searchGeneration) return@launch
                        if (items.isNotEmpty()) {
                            searchGroups.add(TvSearchGroup(api.name, items))
                            searchRevision++
                            if (searchRatingFilter != RatingFilter.All || searchGenreFilter != null || searchSort == SearchSort.RatingDesc) {
                                enrichSearchMetadata(generation)
                            }
                        }
                        searchPending = (searchPending - 1).coerceAtLeast(0)
                    }
                }
            }
            if (generation == searchGeneration) {
                searching = false
                searchPending = 0
                enrichSearchMetadata(generation)
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        metaJob?.cancel()
        searchGeneration++
        searching = false
        searchPending = 0
        searchQuery = ""
        searchGroups.clear()
        searchRevision++
        refreshDiscover()
    }

    private fun enrichSearchMetadata(expectedGeneration: Int) {
        val candidates = LinkedHashMap<String, Triple<String, Int?, String?>>()
        for (group in searchGroups.toList()) {
            for (item in group.items) {
                val typeName = item.type?.name
                if (kindsFor(typeName).isEmpty()) continue
                val year = item.releaseYearOrNull()
                val key = metaKeyFor(item.name, year, typeName)
                if (key !in searchMeta && key !in candidates) {
                    candidates[key] = Triple(item.name, year, typeName)
                    if (candidates.size >= MAX_ENRICH_TITLES) break
                }
            }
            if (candidates.size >= MAX_ENRICH_TITLES) break
        }
        if (candidates.isEmpty()) return
        if (metaJob?.isActive == true && searchMetaLoading) return
        metaJob?.cancel()
        searchMetaLoading = true
        metaJob = scope.launch {
            val gate = Semaphore(4)
            try {
                coroutineScope {
                    for ((key, target) in candidates) {
                        launch {
                            val found = runCatching {
                                gate.withPermit { cinemeta.lookup(target.first, target.second, target.third) }
                            }.getOrNull()
                            if (expectedGeneration != searchGeneration) return@launch
                            if (found != null) {
                                searchMeta[key] = found
                                val tKey = titleMetaKeyFor(target.first)
                                if (tKey !in searchMeta) searchMeta[tKey] = found
                                searchMetaRevision++
                            }
                        }
                    }
                }
            } finally {
                if (expectedGeneration == searchGeneration) searchMetaLoading = false
            }
        }
    }

    fun filteredSearchGroups(): List<TvSearchGroup> {
        val providerTypes = enabledApis.associate { api -> api.name to api.supportedTypes.map { it.name }.toSet() }
        fun metaOf(item: SearchResponse): TitleMeta? =
            lookupMeta(searchMeta, item.name, item.releaseYearOrNull(), item.type?.name)
        val filtered = searchGroups.mapNotNull { group ->
            val fallbackTypes = providerTypes[group.provider].orEmpty()
            val matching = group.items.filter { item ->
                if (!searchTypeFilter.matchesItem(item, fallbackTypes)) return@filter false
                val meta = metaOf(item)
                if (!searchRatingFilter.matches(meta?.rating)) return@filter false
                if (!meta.matchesGenre(searchGenreFilter)) return@filter false
                true
            }
            if (matching.isEmpty()) null else {
                val sorted = when (searchSort) {
                    SearchSort.Relevance -> matching
                    SearchSort.RatingDesc -> matching.sortedWith(
                        compareByDescending<SearchResponse> { metaOf(it)?.rating ?: -1.0 }
                            .thenByDescending { it.releaseYearOrNull() ?: Int.MIN_VALUE },
                    )
                    SearchSort.YearDesc -> matching.sortedWith(
                        compareByDescending<SearchResponse> { it.releaseYearOrNull() ?: Int.MIN_VALUE }
                            .thenByDescending { metaOf(it)?.rating ?: -1.0 },
                    )
                    SearchSort.YearAsc -> matching.sortedWith(
                        compareBy<SearchResponse> { it.releaseYearOrNull() ?: Int.MAX_VALUE }
                            .thenByDescending { metaOf(it)?.rating ?: -1.0 },
                    )
                }
                TvSearchGroup(group.provider, sorted)
            }
        }
        return when (searchSort) {
            SearchSort.Relevance -> filtered
            SearchSort.RatingDesc -> filtered.sortedByDescending { g -> g.items.maxOfOrNull { metaOf(it)?.rating ?: -1.0 } ?: -1.0 }
            SearchSort.YearDesc -> filtered.sortedByDescending { g -> g.items.maxOfOrNull { it.releaseYearOrNull() ?: Int.MIN_VALUE } ?: Int.MIN_VALUE }
            SearchSort.YearAsc -> filtered.sortedBy { g -> g.items.minOfOrNull { it.releaseYearOrNull() ?: Int.MAX_VALUE } ?: Int.MAX_VALUE }
        }
    }

    private fun discoverMatchingProviders(entry: DiscoverEntry): List<MainAPI> {
        val effectiveType = if (searchTypeFilter != MediaTypeFilter.All) searchTypeFilter else MediaTypeFilter.fromDiscoverType(entry.typeName)
        val filter = searchProviderFilter
        return enabledApis.filter { api -> (filter == null || api.name in filter) && effectiveType.matchesProvider(api) }
    }

    fun pickDiscoverProviders(entry: DiscoverEntry) {
        discoverPlayJob?.cancel()
        discoverPlayGeneration++
        if (activeDiscoverTarget == entry) {
            activeDiscoverTarget = null
            loadingPlayData = null
            loadingPlayLabel = null
        }
        discoverHitsJob?.cancel()
        val generation = ++discoverHitsGeneration
        pickedDiscover = entry
        discoverHits.clear()
        discoverHitsLoading = true
        discoverCamOnly = false
        val apis = discoverMatchingProviders(entry)
        discoverHitsPending = apis.size
        if (apis.isEmpty()) {
            discoverHitsLoading = false
            return
        }
        discoverHitsJob = scope.launch {
            val gate = Semaphore(8)
            coroutineScope {
                for (api in apis) {
                    launch {
                        val items = runCatching {
                            gate.withPermit {
                                withHardTimeout(scope, DISCOVER_STREAM_TIMEOUT_MS) { api.search(entry.title, 1)?.items.orEmpty() }
                            }
                        }.getOrDefault(emptyList())
                        if (generation != discoverHitsGeneration) return@launch
                        val best = DiscoverMatching.bestMatchForDiscover(entry, items)
                        if (best != null) {
                            discoverHits.add(TvDiscoverHit(api.name, best, DiscoverMatching.titleMatchRank(entry.title, best.name)))
                            discoverHits.sortWith(
                                compareBy<TvDiscoverHit> { isCamSearchResponse(it.item, entry.title) }
                                    .thenBy { DiscoverMatching.autoPlayTier(entry, it.item) }
                                    .thenBy { searchQualityRank(it.item, entry.title) }
                                    .thenBy { it.matchRank }
                                    .thenBy { it.provider },
                            )
                        }
                        discoverHitsPending = (discoverHitsPending - 1).coerceAtLeast(0)
                    }
                }
            }
            if (generation == discoverHitsGeneration) {
                discoverHitsLoading = false
                discoverHitsPending = 0
            }
        }
    }

    fun closeDiscoverPicker() {
        discoverHitsJob?.cancel()
        discoverHitsGeneration++
        pickedDiscover = null
        discoverHits.clear()
        discoverHitsLoading = false
        discoverHitsPending = 0
        discoverCamOnly = false
    }

    fun playFromDiscover(entry: DiscoverEntry) {
        discoverPlayJob?.cancel()
        playJob?.cancel()
        val generation = ++discoverPlayGeneration
        val apis = discoverMatchingProviders(entry)
        if (apis.isEmpty()) {
            statusMessage = "No enabled providers support ${entry.typeName}."
            return
        }
        activeDiscoverTarget = entry
        loadingPlayData = "discover:${entry.title}"
        loadingPlayLabel = "Finding best stream for ${entry.title}..."
        statusMessage = null
        discoverPlayJob = scope.launch {
            try {
                val channel = Channel<Pair<MainAPI, SearchResponse>?>(apis.size)
                val sweepJob = launch {
                    val gate = Semaphore(8)
                    try {
                        coroutineScope {
                            for (api in apis) {
                                launch {
                                    val items = runCatching {
                                        gate.withPermit {
                                            withHardTimeout(this@coroutineScope, DISCOVER_STREAM_TIMEOUT_MS) {
                                                api.search(entry.title, 1)?.items.orEmpty()
                                            }
                                        }
                                    }.getOrDefault(emptyList())
                                    val best = DiscoverMatching.bestMatchForDiscover(entry, items)
                                    channel.trySend(if (best != null) api to best else null)
                                }
                            }
                        }
                    } finally {
                        channel.close()
                    }
                }
                val qualityTarget = effectiveQualityPreference().target
                val windowLimitMs = if (qualityTarget == QualityTarget.Highest) QUALITY_WINDOW_MS else CAPPED_QUALITY_WINDOW_MS
                val hits = ArrayList<Pair<MainAPI, SearchResponse>>()
                var firstCleanAt: Long? = null
                var firstTier1At: Long? = null
                var fourKAt: Long? = null
                var remaining = apis.size
                while (remaining > 0 && generation == discoverPlayGeneration) {
                    val now = System.currentTimeMillis()
                    val waitMs = when {
                        qualityTarget == QualityTarget.Highest && fourKAt != null -> (FOUR_K_GRACE_MS - (now - fourKAt)).coerceAtLeast(1L)
                        firstCleanAt != null -> (windowLimitMs - (now - firstCleanAt)).coerceAtLeast(1L)
                        firstTier1At != null -> (TIER0_GRACE_MS - (now - firstTier1At)).coerceAtLeast(1L)
                        else -> DISCOVER_STREAM_TIMEOUT_MS + 500L
                    }
                    val rec = withTimeoutOrNull(waitMs) { channel.receiveCatching() } ?: break
                    if (rec.isClosed) break
                    remaining--
                    val hit = rec.getOrNull() ?: continue
                    hits += hit
                    val tier = DiscoverMatching.autoPlayTier(entry, hit.second)
                    val qRank = searchQualityRank(hit.second, entry.title)
                    val t = System.currentTimeMillis()
                    if (tier <= 1 && firstCleanAt == null) firstCleanAt = t
                    if (tier == 0 && qRank == 0 && fourKAt == null) fourKAt = t
                    if (tier == 1 && firstTier1At == null) firstTier1At = t
                }
                sweepJob.cancel()
                if (generation != discoverPlayGeneration) return@launch

                val clean = hits
                    .filter { DiscoverMatching.autoPlayTier(entry, it.second) <= 1 }
                    .sortedWith(
                        compareBy<Pair<MainAPI, SearchResponse>> { searchQualityRank(it.second, entry.title) }
                            .thenBy { DiscoverMatching.autoPlayTier(entry, it.second) }
                            .thenBy { it.first.name },
                    )
                val probePool = clean.take(MAX_PARALLEL_PROBE)
                var winner: TvPlaybackSession? = null
                if (probePool.size >= 2) {
                    val resolved = coroutineScope {
                        probePool.map { (api, item) ->
                            async { resolveDiscoverCandidate(api, item, entry.posterUrl, graceMs = 1_500L, maxMs = 4_000L, peekM3u8 = true) }
                        }.awaitAll()
                    }.filterNotNull()
                    if (generation != discoverPlayGeneration) return@launch
                    winner = resolved
                        .filter { cand -> cand.session.links.any { !isCamLink(it) } }
                        .sortedWith(
                            compareBy<ProbedDiscoverCandidate, CandidateQualityProfile>(discoverCandidateComparator(qualityTarget)) { it.profile }
                                .thenBy { it.session.provider },
                        )
                        .firstOrNull()
                        ?.session
                }
                if (winner == null) {
                    val rest = if (probePool.size >= 2) clean.drop(probePool.size) else clean
                    for ((api, item) in rest) {
                        if (generation != discoverPlayGeneration) return@launch
                        val cand = resolveDiscoverCandidate(api, item, entry.posterUrl, graceMs = LINK_GRACE_MS, maxMs = 6_000L, peekM3u8 = false)
                        if (cand != null && cand.session.links.any { !isCamLink(it) }) {
                            winner = cand.session
                            break
                        }
                    }
                }
                if (generation != discoverPlayGeneration) return@launch
                if (winner != null) {
                    statusMessage = null
                    currentPlaylist = winner.allItems
                    playerSession = winner
                } else {
                    val camHits = hits
                        .filter {
                            DiscoverMatching.titleMatchRank(entry.title, it.second.name) == 0 &&
                                DiscoverMatching.isYearCompatible(entry.year, it.second.releaseYearOrNull())
                        }
                        .sortedWith(compareBy<Pair<MainAPI, SearchResponse>> { searchQualityRank(it.second, entry.title) }.thenBy { it.first.name })
                        .map { (api, item) -> TvDiscoverHit(api.name, item, DiscoverMatching.titleMatchRank(entry.title, item.name)) }
                    if (camHits.isNotEmpty()) {
                        pickedDiscover = entry
                        discoverHits.clear()
                        discoverHits.addAll(camHits)
                        discoverHitsLoading = false
                        discoverHitsPending = 0
                        discoverCamOnly = true
                    } else {
                        statusMessage = "No playable clean streams found for ${entry.title}."
                    }
                }
            } finally {
                if (generation == discoverPlayGeneration) {
                    activeDiscoverTarget = null
                    if (loadingPlayData == "discover:${entry.title}") {
                        loadingPlayData = null
                        loadingPlayLabel = null
                    }
                }
            }
        }
    }

    private data class ProbedDiscoverCandidate(
        val session: TvPlaybackSession,
        val profile: CandidateQualityProfile,
    )

    private suspend fun resolveDiscoverCandidate(
        api: MainAPI,
        item: SearchResponse,
        fallbackPoster: String?,
        graceMs: Long,
        maxMs: Long,
        peekM3u8: Boolean = false,
    ): ProbedDiscoverCandidate? {
        val resp = runCatching {
            withHardTimeout(scope, 6_000L) { api.load(item.url) }
        }.getOrNull() ?: return null
        if ((resp as? MovieLoadResponse)?.comingSoon == true) return null
        val playables = resp.playables(TvEpisodeLabels)
        val first = playables.firstOrNull() ?: return null
        val collected = collectPlayableLinks(api, first, graceMs = graceMs, maxMs = maxMs)
        if (collected.links.isEmpty()) return null
        val clean = collected.links.filter { !isCamLink(it) }
        val peekedHeights = if (peekM3u8 && clean.isNotEmpty()) {
            val targets = clean.filter { it.type == com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8 }.take(2)
            withTimeoutOrNull(1_400L) {
                coroutineScope {
                    targets.map { link -> async(Dispatchers.IO) { peekM3u8Heights(runtime.streamHttp, link, 1_200L) } }
                        .awaitAll()
                        .flatten()
                }
            }.orEmpty()
        } else emptyList()
        val profile = CandidateQualityProfile.from(collected.links, peekedHeights, collected.subtitles.size)
        val session = TvPlaybackSession(
            provider = api.name,
            loadUrl = item.url,
            showName = resp.name,
            posterUrl = resp.posterUrl ?: item.posterUrl ?: fallbackPoster,
            playable = first,
            allItems = playables,
            links = collected.links,
            subtitles = collected.subtitles,
            resumeMs = 0L,
        )
        return ProbedDiscoverCandidate(session, profile)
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
        discoverPlayJob?.cancel()
        discoverPlayJob = null
        discoverPlayGeneration++
        activeDiscoverTarget = null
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
        val ordered = synchronized(links) { orderLinksForDevice(links) }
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
            val fetched = coroutineScope {
                urls.map { u -> async(Dispatchers.IO) { runCatching { runtime.fetchRepository(u) }.getOrNull() } }
                    .awaitAll()
                    .filterNotNull()
            }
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
        val next = !storeState.settings.prefer1080pOnPhone
        updateStore { cur ->
            cur.copy(
                settings = cur.settings.copy(
                    prefer1080pOnPhone = next,
                    defaultQuality = if (next) QualityPreference.P1080.id else QualityPreference.HIGHEST.id,
                )
            )
        }
    }

    fun effectiveQualityPreference(): QualityPreference {
        val id = storeState.settings.defaultQuality
        if (id.isNotBlank()) return QualityPreference.fromId(id)
        return if (!isTvDevice && storeState.settings.prefer1080pOnPhone) QualityPreference.P1080 else QualityPreference.HIGHEST
    }

    fun updateDefaultQuality(pref: QualityPreference) {
        updateStore { cur ->
            cur.copy(
                settings = cur.settings.copy(
                    defaultQuality = pref.id,
                    prefer1080pOnPhone = pref != QualityPreference.HIGHEST,
                )
            )
        }
    }

    fun updateWatchPartyNickname(name: String) {
        updateStore { cur -> cur.copy(settings = cur.settings.copy(watchPartyNickname = name.take(28))) }
    }

    fun checkAppUpdates() {
        scope.launch {
            statusMessage = "Checking for Devuz updates..."
            val found = checkAndStageUpdate(manual = true)
            statusMessage = when {
                found == null -> "Devuz is up to date (${updateService.currentVersion})."
                stagedUpdate?.version == found.version -> "Devuz ${found.version} is ready to install."
                else -> "Update ${found.version} found — downloading in background…"
            }
        }
    }

    private suspend fun checkAndStageUpdate(manual: Boolean): AppRelease? {
        val candidates = runCatching { updateService.checkLatestReleases() }.getOrDefault(emptyList())
        val found = candidates.firstOrNull()
        updateCandidates = candidates
        availableUpdate = found
        if (found == null) {
            stagedUpdate = null
            stagedApkFile = null
            return null
        }
        if (manual) updateBannerDismissed = false
        if (stagedUpdate?.version == found.version && stagedApkFile?.isFile == true) return found
        stagedUpdate = null
        stagedApkFile = null
        startBackgroundApkStaging(found, candidates)
        return found
    }

    private fun startBackgroundApkStaging(release: AppRelease, candidates: List<AppRelease>) {
        if (updateStageJob?.isActive == true && updatingApp) return
        updateStageJob?.cancel()
        updatingApp = true
        updateStageJob = scope.launch {
            runCatching { updateService.stageWithFallback(candidates) }
                .onSuccess { apk ->
                    stagedApkFile = apk
                    stagedUpdate = release
                    updatingApp = false
                }
                .onFailure {
                    updatingApp = false
                }
        }
    }

    fun dismissUpdateBanner() {
        updateBannerDismissed = true
    }

    fun downloadAndLaunchUpdate(onReadyToInstall: (File) -> Unit) {
        val rel = availableUpdate ?: return
        stagedApkFile?.takeIf { stagedUpdate?.version == rel.version && it.isFile }?.let { cached ->
            onReadyToInstall(cached)
            return
        }
        val candidates = updateCandidates.ifEmpty { listOf(rel) }
        updatingApp = true
        statusMessage = "Downloading Devuz ${rel.version}..."
        scope.launch {
            runCatching { updateService.stageWithFallback(candidates) }
                .onSuccess { apk ->
                    stagedApkFile = apk
                    stagedUpdate = rel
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

    private fun updateStoreAsync(transform: (TvStateFile) -> TvStateFile) {
        scope.launch(Dispatchers.IO) {
            val updated = store.update(transform)
            withContext(Dispatchers.Main) { storeState = updated }
        }
    }

    private object TvEpisodeLabels : EpisodeLabels {
        override fun season(n: Int) = "S$n"
        override fun episode(n: Int) = "E$n"
    }

    internal fun orderLinksForDevice(links: List<ExtractorLink>): List<ExtractorLink> =
        orderedLinks(links, effectiveQualityPreference().target)

    internal companion object {
        const val LINK_GRACE_MS = 2_500L
        const val LINK_MAX_MS = 45_000L
        const val SEARCH_TIMEOUT_MS = 12_000L
        const val DISCOVER_STREAM_TIMEOUT_MS = 8_000L
        const val QUALITY_WINDOW_MS = 1_800L
        const val CAPPED_QUALITY_WINDOW_MS = 850L
        const val FOUR_K_GRACE_MS = 350L
        const val TIER0_GRACE_MS = 1_800L
        const val MAX_PARALLEL_PROBE = 5
        const val MAX_ENRICH_TITLES = 30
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
