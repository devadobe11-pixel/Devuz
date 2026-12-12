package seyir.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import seyir.app.data.AppSettings
import seyir.app.i18n.I18n
import seyir.app.tmdb.DiscoverEntry
import seyir.app.tmdb.TitleMeta
import seyir.app.tmdb.kindsFor
import seyir.core.DomainTracker
import seyir.core.withHardTimeout
import kotlin.coroutines.coroutineContext

/** Bir sağlayıcının arama sonuçları; [key] sağlayıcının sıra numarasıdır (adlar tekrar edebilir). */
data class SearchProviderResult(val key: Int, val provider: String, val items: List<SearchResponse>)

/** Sağlayıcının tekil eşleşen sonucu (Discover kaynak penceresinde gösterilir). */
data class DiscoverStreamHit(val provider: String, val item: SearchResponse, val matchRank: Int)

/** Arama ekranının durumu; detaya gidip dönünce kaybolmasın diye burada tutulur. */
class SearchState {
    var query by mutableStateOf("")
    var running by mutableStateOf(false)
    val results = mutableStateListOf<SearchProviderResult>()
    val failed = mutableStateListOf<Pair<String, String>>()
    var pending by mutableIntStateOf(0)

    /** Sonuç listesi her değiştiğinde artar; ekran sıralamayı yalnız buna bakarak yeniden hesaplar. */
    var revision by mutableIntStateOf(0)

    /** Aramanın yapılacağı sağlayıcıların adları; null hepsi demektir. */
    var providerFilter by mutableStateOf<Set<String>?>(null)

    var typeFilter by mutableStateOf(MediaTypeFilter.All)
    var searchedType by mutableStateOf(MediaTypeFilter.All)
    var genreFilter by mutableStateOf<String?>(null)
    var ratingFilter by mutableStateOf(RatingFilter.All)
    var sort by mutableStateOf(SearchSort.Relevance)

    /** Cached TMDB / Cinemeta metadata keyed by [metaKeyFor]. */
    val meta = mutableStateMapOf<String, TitleMeta>()
    var metaLoading by mutableStateOf(false)
    var metaRevision by mutableIntStateOf(0)

    val discover = mutableStateListOf<DiscoverEntry>()
    var discoverLoading by mutableStateOf(false)
    var discoverLoadingMore by mutableStateOf(false)
    var discoverHasMore by mutableStateOf(false)
    var discoverPage by mutableIntStateOf(1)
    var discoverRevision by mutableIntStateOf(0)

    var pickedDiscover by mutableStateOf<DiscoverEntry?>(null)
    val discoverStreams = mutableStateListOf<DiscoverStreamHit>()
    var discoverStreamsLoading by mutableStateOf(false)
    var discoverStreamsPending by mutableIntStateOf(0)
    var discoverCamOnly by mutableStateOf(false)
}

/** Etkin sağlayıcılarda paralel aramayı yürütür; durumu [state]'e yazar. */
class SearchService(
    private val scope: CoroutineScope,
    private val providers: () -> List<MainAPI>,
    private val settings: () -> AppSettings,
    private val health: HealthService,
    private val resolveMeta: suspend (title: String, year: Int?, typeName: String?) -> TitleMeta? = { _, _, _ -> null },
    private val discover: suspend (MediaTypeFilter, String?, RatingFilter, SearchSort, Int) -> List<DiscoverEntry> = { _, _, _, _, _ -> emptyList() },
) {
    val state = SearchState()

    private var searchJob: Job? = null
    private var metaJob: Job? = null
    private var discoverJob: Job? = null
    private var discoverStreamsJob: Job? = null
    private var searchGeneration = 0
    private var discoverGeneration = 0
    private var discoverStreamsGeneration = 0

    fun clear() {
        searchJob?.cancel()
        metaJob?.cancel()
        searchGeneration++
        state.query = ""
        state.results.clear()
        state.failed.clear()
        state.pending = 0
        state.running = false
        state.metaLoading = false
        state.revision++
    }

    fun refreshDiscover() {
        if (state.query.isNotEmpty()) return
        discoverJob?.cancel()
        val generation = ++discoverGeneration
        val typeFilter = state.typeFilter
        val genreFilter = state.genreFilter
        val ratingFilter = state.ratingFilter
        val sort = state.sort
        state.discoverPage = 1
        state.discoverHasMore = false
        state.discoverLoading = true
        state.discoverLoadingMore = false
        discoverJob = scope.launch {
            val entries = runCatching { discover(typeFilter, genreFilter, ratingFilter, sort, 1) }.getOrDefault(emptyList())
            if (generation != discoverGeneration || state.query.isNotEmpty()) return@launch
            state.discover.clear()
            state.discover.addAll(entries)
            state.discoverLoading = false
            state.discoverHasMore = entries.isNotEmpty()
            state.discoverRevision++
        }
    }

    fun loadMoreDiscover() {
        if (state.query.isNotEmpty() || state.discoverLoading || state.discoverLoadingMore || !state.discoverHasMore) return
        val generation = discoverGeneration
        val nextPage = state.discoverPage + 1
        val typeFilter = state.typeFilter
        val genreFilter = state.genreFilter
        val ratingFilter = state.ratingFilter
        val sort = state.sort
        state.discoverLoadingMore = true
        discoverJob = scope.launch {
            val entries = runCatching { discover(typeFilter, genreFilter, ratingFilter, sort, nextPage) }.getOrDefault(emptyList())
            if (generation != discoverGeneration || state.query.isNotEmpty()) return@launch
            val existing = state.discover.mapTo(HashSet()) { "${seyir.app.tmdb.normalizeTitle(it.title)}|${it.year ?: ""}" }
            val fresh = entries.filter { existing.add("${seyir.app.tmdb.normalizeTitle(it.title)}|${it.year ?: ""}") }
            state.discover.addAll(fresh)
            state.discoverPage = nextPage
            state.discoverHasMore = entries.isNotEmpty() && nextPage < 6
            state.discoverLoadingMore = false
            state.discoverRevision++
        }
    }

    fun closeDiscoverPicker() {
        discoverStreamsJob?.cancel()
        discoverStreamsGeneration++
        state.pickedDiscover = null
        state.discoverStreams.clear()
        state.discoverStreamsLoading = false
        state.discoverStreamsPending = 0
        state.discoverCamOnly = false
    }

    fun openDiscoverHits(entry: DiscoverEntry, hits: List<DiscoverStreamHit>, camOnly: Boolean = false) {
        discoverStreamsJob?.cancel()
        discoverStreamsGeneration++
        state.pickedDiscover = entry
        state.discoverStreams.clear()
        state.discoverStreams.addAll(hits)
        state.discoverStreamsLoading = false
        state.discoverStreamsPending = 0
        state.discoverCamOnly = camOnly
    }

    fun matchingProvidersForDiscover(entry: DiscoverEntry, excludeUnhealthy: Boolean = false): List<MainAPI> {
        val effectiveType = if (state.typeFilter != MediaTypeFilter.All) {
            state.typeFilter
        } else {
            when (entry.typeName) {
                "Movie", "AnimeMovie" -> MediaTypeFilter.Movies
                "TvSeries", "OVA", "AsianDrama" -> MediaTypeFilter.Series
                "Anime" -> MediaTypeFilter.Anime
                else -> MediaTypeFilter.All
            }
        }
        val filter = state.providerFilter
        val disabled = settings().disabledProviders
        val candidates = providers().filter { api ->
            api.name !in disabled &&
                (filter == null || api.name in filter) &&
                effectiveType.matchesProvider(api)
        }
        val filtered = if (excludeUnhealthy) {
            candidates.filter { health.records[it.name]?.ok != false }.ifEmpty { candidates }
        } else {
            candidates
        }
        return filtered.sortedBy { api ->
            when (health.records[api.name]?.ok) {
                true -> 0
                null -> 1
                false -> 2
            }
        }
    }

    /**
     * Discover'dan bir yapıma tıklandığında mevcut ızgarayı silmeden arka planda uygun türdeki
     * sağlıklı sağlayıcıları arar ve eşleşen kaynakları canlı olarak sıralar.
     */
    fun pickDiscoverTitle(entry: DiscoverEntry) {
        discoverStreamsJob?.cancel()
        val generation = ++discoverStreamsGeneration
        state.pickedDiscover = entry
        state.discoverStreams.clear()
        state.discoverStreamsLoading = true
        state.discoverCamOnly = false

        val apis = matchingProvidersForDiscover(entry)
        state.discoverStreamsPending = apis.size
        if (apis.isEmpty()) {
            state.discoverStreamsLoading = false
            return
        }

        discoverStreamsJob = scope.launch {
            val gate = Semaphore(12)
            coroutineScope {
                for (api in apis) {
                    launch {
                        val items = runCatching {
                            gate.withPermit {
                                withHardTimeout(scope, DISCOVER_STREAM_TIMEOUT_MS) { api.search(entry.title, 1)?.items.orEmpty() }
                            }
                        }.getOrDefault(emptyList())
                        if (generation != discoverStreamsGeneration) return@launch
                        val best = bestMatchForDiscover(entry, items)
                        if (best != null) {
                            val hit = DiscoverStreamHit(api.name, best, titleMatchRank(entry.title, best.name))
                            state.discoverStreams.add(hit)
                            state.discoverStreams.sortWith(
                                compareBy<DiscoverStreamHit> { seyir.app.ui.isCamSearchResponse(it.item, entry.title) }
                                    .thenBy { autoPlayTier(entry, it.item) }
                                    .thenBy { seyir.app.ui.searchQualityRank(it.item, entry.title) }
                                    .thenBy { it.matchRank }
                                    .thenBy { it.provider }
                            )
                            health.report(api.name, ok = true, source = HealthSource.SEARCH)
                        }
                        state.discoverStreamsPending--
                    }
                }
            }
            if (generation == discoverStreamsGeneration) state.discoverStreamsLoading = false
        }
    }

    /**
     * Bütün etkin sağlayıcılarda paralel arama; sonuçlar geldikçe listeye eklenir. Yeni arama
     * öncekini iptal eder; geç kalan eski sonuçlar nesil sayacıyla ayıklanır.
     */
    fun run(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        metaJob?.cancel()
        discoverJob?.cancel()
        val generation = ++searchGeneration
        state.query = q
        state.results.clear()
        state.revision++
        state.failed.clear()
        state.metaLoading = false
        state.discoverLoading = false
        val filter = state.providerFilter
        val typeFilter = state.typeFilter
        state.searchedType = typeFilter
        val disabled = settings().disabledProviders
        // Anahtar sağlayıcının listedeki sırasıdır: aynı adı taşıyan sağlayıcılar da ayrışır
        val apis = providers().withIndex().filter { (_, api) ->
            api.name !in disabled &&
                (filter == null || api.name in filter) &&
                typeFilter.matchesProvider(api)
        }.sortedBy { (_, api) ->
            when (health.records[api.name]?.ok) {
                true -> 0
                null -> 1
                false -> 2
            }
        }
        state.pending = apis.size
        state.running = true
        searchJob = scope.launch {
            val gate = Semaphore(16)
            coroutineScope {
                for ((index, api) in apis) {
                    launch {
                        val result = try {
                            Result.success(gate.withPermit {
                                withHardTimeout(scope, SEARCH_TIMEOUT_MS) { api.search(q, 1)?.items.orEmpty() }
                            })
                        } catch (e: TimeoutCancellationException) {
                            Result.failure(IllegalStateException(I18n.current.requestTimedOut((SEARCH_TIMEOUT_MS / 1000).toInt())))
                        } catch (e: CancellationException) {
                            // Gerçek iptal (yeni arama) yukarı taşınır; eklentinin kendi fırlattığı iptal hata sayılır
                            coroutineContext.ensureActive()
                            Result.failure(e)
                        } catch (e: Throwable) {
                            // Eklentiden gelen Error'lar (NoSuchMethodError vb.) da hata sonucu olur; kapsamı çökertmesin
                            Result.failure(e)
                        }
                        if (generation != searchGeneration) return@launch
                        result.onSuccess {
                            if (it.isNotEmpty()) {
                                state.results.add(SearchProviderResult(index, api.name, it))
                                state.revision++
                                health.report(api.name, ok = true, source = HealthSource.SEARCH)
                                if (state.ratingFilter != RatingFilter.All || state.genreFilter != null || state.sort == SearchSort.RatingDesc) {
                                    enrichMetadata(generation)
                                }
                            }
                        }.onFailure {
                            val message = it.message ?: it::class.simpleName.orEmpty()
                            state.failed.add(api.name to message)
                            health.report(api.name, ok = false, message = userMessage(it), source = HealthSource.SEARCH)
                        }
                        state.pending--
                    }
                }
            }
            if (generation == searchGeneration) {
                state.running = false
                enrichMetadata(generation)
            }
        }
    }

    /** Resolves ratings & genres lazily for unique returned titles (capped to keep external API calls light). */
    fun enrichMetadata(expectedGeneration: Int = searchGeneration) {
        val candidates = LinkedHashMap<String, Triple<String, Int?, String?>>()
        for (group in state.results.toList()) {
            for (item in group.items) {
                val typeName = item.type?.name
                if (kindsFor(typeName).isEmpty()) continue
                val year = item.releaseYearOrNull()
                val key = metaKeyFor(item.name, year, typeName)
                if (key !in state.meta && key !in candidates) {
                    candidates[key] = Triple(item.name, year, typeName)
                    if (candidates.size >= MAX_ENRICH_TITLES) break
                }
            }
            if (candidates.size >= MAX_ENRICH_TITLES) break
        }
        if (candidates.isEmpty()) return
        if (metaJob?.isActive == true && state.metaLoading) return
        metaJob?.cancel()
        state.metaLoading = true
        metaJob = scope.launch {
            val gate = Semaphore(4)
            try {
                coroutineScope {
                    for ((key, target) in candidates) {
                        launch {
                            val found = runCatching {
                                gate.withPermit { resolveMeta(target.first, target.second, target.third) }
                            }.getOrNull()
                            if (expectedGeneration != searchGeneration) return@launch
                            if (found != null) {
                                state.meta[key] = found
                                val titleKey = titleMetaKeyFor(target.first)
                                if (titleKey !in state.meta) state.meta[titleKey] = found
                                state.metaRevision++
                            }
                        }
                    }
                }
            } finally {
                if (expectedGeneration == searchGeneration) state.metaLoading = false
            }
        }
    }

    companion object {
        /** Bir sağlayıcının aramasına tanınan en uzun süre; aşılırsa sağlayıcı yanıt vermedi sayılır. */
        private const val SEARCH_TIMEOUT_MS = 12_000L
        private const val DISCOVER_STREAM_TIMEOUT_MS = 8_000L
        private const val MAX_ENRICH_TITLES = 40

        internal fun isYearCompatible(expected: Int?, actual: Int?): Boolean =
            seyir.shared.DiscoverMatching.isYearCompatible(expected, actual)

        internal fun autoPlayTier(entry: DiscoverEntry, item: SearchResponse): Int =
            seyir.shared.DiscoverMatching.autoPlayTier(entry, item)

        internal fun bestMatchForDiscover(entry: DiscoverEntry, items: List<SearchResponse>): SearchResponse? =
            seyir.shared.DiscoverMatching.bestMatchForDiscover(entry, items)

        internal fun titleMatchRank(target: String, candidate: String): Int =
            seyir.shared.DiscoverMatching.titleMatchRank(target, candidate)
    }
}
