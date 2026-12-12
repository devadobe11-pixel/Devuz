package seyir.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import seyir.app.GroupEntry
import seyir.app.SearchProviderResult
import seyir.app.TitleGroup
import seyir.app.groupByTitle
import seyir.app.yearFromTitle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import seyir.app.AppController
import seyir.app.MediaTypeFilter
import seyir.app.RatingFilter
import seyir.app.Screen
import seyir.app.SearchSort
import seyir.app.availableGenres
import seyir.app.i18n.LocalStrings
import seyir.app.lookupMeta
import seyir.app.matchesGenre
import seyir.app.metaKeyFor
import seyir.app.releaseYearOrNull
import seyir.app.titleMetaKeyFor
import seyir.app.tmdb.DiscoverEntry
import seyir.app.tmdb.TitleMeta

@Composable
fun SearchScreen(controller: AppController) {
    val t = LocalStrings.current
    val state = controller.search.state
    var text by remember { mutableStateOf(state.query) }
    var showFailures by remember { mutableStateOf(false) }
    var filtersOpen by remember { mutableStateOf(false) }
    val grouped = controller.settings.groupSearchByTitle
    val focus = remember { FocusRequester() }
    LaunchedEffect(controller.searchFocusTick) { focus.requestFocus() }
    LaunchedEffect(state.query) { text = state.query }
    LaunchedEffect(
        state.query,
        state.typeFilter,
        state.genreFilter,
        state.ratingFilter,
        state.sort,
        controller.providers.size,
    ) {
        if (state.query.isEmpty()) controller.search.refreshDiscover()
        else if (state.ratingFilter != RatingFilter.All || state.genreFilter != null || state.sort == SearchSort.RatingDesc) {
            controller.search.enrichMetadata()
        }
    }

    val comedyTabActive = state.typeFilter == MediaTypeFilter.All && state.genreFilter.equals("Comedy", ignoreCase = true)
    val activeFilterCount = (if (state.genreFilter != null && !comedyTabActive) 1 else 0) +
        (if (state.ratingFilter != RatingFilter.All) 1 else 0) +
        (if (state.sort != SearchSort.Relevance) 1 else 0) +
        (if (state.providerFilter != null) 1 else 0)

    Column(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                when {
                    filtersOpen -> { filtersOpen = false; true }
                    state.query.isNotEmpty() -> { text = ""; controller.search.clear(); true }
                    else -> false
                }
            } else false
        },
    ) {
        val filter = state.providerFilter
        val searched = controller.enabledProviders.count {
            (filter == null || it.name in filter) && state.typeFilter.matchesProvider(it)
        }
        ScreenHeader(t.navSearch, if (filter == null && state.typeFilter == MediaTypeFilter.All) t.searchScopeAll(searched) else t.searchScopeSome(searched))
        Row(
            Modifier.padding(horizontal = PageGutter).widthIn(max = 1120.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SeyirTextField(
                value = text,
                onValueChange = {
                    text = it
                    if (it.isBlank() && state.query.isNotEmpty()) controller.search.clear()
                },
                modifier = Modifier.weight(1f),
                placeholder = t.searchPlaceholder,
                leadingIcon = Icons.Rounded.Search,
                large = true,
                focusRequester = focus,
                onSubmit = { controller.search.run(text) },
            )
            Spacer(Modifier.width(10.dp))
            FiltersToggleButton(
                label = if (activeFilterCount > 0) t.filtersCount(activeFilterCount) else t.filtersLabel,
                active = activeFilterCount > 0,
                open = filtersOpen,
                onClick = { filtersOpen = !filtersOpen },
            )
        }

        val genres = remember(state.metaRevision, state.discoverRevision) {
            availableGenres(state.meta.values, state.discover.flatMap { it.genres })
        }
        val providerTypes = remember(controller.providers) {
            controller.providers.associate { it.name to it.supportedTypes.map { st -> st.name }.toSet() }
        }
        Row(
            Modifier.padding(start = PageGutter, end = PageGutter, top = 12.dp)
                .widthIn(max = 1120.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchTypeStrip(
                selected = state.typeFilter,
                comedySelected = comedyTabActive,
                modifier = Modifier.weight(1f),
                onTypeChanged = { next ->
                    val needResearch = state.query.isNotEmpty() && state.searchedType != MediaTypeFilter.All && state.searchedType != next
                    if (state.genreFilter.equals("Comedy", ignoreCase = true)) state.genreFilter = null
                    state.typeFilter = next
                    if (needResearch) controller.search.run(state.query)
                },
                onToggleComedy = {
                    if (comedyTabActive) {
                        state.genreFilter = null
                    } else {
                        val needResearch = state.query.isNotEmpty() && state.searchedType != MediaTypeFilter.All
                        state.typeFilter = MediaTypeFilter.All
                        state.genreFilter = "Comedy"
                        if (needResearch) controller.search.run(state.query)
                    }
                },
            )
            if (state.query.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                GroupToggle(grouped) { on -> controller.updateSettings { it.copy(groupSearchByTitle = on) } }
            }
        }

        AnimatedVisibility(visible = filtersOpen) {
            SearchFilterDrawer(
                controller = controller,
                genres = genres,
                onProvidersChanged = { if (state.query.isNotEmpty()) controller.search.run(state.query) },
                onReset = {
                    state.genreFilter = null
                    state.ratingFilter = RatingFilter.All
                    state.sort = SearchSort.Relevance
                    if (state.providerFilter != null) {
                        state.providerFilter = null
                        if (state.query.isNotEmpty()) controller.search.run(state.query)
                    }
                },
                onDone = { filtersOpen = false },
            )
        }

        if (state.query.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.running) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = SeyirColors.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        t.searchWaiting(state.pending, state.results.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = SeyirColors.textMuted,
                    )
                } else {
                    Text(
                        t.searchSummary(state.query, state.results.sumOf { it.items.size }, state.results.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = SeyirColors.textMuted,
                    )
                }
                if (state.metaLoading && (state.ratingFilter != RatingFilter.All || state.genreFilter != null || state.sort == SearchSort.RatingDesc)) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.8.dp, color = SeyirColors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text(t.fetchingRatings, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
                }
                if (state.failed.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    TextLink(if (showFailures) t.hideErrors else t.providersFailed(state.failed.size)) {
                        showFailures = !showFailures
                    }
                }
                Spacer(Modifier.weight(1f))
                if (state.ratingFilter != RatingFilter.All) {
                    Text(
                        t.unratedFallbackNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = SeyirColors.textMuted,
                    )
                }
            }
            if (showFailures) {
                Column(Modifier.padding(horizontal = PageGutter, vertical = 6.dp).widthIn(max = 880.dp)) {
                    state.failed.forEach { (name, message) ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(name, Modifier.width(150.dp), style = MaterialTheme.typography.labelMedium, color = SeyirColors.textSecondary)
                            Text(
                                message.take(160),
                                style = MaterialTheme.typography.labelMedium,
                                color = SeyirColors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        when {
            state.query.isEmpty() -> DiscoverSection(
                controller = controller,
                onAutoPlay = { entry ->
                    val p = entry.provider
                    val u = entry.url
                    if (p != null && u != null) {
                        controller.playback.playDirect(Screen.Detail(p, u, entry.title, entry.posterUrl))
                    } else {
                        controller.playback.playFromDiscover(entry)
                    }
                },
                onPickProviders = { entry ->
                    val p = entry.provider
                    val u = entry.url
                    if (p != null && u != null) {
                        controller.navigator.open(Screen.Detail(p, u, entry.title, entry.posterUrl))
                    } else {
                        controller.search.pickDiscoverTitle(entry)
                    }
                },
                onResetFilters = {
                    state.typeFilter = MediaTypeFilter.All
                    state.genreFilter = null
                    state.ratingFilter = RatingFilter.All
                    state.sort = SearchSort.Relevance
                },
            )
            state.results.isEmpty() && state.running -> CenteredLoading(t.searching)
            state.results.isEmpty() -> EmptyPanel(
                t.noResults,
                t.noResultsHint,
                Icons.Rounded.SearchOff,
            )
            else -> Box(Modifier.fillMaxSize().clipToBounds()) {
                val filtered = remember(
                    state.query,
                    state.revision,
                    state.metaRevision,
                    state.typeFilter,
                    state.genreFilter,
                    state.ratingFilter,
                    state.sort,
                ) {
                    rankAndFilterResults(
                        query = state.query,
                        results = state.results.toList(),
                        typeFilter = state.typeFilter,
                        genreFilter = state.genreFilter,
                        ratingFilter = state.ratingFilter,
                        sort = state.sort,
                        meta = state.meta,
                        providerTypes = providerTypes,
                    )
                }
                if (filtered.isEmpty()) {
                    StatePanel(
                        Icons.Rounded.SearchOff,
                        t.noFilteredResults,
                        t.noResultsHint,
                    ) {
                        SeyirButton(t.resetFilters, {
                            val needResearch = state.searchedType != MediaTypeFilter.All
                            state.typeFilter = MediaTypeFilter.All
                            state.genreFilter = null
                            state.ratingFilter = RatingFilter.All
                            state.sort = SearchSort.Relevance
                            if (needResearch) controller.search.run(state.query)
                        })
                    }
                } else if (grouped) {
                    val groups = remember(filtered, state.metaRevision, state.sort, state.query) {
                        val raw = groupByTitle(filtered.map { it.provider to it.items }, { it.name }, { it.releaseYear() })
                        when (state.sort) {
                            SearchSort.Relevance -> raw.sortedWith(compareBy({ matchRank(state.query, it.primary.title) }, { -it.providers.size }))
                            SearchSort.RatingDesc -> raw.sortedWith(compareByDescending<TitleGroup<SearchResponse>> { g ->
                                val item = g.primary.item
                                lookupMeta(state.meta, item.name, g.year ?: item.releaseYear(), item.type?.name)?.rating ?: -1.0
                            }.thenBy { matchRank(state.query, it.primary.title) })
                            SearchSort.YearDesc -> raw.sortedWith(compareByDescending<TitleGroup<SearchResponse>> { it.year ?: Int.MIN_VALUE }
                                .thenBy { matchRank(state.query, it.primary.title) })
                            SearchSort.YearAsc -> raw.sortedWith(compareBy<TitleGroup<SearchResponse>> { it.year ?: Int.MAX_VALUE }
                                .thenBy { matchRank(state.query, it.primary.title) })
                        }
                    }
                    GroupedResults(
                        groups = groups,
                        metaFor = { item -> lookupMeta(state.meta, item.name, item.releaseYear(), item.type?.name) },
                        onPlay = { entry -> controller.quickPlay(Screen.Detail(entry.provider, entry.item.url, entry.item.name, entry.item.posterUrl)) },
                        busyUrl = controller.quickPlaying,
                    ) { entry ->
                        controller.navigator.open(Screen.Detail(entry.provider, entry.item.url, entry.item.name, entry.item.posterUrl))
                    }
                } else {
                    val listState = rememberLazyListState()
                    // Yeni gelen sonuç başa sıralanınca liste kaymasın: kullanıcı en üstteyse üstte kalır
                    LaunchedEffect(filtered.firstOrNull()?.key) {
                        if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0)
                    }
                    LazyColumn(Modifier.fillMaxSize(), state = listState) {
                        // Anahtar sağlayıcı sırasıdır: aynı adı taşıyan iki sağlayıcı Compose'u çökertmesin
                        items(filtered, key = { it.key }) { (_, provider, results) ->
                            PosterRow(
                                provider,
                                results,
                                caption = t.resultsCount(results.size),
                                subtitleOf = { item -> searchCardSubtitle(item, item.releaseYear(), lookupMeta(state.meta, item.name, item.releaseYear(), item.type?.name)) },
                                onPlay = { item -> controller.quickPlay(Screen.Detail(provider, item.url, item.name, item.posterUrl)) },
                                busyUrl = controller.quickPlaying,
                            ) { item ->
                                controller.navigator.open(Screen.Detail(provider, item.url, item.name, item.posterUrl))
                            }
                        }
                        item { Spacer(Modifier.height(48.dp)) }
                    }
                    ScrollBar(listState)
                }
            }
        }
        DiscoverStreamsDialog(
            controller = controller,
            onFallbackSearch = { entry ->
                val seeded = TitleMeta(entry.rating, entry.genres, entry.year)
                state.meta[metaKeyFor(entry.title, entry.year, entry.typeName)] = seeded
                state.meta[titleMetaKeyFor(entry.title)] = seeded
                controller.search.closeDiscoverPicker()
                text = entry.title
                controller.search.run(entry.title)
            },
        )
    }
}

/** Sonuçtaki yapımın yılı: türün kendi alanından, yoksa başlıktaki "(2019)" ekinden. */
private fun SearchResponse.releaseYear(): Int? =
    (this as? MovieSearchResponse)?.year ?: (this as? TvSeriesSearchResponse)?.year ?: yearFromTitle(name)

/** "Başlığa göre grupla" anahtarı. */
@Composable
private fun GroupToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalStrings.current
    val shape = RoundedCornerShape(6.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.clip(shape)
            .focusRing(interaction, shape)
            .toggleable(checked, interaction, indication = null, role = Role.Switch, onValueChange = onChange)
    ) {
        Chip(t.groupByTitle, highlighted = checked)
    }
}

/** Aynı başlığı bulan sağlayıcıların tek kartta toplandığı ızgara. */
@Composable
private fun GroupedResults(
    groups: List<TitleGroup<SearchResponse>>,
    metaFor: (SearchResponse) -> TitleMeta?,
    onPlay: (GroupEntry<SearchResponse>) -> Unit,
    busyUrl: String?,
    onOpen: (GroupEntry<SearchResponse>) -> Unit,
) {
    val gridState = rememberLazyGridState()
    // Aynı anahtar çıkarsa (ör. adı boş yapımlar) sıra numarası eklenir; Compose çökmesin
    val keys = remember(groups) {
        val seen = HashMap<String, Int>()
        groups.map { g ->
            val base = "${g.key}|${g.year}|${g.primary.provider}|${g.primary.item.url}"
            val n = seen.merge(base, 1, Int::plus)!!
            if (n == 1) base else "$base#$n"
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        LazyVerticalGrid(
            GridCells.FixedSize(160.dp),
            Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 14.dp, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(groups, key = { index, _ -> keys[index] }) { _, group ->
                val item = group.primary.item
                GroupedResultCard(group, metaFor(item), onPlay, busyUrl, onOpen)
            }
        }
        ScrollBar(gridState)
    }
}

/**
 * Birleşik sonuç kartı: tıklanınca en iyi sağlayıcıdaki yapım açılır; altındaki satırdan
 * (birden çok sağlayıcı varsa) başka bir sağlayıcı seçilir.
 */
@Composable
private fun GroupedResultCard(
    group: TitleGroup<SearchResponse>,
    meta: TitleMeta?,
    onPlay: (GroupEntry<SearchResponse>) -> Unit,
    busyUrl: String?,
    onOpen: (GroupEntry<SearchResponse>) -> Unit,
) {
    val t = LocalStrings.current
    val primary = group.primary
    var menuOpen by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    Column(Modifier.width(160.dp)) {
        PosterCard(
            title = primary.item.name,
            posterUrl = primary.item.posterUrl,
            subtitle = searchCardSubtitle(primary.item, group.year, meta),
            posterHeaders = primary.item.posterHeaders,
            onPlay = { onPlay(primary) },
            playBusy = busyUrl == primary.item.url,
            onClick = { onOpen(primary) },
        )
        Spacer(Modifier.height(4.dp))
        val providerNames = group.providers.joinToString(" · ")
        if (group.entries.size < 2) {
            Text(providerNames, style = MaterialTheme.typography.labelSmall, color = SeyirColors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Box {
                Row(
                    Modifier.fillMaxWidth().clip(shape)
                        .focusRing(interaction, shape)
                        .clickable(interaction, indication = null, role = Role.DropdownList) { menuOpen = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        providerNames,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = SeyirColors.accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(Icons.Rounded.ExpandMore, t.chooseProvider, Modifier.size(16.dp), tint = SeyirColors.textMuted)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    shape = RoundedCornerShape(12.dp),
                    containerColor = SeyirColors.surfaceHigh,
                    border = BorderStroke(1.dp, SeyirColors.hairline),
                ) {
                    group.entries.forEach { entry ->
                        DropdownMenuItem(
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(entry.provider, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        entry.item.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SeyirColors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 240.dp),
                                    )
                                }
                            },
                            onClick = { menuOpen = false; onOpen(entry) },
                        )
                    }
                }
            }
        }
    }
}

/** Sorgu ile ada göre eşleşme derecesi: tam (0), başlangıç (1), içerir (2), diğer (3). */
private fun matchRank(query: String, name: String): Int {
    val q = query.trim().lowercase()
    val n = displayTitle(name).trim().lowercase()
    return when {
        n == q -> 0
        n.startsWith(q) -> 1
        n.contains(q) -> 2
        else -> 3
    }
}

@Composable
private fun DiscoverSection(
    controller: AppController,
    onAutoPlay: (DiscoverEntry) -> Unit,
    onPickProviders: (DiscoverEntry) -> Unit,
    onResetFilters: () -> Unit,
) {
    val t = LocalStrings.current
    val state = controller.search.state
    val items = state.discover.toList()
    when {
        state.discoverLoading && items.isEmpty() -> CenteredLoading(t.discoverLoading)
        items.isEmpty() -> StatePanel(Icons.Rounded.SearchOff, t.noFilteredResults, t.noResultsHint) {
            SeyirButton(t.resetFilters, onResetFilters)
        }
        else -> Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    t.discoverSubtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = SeyirColors.textMuted,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.discoverLoading) {
                    Spacer(Modifier.width(10.dp))
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = SeyirColors.accent)
                }
            }
            val gridState = rememberLazyGridState()
            Box(Modifier.fillMaxSize().clipToBounds()) {
                LazyVerticalGrid(
                    GridCells.FixedSize(160.dp),
                    Modifier.fillMaxSize(),
                    state = gridState,
                    contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 14.dp, bottom = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    itemsIndexed(items, key = { idx, e -> "$idx|${e.title}|${e.year}|${e.url}" }) { _, entry ->
                        val sub = listOfNotNull(
                            typeLabel(entry.typeName),
                            entry.year?.toString(),
                            entry.rating?.let { "★ ${formatScore(it)}" },
                            entry.provider,
                        ).joinToString(" · ").ifEmpty { null }
                        PosterCard(
                            title = entry.title,
                            posterUrl = entry.posterUrl,
                            subtitle = sub,
                            posterHeaders = entry.posterHeaders,
                            onPlay = { onPickProviders(entry) },
                            playBusy = entry.url != null && controller.quickPlaying == entry.url,
                            playIcon = Icons.Rounded.Dns,
                            playLabel = t.chooseProviderTooltip,
                            onClick = { onAutoPlay(entry) },
                        )
                    }
                    if (state.discoverHasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                                SeyirButton(
                                    t.loadMore,
                                    { controller.search.loadMoreDiscover() },
                                    busy = state.discoverLoadingMore,
                                )
                            }
                        }
                    }
                }
                ScrollBar(gridState)
            }
        }
    }
}

private fun searchCardSubtitle(item: SearchResponse, year: Int?, meta: TitleMeta?): String? =
    listOfNotNull(
        typeLabel(item.type?.name),
        (year ?: meta?.year)?.toString(),
        meta?.rating?.let { "★ ${formatScore(it)}" },
    ).joinToString(" · ").ifEmpty { null }

private fun mediaTypeLabel(type: MediaTypeFilter, t: seyir.app.i18n.UiStrings): String = when (type) {
    MediaTypeFilter.All -> t.all
    MediaTypeFilter.Movies -> t.typeMovie
    MediaTypeFilter.Series -> t.typeSeries
    MediaTypeFilter.Anime -> t.typeAnime
}

private fun ratingFilterLabel(filter: RatingFilter, t: seyir.app.i18n.UiStrings): String = when (filter) {
    RatingFilter.All -> t.allRatings
    RatingFilter.SixPlus -> "★ 6+"
    RatingFilter.SevenPlus -> "★ 7+"
    RatingFilter.SevenToEight -> "★ 7–8"
    RatingFilter.EightToNine -> "★ 8–9"
    RatingFilter.EightPlus -> "★ 8+"
    RatingFilter.NinePlus -> "★ 9+"
}

private fun sortLabel(sort: SearchSort, t: seyir.app.i18n.UiStrings): String = when (sort) {
    SearchSort.Relevance -> t.sortRelevance
    SearchSort.RatingDesc -> t.sortRating
    SearchSort.YearDesc -> t.sortYearDesc
    SearchSort.YearAsc -> t.sortYearAsc
}

@Composable
private fun SearchTypeStrip(
    selected: MediaTypeFilter,
    comedySelected: Boolean,
    modifier: Modifier = Modifier,
    onTypeChanged: (MediaTypeFilter) -> Unit,
    onToggleComedy: () -> Unit,
) {
    val t = LocalStrings.current
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MediaTypeFilter.entries.forEach { entry ->
            val shape = RoundedCornerShape(6.dp)
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.clip(shape)
                    .focusRing(interaction, shape)
                    .clickable(interaction, indication = null, role = Role.Tab) { onTypeChanged(entry) },
            ) {
                Chip(mediaTypeLabel(entry, t), highlighted = !comedySelected && selected == entry)
            }
        }
        val comedyShape = RoundedCornerShape(6.dp)
        val comedyInteraction = remember { MutableInteractionSource() }
        Box(
            Modifier.clip(comedyShape)
                .focusRing(comedyInteraction, comedyShape)
                .clickable(comedyInteraction, indication = null, role = Role.Switch) { onToggleComedy() },
        ) {
            Chip(t.typeComedy, highlighted = comedySelected)
        }
    }
}

@Composable
private fun FiltersToggleButton(
    label: String,
    active: Boolean,
    open: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.height(56.dp).clip(shape)
            .background(if (active || open) SeyirColors.accent.copy(alpha = 0.16f) else SeyirColors.surface)
            .border(1.dp, if (active || open) SeyirColors.accent.copy(alpha = 0.45f) else SeyirColors.hairline, shape)
            .focusRing(interaction, shape)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Rounded.Tune,
            null,
            Modifier.size(18.dp),
            tint = if (active || open) SeyirColors.accent else SeyirColors.textMuted,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (active || open) SeyirColors.accent else SeyirColors.textSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SearchFilterDrawer(
    controller: AppController,
    genres: List<String>,
    onProvidersChanged: () -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    val t = LocalStrings.current
    val state = controller.search.state
    val shape = RoundedCornerShape(14.dp)
    val drawerRatings = remember {
        listOf(RatingFilter.All, RatingFilter.SevenPlus, RatingFilter.EightToNine, RatingFilter.EightPlus, RatingFilter.NinePlus)
    }
    Column(
        Modifier.padding(start = PageGutter, end = PageGutter, top = 12.dp)
            .widthIn(max = 1120.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(SeyirColors.surface)
            .border(1.dp, SeyirColors.hairline, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t.filterRating, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
            drawerRatings.forEach { bracket ->
                val cShape = RoundedCornerShape(6.dp)
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier.clip(cShape)
                        .focusRing(interaction, cShape)
                        .clickable(interaction, indication = null, role = Role.Tab) { state.ratingFilter = bracket },
                ) {
                    Chip(ratingFilterLabel(bracket, t), highlighted = state.ratingFilter == bracket)
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(t.filterGenre, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
            FilterDropdownPill(
                label = state.genreFilter ?: t.allGenres,
                highlighted = state.genreFilter != null,
                options = listOf<String?>(null) + genres,
                optionLabel = { it ?: t.allGenres },
                selected = state.genreFilter,
                onSelect = { state.genreFilter = it },
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t.filterSort, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
                SearchSort.entries.forEach { sortOption ->
                    val cShape = RoundedCornerShape(6.dp)
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        Modifier.clip(cShape)
                            .focusRing(interaction, cShape)
                            .clickable(interaction, indication = null, role = Role.Tab) { state.sort = sortOption },
                    ) {
                        Chip(sortLabel(sortOption, t), highlighted = state.sort == sortOption)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Text(t.filterProviders, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
                ProviderFilter(controller, compact = true, onChanged = onProvidersChanged)
            }
            TextLink(t.resetFilters, onReset)
            Spacer(Modifier.width(4.dp))
            SeyirButton(t.done, onDone, kind = ButtonKind.Primary)
        }
    }
}

@Composable
private fun DiscoverStreamsDialog(
    controller: AppController,
    onFallbackSearch: (DiscoverEntry) -> Unit,
) {
    val entry = controller.search.state.pickedDiscover ?: return
    val t = LocalStrings.current
    val state = controller.search.state
    val hits = state.discoverStreams.toList()
    val openedAt = remember(entry) { System.currentTimeMillis() }

    Dialog(
        onDismissRequest = { if (System.currentTimeMillis() - openedAt >= 200L) controller.search.closeDiscoverPicker() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.width(620.dp)
                .shadow(32.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(SeyirColors.surface)
                .border(1.dp, SeyirColors.hairline, shape),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(
                        typeLabel(entry.typeName),
                        entry.year?.toString(),
                        entry.rating?.let { "★ ${formatScore(it)}" },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, style = MaterialTheme.typography.labelMedium, color = SeyirColors.textMuted)
                    }
                }
                Spacer(Modifier.width(12.dp))
                val closeShape = RoundedCornerShape(8.dp)
                Box(
                    Modifier.size(34.dp).clip(closeShape)
                        .clickable { controller.search.closeDiscoverPicker() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, t.close, Modifier.size(18.dp), tint = SeyirColors.textSecondary)
                }
            }
            HorizontalDivider(color = SeyirColors.hairline)

            if (state.discoverCamOnly) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(SeyirColors.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(t.camOnlyNotice, style = MaterialTheme.typography.labelMedium, color = SeyirColors.accent)
                }
            }
            if (state.discoverStreamsLoading) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = SeyirColors.accent)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${t.findingStreams} (${state.discoverStreamsPending})",
                        style = MaterialTheme.typography.labelMedium,
                        color = SeyirColors.textMuted,
                    )
                }
            }

            when {
                hits.isEmpty() && !state.discoverStreamsLoading -> Column(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(t.noStreamsMatched, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textMuted)
                    SeyirButton(t.searchAllProvidersHint, { onFallbackSearch(entry) }, kind = ButtonKind.Secondary)
                }
                else -> LazyColumn(
                    Modifier.fillMaxWidth().padding(vertical = 6.dp).height(340.dp),
                ) {
                    items(hits, key = { "${it.provider}|${it.item.url}" }) { hit ->
                        val rowShape = RoundedCornerShape(10.dp)
                        val detail = Screen.Detail(hit.provider, hit.item.url, hit.item.name, hit.item.posterUrl ?: entry.posterUrl)
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 4.dp)
                                .clip(rowShape)
                                .background(SeyirColors.surfaceHigh)
                                .clickable {
                                    controller.search.closeDiscoverPicker()
                                    controller.navigator.open(detail)
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val badge = searchQualityBadge(hit.item, entry.title)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(hit.provider, style = MaterialTheme.typography.labelLarge, color = SeyirColors.accent)
                                    if (badge != null) {
                                        Text(
                                            badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (badge == "CAM") SeyirColors.textMuted else Color(0xFF4ADE80),
                                        )
                                    }
                                }
                                val sub = listOfNotNull(hit.item.name, hit.item.releaseYearOrNull()?.toString()).joinToString(" · ")
                                Text(sub, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(10.dp))
                            SeyirButton(
                                text = t.play,
                                onClick = {
                                    controller.search.closeDiscoverPicker()
                                    controller.playback.playDirect(detail)
                                },
                                kind = ButtonKind.Primary,
                                icon = Icons.Rounded.PlayArrow,
                                busy = controller.quickPlaying == hit.item.url,
                            )
                        }
                    }
                }
            }

            if (hits.isNotEmpty()) {
                HorizontalDivider(color = SeyirColors.hairline)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextLink(t.searchAllProvidersHint) { onFallbackSearch(entry) }
                    SeyirButton(t.close, { controller.search.closeDiscoverPicker() }, kind = ButtonKind.Quiet)
                }
            }
        }
    }
}

@Composable
private fun <T> FilterDropdownPill(
    label: String,
    highlighted: Boolean,
    options: List<T>,
    optionLabel: (T) -> String,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(6.dp)
    Box {
        Row(
            Modifier.clip(shape)
                .background(if (highlighted) SeyirColors.accent.copy(alpha = 0.16f) else SeyirColors.surfaceHigh)
                .focusRing(interaction, shape)
                .clickable(interaction, indication = null, role = Role.DropdownList) { open = true }
                .padding(start = 10.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) SeyirColors.accent else SeyirColors.textSecondary,
                maxLines = 1,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                Icons.Rounded.ExpandMore,
                null,
                Modifier.size(14.dp),
                tint = if (highlighted) SeyirColors.accent else SeyirColors.textMuted,
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(12.dp),
            containerColor = SeyirColors.surfaceHigh,
            border = BorderStroke(1.dp, SeyirColors.hairline),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option), style = MaterialTheme.typography.labelLarge) },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Rounded.Check, null, tint = SeyirColors.accent, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = { open = false; onSelect(option) },
                )
            }
        }
    }
}

/**
 * Filtrelenmiş ve seçilen ölçüte göre sıralanmış sağlayıcı sonuçlarını döndürür.
 */
internal fun rankAndFilterResults(
    query: String,
    results: List<SearchProviderResult>,
    typeFilter: MediaTypeFilter,
    genreFilter: String?,
    ratingFilter: RatingFilter,
    sort: SearchSort,
    meta: Map<String, TitleMeta>,
    providerTypes: Map<String, Set<String>>,
): List<SearchProviderResult> {
    fun metaOf(item: SearchResponse): TitleMeta? =
        lookupMeta(meta, item.name, item.releaseYearOrNull(), item.type?.name)

    return results.mapNotNull { result ->
        val fallbackTypes = providerTypes[result.provider].orEmpty()
        val matching = result.items.distinctBy { it.url }.filter { item ->
            val m = metaOf(item)
            typeFilter.matchesItem(item, fallbackTypes) &&
                m.matchesGenre(genreFilter) &&
                ratingFilter.matches(m?.rating, includeUnrated = true)
        }
        if (matching.isEmpty()) return@mapNotNull null
        val sorted = when (sort) {
            SearchSort.Relevance -> matching.sortedWith(
                compareBy<SearchResponse> { if (ratingFilter != RatingFilter.All && metaOf(it)?.rating == null) 1 else 0 }
                    .thenBy { matchRank(query, it.name) },
            )
            SearchSort.RatingDesc -> matching.sortedWith(
                compareByDescending<SearchResponse> { metaOf(it)?.rating ?: -1.0 }
                    .thenBy { matchRank(query, it.name) },
            )
            SearchSort.YearDesc -> matching.sortedWith(
                compareBy<SearchResponse> { if (ratingFilter != RatingFilter.All && metaOf(it)?.rating == null) 1 else 0 }
                    .thenByDescending { it.releaseYearOrNull() ?: metaOf(it)?.year ?: Int.MIN_VALUE }
                    .thenBy { matchRank(query, it.name) },
            )
            SearchSort.YearAsc -> matching.sortedWith(
                compareBy<SearchResponse> { if (ratingFilter != RatingFilter.All && metaOf(it)?.rating == null) 1 else 0 }
                    .thenBy { it.releaseYearOrNull() ?: metaOf(it)?.year ?: Int.MAX_VALUE }
                    .thenBy { matchRank(query, it.name) },
            )
        }
        result.copy(items = sorted)
    }.sortedWith(
        when (sort) {
            SearchSort.Relevance -> compareBy<SearchProviderResult>(
                { res -> if (ratingFilter != RatingFilter.All && res.items.none { metaOf(it)?.rating != null }) 1 else 0 },
                { it.items.minOfOrNull { item -> matchRank(query, item.name) } ?: 3 },
                { -it.items.size },
                { it.key },
            )
            SearchSort.RatingDesc -> compareByDescending<SearchProviderResult> { res ->
                res.items.maxOfOrNull { metaOf(it)?.rating ?: -1.0 } ?: -1.0
            }.thenBy { it.key }
            SearchSort.YearDesc -> compareByDescending<SearchProviderResult> { res ->
                res.items.maxOfOrNull { it.releaseYearOrNull() ?: metaOf(it)?.year ?: Int.MIN_VALUE } ?: Int.MIN_VALUE
            }.thenBy { it.key }
            SearchSort.YearAsc -> compareBy<SearchProviderResult> { res ->
                res.items.minOfOrNull { it.releaseYearOrNull() ?: metaOf(it)?.year ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
            }.thenBy { it.key }
        },
    )
}

/**
 * Aramanın hangi sağlayıcılarda yapılacağı (varsayılan: hepsi). "Hepsi" seçiliyken bir sağlayıcıya
 * tıklamak yalnız onu seçer; sonraki tıklamalar ekler/çıkarır. Hepsi seçilince ya da hiçbiri kalmayınca
 * süzgeç kalkar.
 */
@Composable
private fun ProviderFilter(controller: AppController, compact: Boolean = false, onChanged: () -> Unit) {
    val t = LocalStrings.current
    val state = controller.search.state
    val providers = controller.enabledProviders
    val filter = state.providerFilter
    var open by remember { mutableStateOf(false) }
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val shape = RoundedCornerShape(if (compact) 6.dp else 14.dp)

    fun update(next: Set<String>?) {
        state.providerFilter = next?.takeIf { it.isNotEmpty() && it.size < providers.size }
        onChanged()
    }

    val label = when {
        filter == null -> t.allProviders
        filter.size == 1 -> filter.first()
        else -> t.providersCount(filter.size)
    }

    Box {
        if (compact) {
            Row(
                Modifier.clip(shape)
                    .background(if (filter != null) SeyirColors.accent.copy(alpha = 0.16f) else SeyirColors.surfaceHigh)
                    .focusRing(interaction, shape)
                    .clickable(interaction, indication = null, role = Role.DropdownList) { open = true }
                    .padding(start = 10.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (filter != null) SeyirColors.accent else SeyirColors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
                Spacer(Modifier.width(2.dp))
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(14.dp), tint = if (filter != null) SeyirColors.accent else SeyirColors.textMuted)
            }
        } else {
            Row(
                Modifier.height(56.dp).clip(shape)
                    .background(SeyirColors.surface)
                    .border(1.dp, SeyirColors.hairline, shape)
                    .focusRing(interaction, shape)
                    .clickable(interaction, indication = null, role = Role.DropdownList) { open = true }
                    .padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.FilterList, null, Modifier.size(18.dp), tint = SeyirColors.textMuted)
                Spacer(Modifier.width(10.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (filter == null) SeyirColors.textSecondary else SeyirColors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp), tint = SeyirColors.textMuted)
            }
        }
        ProviderMenu(
            expanded = open,
            onDismiss = { open = false },
            providers = providers,
            isSelected = { filter != null && it.name in filter },
            onPick = { api ->
                update(
                    when {
                        filter == null -> setOf(api.name)
                        api.name in filter -> filter - api.name
                        else -> filter + api.name
                    }
                )
            },
            closeOnPick = false,
            allLabel = t.all,
            allSelected = filter == null,
            onPickAll = { update(null) },
        )
    }
}
