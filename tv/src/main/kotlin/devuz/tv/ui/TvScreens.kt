package devuz.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface as M3Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import devuz.tv.TvNavTab
import devuz.tv.TvScreen
import devuz.tv.TvViewModel
import devuz.tv.data.TvWatchEntry
import devuz.tv.runtime.LoadedTvPlugin
import seyir.core.hls.QualityPreference
import seyir.shared.DiscoverEntry
import seyir.shared.MediaTypeFilter
import seyir.shared.RatingFilter
import seyir.shared.RepositoryPlugin
import seyir.shared.STANDARD_GENRES
import seyir.shared.SearchSort
import seyir.shared.WatchPartyRole
import seyir.shared.lookupMeta
import seyir.shared.releaseYearOrNull
import seyir.shared.searchQualityBadge
import java.io.File

@Composable
fun DevuzTvRoot(
    vm: TvViewModel,
    appVersion: String,
    inPipMode: Boolean = false,
    onLaunchVoice: () -> Unit,
    onInstallApk: (File) -> Unit,
    onEnterPip: () -> Unit = {},
    onSetFullscreen: (fullscreen: Boolean, forceLandscape: Boolean) -> Unit = { _, _ -> },
    onShareText: (title: String, text: String) -> Unit = { _, _ -> },
    onRegisterBackgroundPause: ((() -> Unit)?) -> Unit = {},
) {
    CompositionLocalProvider(LocalIsTv provides vm.isTvDevice) {
        val activePlayer = vm.playerSession
        if (activePlayer != null) {
            TvPlayerScreen(
                vm = vm,
                session = activePlayer,
                inPipMode = inPipMode,
                onProgress = { pos, dur -> vm.saveProgress(activePlayer, pos, dur) },
                onNextEpisode = { vm.playNextEpisode(activePlayer) },
                onEnterPip = onEnterPip,
                onSetFullscreen = onSetFullscreen,
                onShareText = onShareText,
                onRegisterBackgroundPause = onRegisterBackgroundPause,
                onClose = { vm.closePlayer() },
            )
            return@CompositionLocalProvider
        }

        val currentScreen = vm.screen
        if (currentScreen is TvScreen.Detail) {
            BackHandler { vm.backFromDetail() }
            TvDetailScreen(vm, currentScreen)
            return@CompositionLocalProvider
        }

        if (vm.navTab != TvNavTab.Home) {
            BackHandler { vm.selectTab(TvNavTab.Home) }
        }

        if (vm.isTvDevice) {
            TvRailLayout(vm, appVersion, onLaunchVoice, onInstallApk, onShareText)
        } else {
            PhoneNavLayout(vm, appVersion, onLaunchVoice, onInstallApk, onShareText)
        }
    }
}

@Composable
private fun TvRailLayout(
    vm: TvViewModel,
    appVersion: String,
    onLaunchVoice: () -> Unit,
    onInstallApk: (File) -> Unit,
    onShareText: (String, String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xFF190C11),
                    0.38f to TvColors.Background,
                    1f to Color(0xFF090507),
                ),
            ),
    ) {
        TvTopGlassBar(
            selected = vm.navTab,
            hasUpdate = vm.availableUpdate != null,
            onSelect = { vm.selectTab(it) },
            onVoice = onLaunchVoice,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 12.dp),
        ) {
            TvUpdateBanner(vm, onInstallApk)
            StatusBanner(vm.statusMessage)
            when (vm.navTab) {
                TvNavTab.Home -> TvHomeScreen(vm)
                TvNavTab.Search -> TvSearchScreen(vm, onLaunchVoice)
                TvNavTab.WatchParty -> TvWatchPartyScreen(vm, onShareText)
                TvNavTab.Continue -> TvContinueScreen(vm)
                TvNavTab.MyList -> TvMyListScreen(vm)
                TvNavTab.Plugins -> TvPluginsScreen(vm)
                TvNavTab.Settings -> TvSettingsScreen(vm, appVersion, onInstallApk)
            }
        }
    }
}

private enum class PhoneTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Search("Search", Icons.Rounded.Search),
    Party("Party", Icons.Rounded.Group),
    Library("Library", Icons.Rounded.Bookmark),
    More("More", Icons.Rounded.Settings),
}

@Composable
private fun PhoneNavLayout(
    vm: TvViewModel,
    appVersion: String,
    onLaunchVoice: () -> Unit,
    onInstallApk: (File) -> Unit,
    onShareText: (String, String) -> Unit,
) {
    var librarySubTab by remember { mutableIntStateOf(0) }
    var moreSubTab by remember { mutableIntStateOf(0) }
    val activePhoneTab = when (vm.navTab) {
        TvNavTab.Home -> PhoneTab.Home
        TvNavTab.Search -> PhoneTab.Search
        TvNavTab.WatchParty -> PhoneTab.Party
        TvNavTab.Continue -> { librarySubTab = 0; PhoneTab.Library }
        TvNavTab.MyList -> { librarySubTab = 1; PhoneTab.Library }
        TvNavTab.Plugins -> { moreSubTab = 0; PhoneTab.More }
        TvNavTab.Settings -> { moreSubTab = 1; PhoneTab.More }
    }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color(0xFF190C11),
                0.36f to TvColors.Background,
                1f to Color(0xFF090507),
            ),
        ),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(Color(0xE8140C10)).statusBarsPadding()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "DEVUZ",
                        color = TvColors.Accent,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.weight(1f),
                    )
                    vm.watchParty.code?.let { partyCode ->
                        val chipLabel = if (vm.watchParty.unreadChat) "$partyCode •" else partyCode
                        FilterChipPill(
                            label = chipLabel,
                            selected = true,
                            onClick = { vm.selectTab(TvNavTab.WatchParty) },
                        )
                    }
                    IconButton(
                        onClick = onLaunchVoice,
                        modifier = Modifier.size(38.dp).appleTvGlass(CircleShape),
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice Search", tint = TvColors.Text, modifier = Modifier.size(19.dp))
                    }
                }
                HorizontalDivider(color = TvColors.Hairline)
            }
        },
        bottomBar = {
            Column(Modifier.background(Color(0xF2120A0E))) {
                TvUpdateBanner(vm, onInstallApk, compact = true)
                HorizontalDivider(color = TvColors.Hairline)
                NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                    PhoneTab.entries.forEach { tab ->
                        val selected = activePhoneTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                when (tab) {
                                    PhoneTab.Home -> vm.selectTab(TvNavTab.Home)
                                    PhoneTab.Search -> vm.selectTab(TvNavTab.Search)
                                    PhoneTab.Party -> vm.selectTab(TvNavTab.WatchParty)
                                    PhoneTab.Library -> vm.selectTab(if (librarySubTab == 0) TvNavTab.Continue else TvNavTab.MyList)
                                    PhoneTab.More -> vm.selectTab(if (moreSubTab == 0) TvNavTab.Plugins else TvNavTab.Settings)
                                }
                            },
                            icon = {
                                Icon(
                                    tab.icon,
                                    contentDescription = tab.label,
                                    tint = if (selected) TvColors.OnPrimarySurface else TvColors.TextMuted,
                                )
                            },
                            label = {
                                val badge = if (tab == PhoneTab.More && vm.availableUpdate != null) " •" else ""
                                Text("${tab.label}$badge", fontSize = 11.sp, color = if (selected) TvColors.Text else TvColors.TextMuted)
                            },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = TvColors.PrimarySurface),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 10.dp)) {
            StatusBanner(vm.statusMessage)
            when (activePhoneTab) {
                PhoneTab.Home -> TvHomeScreen(vm)
                PhoneTab.Search -> TvSearchScreen(vm, onLaunchVoice)
                PhoneTab.Party -> TvWatchPartyScreen(vm, onShareText)
                PhoneTab.Library -> Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SlimTabBar(
                        tabs = listOf("Continue", "My List"),
                        selectedIndex = librarySubTab,
                        onSelect = {
                            librarySubTab = it
                            vm.selectTab(if (it == 0) TvNavTab.Continue else TvNavTab.MyList)
                        },
                    )
                    if (librarySubTab == 0) TvContinueScreen(vm) else TvMyListScreen(vm)
                }
                PhoneTab.More -> Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SlimTabBar(
                        tabs = listOf("Plugins", if (vm.availableUpdate != null) "Settings •" else "Settings"),
                        selectedIndex = moreSubTab,
                        onSelect = {
                            moreSubTab = it
                            vm.selectTab(if (it == 0) TvNavTab.Plugins else TvNavTab.Settings)
                        },
                    )
                    if (moreSubTab == 0) TvPluginsScreen(vm) else TvSettingsScreen(vm, appVersion, onInstallApk)
                }
            }
        }
    }
}

@Composable
private fun TvUpdateBanner(vm: TvViewModel, onInstallApk: (File) -> Unit, compact: Boolean = false) {
    val upd = vm.stagedUpdate ?: return
    if (vm.updateBannerDismissed) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (compact) Modifier else Modifier.padding(bottom = 12.dp))
            .clip(RoundedCornerShape(if (compact) 0.dp else 14.dp))
            .background(TvColors.SurfaceHigh)
            .then(if (compact) Modifier else Modifier.border(1.dp, TvColors.Hairline, RoundedCornerShape(14.dp)))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Devuz ${upd.version} ready to install",
            color = TvColors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TvFocusButton(
            onClick = { vm.dismissUpdateBanner() },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text("Later", fontSize = 12.sp)
        }
        TvFocusButton(
            onClick = { vm.downloadAndLaunchUpdate(onInstallApk) },
            accent = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text("Install", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StatusBanner(message: String?) {
    if (message == null) return
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(TvColors.Surface)
            .border(1.dp, TvColors.Hairline, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(message, color = TvColors.TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun TvTopGlassBar(
    selected: TvNavTab,
    hasUpdate: Boolean,
    onSelect: (TvNavTab) -> Unit,
    onVoice: () -> Unit,
) {
    val items: List<Pair<TvNavTab, ImageVector>> = listOf(
        TvNavTab.Home to Icons.Rounded.Home,
        TvNavTab.Search to Icons.Rounded.Search,
        TvNavTab.WatchParty to Icons.Rounded.Group,
        TvNavTab.Continue to Icons.Rounded.History,
        TvNavTab.MyList to Icons.Rounded.Bookmark,
        TvNavTab.Plugins to Icons.Rounded.Extension,
        TvNavTab.Settings to Icons.Rounded.Settings,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "DEVUZ",
            color = TvColors.Accent,
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.2.sp,
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .appleTvGlass(RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items.forEach { (tab, icon) ->
                    val suffix = if (tab == TvNavTab.Settings && hasUpdate) " •" else ""
                    TvFocusButton(
                        onClick = { onSelect(tab) },
                        selected = selected == tab,
                        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(icon, contentDescription = tab.label, modifier = Modifier.size(16.dp))
                            Text("${tab.label}$suffix", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        TvFocusButton(
            onClick = onVoice,
            accent = true,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice Search", modifier = Modifier.size(17.dp))
                Text("Voice", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TvHomeScreen(vm: TvViewModel) {
    val isTv = LocalIsTv.current
    val history = remember(vm.storeState.history) {
        vm.storeState.history.filterNot { it.finished }.distinctBy { it.showKey }
    }
    val cardWidth = if (isTv) 152.dp else 124.dp

    if (vm.enabledApis.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 28.dp)) {
            Text("Welcome to Devuz", color = TvColors.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(
                "Add a CloudStream repository using a shortcode (like 3737) or a GitHub URL to start browsing.",
                color = TvColors.TextSecondary,
                fontSize = 14.sp,
            )
            TvFocusButton(onClick = { vm.selectTab(TvNavTab.Plugins) }, accent = true) {
                Text("Add Plugins", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        return
    }

    val resumeEntry = history.firstOrNull()
    val spotlight = resumeEntry?.let { entry ->
        SpotlightItem(entry.provider, entry.loadUrl, entry.showName, entry.posterUrl, "Resume · ${entry.itemTitle}", entry)
    } ?: vm.homeRows.firstOrNull()?.list?.firstOrNull()?.let { item ->
        SpotlightItem(vm.selectedHomeProvider, item.url, item.name, item.posterUrl, item.type?.name ?: vm.selectedHomeProvider, null)
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (vm.enabledApis.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(vm.enabledApis, key = { it.name }) { api ->
                        FilterChipPill(
                            label = api.name,
                            selected = vm.selectedHomeProvider == api.name,
                            onClick = { vm.loadHome(api.name) },
                        )
                    }
                }
            }
        }

        spotlight?.let { hero ->
            val onHeroAction = {
                if (hero.resumeEntry != null) vm.resumeFromHistory(hero.resumeEntry)
                else vm.openDetail(hero.provider, hero.url, hero.title, hero.posterUrl)
            }
            item {
                val heroShape = RoundedCornerShape(20.dp)
                val heroShadow = Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 2f), 10f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isTv) 286.dp else 242.dp)
                        .clip(heroShape)
                        .background(TvColors.Surface)
                        .border(1.dp, TvColors.Hairline, heroShape)
                        .let { if (isTv) it else it.clickable { onHeroAction() } },
                ) {
                    if (!hero.posterUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = hero.posterUrl,
                            contentDescription = hero.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x1A0E090B), Color(0x9C0E090B), Color(0xF50E090B))
                                )
                            ),
                    )
                    if (!isTv && hero.resumeEntry != null) {
                        IconButton(
                            onClick = { vm.removeHistoryEntry(hero.resumeEntry) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(32.dp)
                                .appleTvGlass(CircleShape),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Remove from history", tint = TvColors.Text, modifier = Modifier.size(16.dp))
                        }
                    }
                    Column(
                        modifier = Modifier.align(Alignment.BottomStart).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(hero.badge.uppercase(), color = TvColors.AccentHover, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.9.sp)
                        Text(
                            hero.title,
                            color = TvColors.Text,
                            fontSize = if (isTv) 26.sp else 22.sp,
                            fontWeight = FontWeight.Bold,
                            style = androidx.compose.ui.text.TextStyle(shadow = heroShadow),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                            TvFocusButton(
                                onClick = onHeroAction,
                                accent = true,
                                enabled = vm.loadingPlayData == null,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(if (hero.resumeEntry != null) "Resume" else "Open", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (vm.loadingPlayLabel != null) {
            item { PlayLoadingBanner(vm) }
        }

        if (history.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Continue watching", color = TvColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    TvFocusButton(
                        onClick = { vm.clearHistory() },
                        danger = true,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text("Clear", fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(history.take(15), key = { it.showKey }) { entry ->
                        ContinueWatchCard(vm = vm, entry = entry, isTv = isTv, width = cardWidth)
                    }
                }
            }
        }

        if (vm.homeLoading) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                    Text("Loading ${vm.selectedHomeProvider}...", color = TvColors.TextMuted, fontSize = 14.sp)
                }
            }
        } else if (vm.homeError != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(vm.homeError!!, color = TvColors.Danger, fontSize = 14.sp)
                    TvFocusButton(onClick = { vm.loadHome(vm.selectedHomeProvider, force = true) }) { Text("Retry") }
                }
            }
        }

        lazyItemsIndexed(vm.homeRows, key = { idx, row -> "$idx|${row.name}" }) { _, row ->
            Text(row.name, color = TvColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                lazyItemsIndexed(row.list, key = { idx, item -> "$idx|${item.url}" }) { _, item ->
                    TvPosterCard(
                        title = item.name,
                        posterUrl = item.posterUrl,
                        subtitle = item.type?.name,
                        width = cardWidth,
                        onClick = { vm.openDetail(vm.selectedHomeProvider, item.url, item.name, item.posterUrl) },
                    )
                }
            }
        }
    }
}

private data class SpotlightItem(
    val provider: String,
    val url: String,
    val title: String,
    val posterUrl: String?,
    val badge: String,
    val resumeEntry: TvWatchEntry? = null,
)

@Composable
private fun ContinueWatchCard(
    vm: TvViewModel,
    entry: TvWatchEntry,
    isTv: Boolean,
    width: Dp? = null,
) {
    Box(modifier = if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()) {
        TvPosterCard(
            title = entry.showName,
            posterUrl = entry.posterUrl,
            subtitle = entry.itemTitle,
            progress = entry.progress,
            width = width,
            onClick = { vm.resumeFromHistory(entry) },
        )
        if (!isTv) {
            IconButton(
                onClick = { vm.removeHistoryEntry(entry) },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xAA000000)),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove from history", tint = TvColors.Text, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun PlayLoadingBanner(vm: TvViewModel) {
    vm.loadingPlayLabel?.let { loadingText ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(TvColors.Surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp, color = TvColors.Accent)
            Text(loadingText, color = TvColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            vm.activeDiscoverTarget?.let { target ->
                TvFocusButton(onClick = { vm.pickDiscoverProviders(target) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("Pick Provider", fontSize = 12.sp)
                }
            }
            TvFocusButton(onClick = { vm.cancelPlayLoading() }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text("Cancel", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TvSearchScreen(vm: TvViewModel, onLaunchVoice: () -> Unit) {
    val isTv = LocalIsTv.current
    var draft by remember(vm.searchQuery) { mutableStateOf(vm.searchQuery) }
    var selectedProvider by remember(vm.searchRevision) { mutableStateOf<String?>(null) }
    var filtersOpen by remember { mutableStateOf(false) }

    val picked = vm.pickedDiscover
    if (picked != null) {
        BackHandler { vm.closeDiscoverPicker() }
        DiscoverProviderPickerPanel(vm = vm, entry = picked, draftUpdate = { draft = it })
        return
    }

    val activeFilterCount = listOf(
        vm.searchGenreFilter != null && !vm.searchComedyPreset,
        vm.searchRatingFilter != RatingFilter.All,
        vm.searchSort != SearchSort.Relevance,
        vm.searchProviderFilter != null,
    ).count { it }

    LaunchedEffect(Unit) {
        if (vm.discoverEntries.isEmpty() && !vm.discoverLoading && vm.searchQuery.isBlank()) {
            vm.refreshDiscover()
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = TvColors.TextMuted) },
                trailingIcon = {
                    if (!isTv) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (draft.isNotEmpty()) {
                                IconButton(onClick = { draft = ""; vm.clearSearch() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TvColors.TextMuted)
                                }
                            }
                            IconButton(onClick = onLaunchVoice) {
                                Icon(Icons.Rounded.Mic, contentDescription = "Voice", tint = TvColors.TextSecondary)
                            }
                        }
                    }
                },
                placeholder = { Text("Search movies, series, anime...", color = TvColors.TextMuted, fontSize = 14.sp) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    selectedProvider = null
                    vm.runSearch(draft)
                }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvColors.Accent,
                    unfocusedBorderColor = TvColors.Hairline,
                    focusedTextColor = TvColors.Text,
                    unfocusedTextColor = TvColors.Text,
                    focusedContainerColor = TvColors.Surface,
                    unfocusedContainerColor = TvColors.Surface,
                ),
                modifier = Modifier.weight(1f),
            )
            if (isTv) {
                TvFocusButton(onClick = { selectedProvider = null; vm.runSearch(draft) }, accent = true) { Text("Search") }
                if (draft.isNotEmpty()) {
                    TvFocusButton(onClick = { draft = ""; vm.clearSearch() }) { Text("Clear") }
                }
                TvFocusButton(onClick = onLaunchVoice) { Text("Voice") }
            }
            FilterChipPill(
                label = if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters",
                selected = filtersOpen || activeFilterCount > 0,
                onClick = { filtersOpen = !filtersOpen },
            )
        }

        // Row 2: clean mutually-exclusive quick categories
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
            item {
                FilterChipPill(
                    label = "All",
                    selected = vm.searchTypeFilter == MediaTypeFilter.All && !vm.searchComedyPreset,
                    onClick = { vm.selectSearchType(MediaTypeFilter.All) },
                )
            }
            item {
                FilterChipPill(
                    label = "Movie",
                    selected = vm.searchTypeFilter == MediaTypeFilter.Movies && !vm.searchComedyPreset,
                    onClick = { vm.selectSearchType(MediaTypeFilter.Movies) },
                )
            }
            item {
                FilterChipPill(
                    label = "TV series",
                    selected = vm.searchTypeFilter == MediaTypeFilter.Series && !vm.searchComedyPreset,
                    onClick = { vm.selectSearchType(MediaTypeFilter.Series) },
                )
            }
            item {
                FilterChipPill(
                    label = "Anime",
                    selected = vm.searchTypeFilter == MediaTypeFilter.Anime && !vm.searchComedyPreset,
                    onClick = { vm.selectSearchType(MediaTypeFilter.Anime) },
                )
            }
            item {
                FilterChipPill(
                    label = "Comedy",
                    selected = vm.searchComedyPreset,
                    onClick = { vm.selectComedyPreset() },
                )
            }
        }

        if (filtersOpen) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvColors.Surface)
                    .border(1.dp, TvColors.Hairline, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChipPill("All genres", selected = vm.searchGenreFilter == null, onClick = { vm.applySearchGenre(null) })
                    }
                    items(STANDARD_GENRES) { g ->
                        FilterChipPill(g, selected = vm.searchGenreFilter == g, onClick = { vm.applySearchGenre(if (vm.searchGenreFilter == g) null else g) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val ratings = listOf(RatingFilter.All, RatingFilter.SevenPlus, RatingFilter.EightToNine, RatingFilter.EightPlus, RatingFilter.NinePlus)
                    items(ratings) { rf ->
                        FilterChipPill(rf.label, selected = vm.searchRatingFilter == rf, onClick = { vm.applySearchRating(rf) })
                    }
                    items(SearchSort.entries) { sortOpt ->
                        FilterChipPill(sortOpt.label, selected = vm.searchSort == sortOpt, onClick = { vm.applySearchSort(sortOpt) })
                    }
                }
                if (vm.enabledApis.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChipPill("All providers", selected = vm.searchProviderFilter == null, onClick = { vm.toggleSearchProvider(null) })
                        }
                        items(vm.enabledApis) { api ->
                            FilterChipPill(api.name, selected = vm.searchProviderFilter?.contains(api.name) == true, onClick = { vm.toggleSearchProvider(api.name) })
                        }
                    }
                }
            }
        }

        PlayLoadingBanner(vm)

        val recent = vm.storeState.settings.recentSearches
        if (vm.searchQuery.isBlank() && recent.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recent) { query ->
                    FilterChipPill(
                        label = query,
                        selected = false,
                        onClick = {
                            draft = query
                            selectedProvider = null
                            vm.runSearch(query)
                        },
                    )
                }
            }
        }

        if (vm.searchQuery.isBlank()) {
            Text(
                if (isTv) "Discover · Click any title to play best clean stream (Pick Provider while loading)" else "Discover · Tap any title to play cleanly",
                color = TvColors.TextMuted,
                fontSize = 12.sp,
            )
            if (vm.discoverLoading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                    Text("Loading Discover catalog...", color = TvColors.TextMuted, fontSize = 14.sp)
                }
            } else if (vm.discoverEntries.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No Discover titles match these filters.", color = TvColors.TextMuted, fontSize = 14.sp)
                    TvFocusButton(onClick = { vm.resetSearchFilters() }) { Text("Reset filters") }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (isTv) 136.dp else 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp, start = 6.dp, end = 6.dp),
                ) {
                    gridItemsIndexed(vm.discoverEntries, key = { idx, entry -> "$idx|${entry.typeName}|${entry.year}|${entry.title}" }) { _, entry ->
                        val metaSub = listOfNotNull(
                            entry.year?.toString(),
                            entry.rating?.let { "★ %.1f".format(it) },
                        ).joinToString(" · ")
                        TvPosterCard(
                            title = entry.title,
                            posterUrl = entry.posterUrl,
                            subtitle = metaSub.ifBlank { entry.typeName },
                            onClick = { vm.playFromDiscover(entry) },
                        )
                    }
                    if (vm.discoverHasMore) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                TvFocusButton(onClick = { vm.loadMoreDiscover() }, enabled = !vm.discoverLoadingMore) {
                                    Text(if (vm.discoverLoadingMore) "Loading..." else "Load more", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
            return@Column
        }

        val filteredGroups = remember(
            vm.searchRevision,
            vm.searchMetaRevision,
            vm.searchTypeFilter,
            vm.searchGenreFilter,
            vm.searchRatingFilter,
            vm.searchSort,
            vm.enabledApis.size,
        ) { vm.filteredSearchGroups() }

        if (filteredGroups.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChipPill(
                        label = "All (${filteredGroups.sumOf { it.items.size }})",
                        selected = selectedProvider == null,
                        onClick = { selectedProvider = null },
                    )
                }
                items(filteredGroups, key = { it.provider }) { group ->
                    FilterChipPill(
                        label = "${group.provider} (${group.items.size})",
                        selected = selectedProvider == group.provider,
                        onClick = { selectedProvider = group.provider },
                    )
                }
            }
        }

        if (vm.searching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                Text(
                    if (vm.searchPending > 0) "Searching (${vm.searchPending} provider(s) left)..." else "Finalizing results...",
                    color = TvColors.TextMuted,
                    fontSize = 14.sp,
                )
            }
        } else if (filteredGroups.isEmpty() && vm.searchQuery.isNotBlank()) {
            Text("No results match \"${vm.searchQuery}\" with current filters.", color = TvColors.TextMuted, fontSize = 15.sp)
        }

        val visibleGroups = if (selectedProvider == null) filteredGroups else filteredGroups.filter { it.provider == selectedProvider }
        if (isTv) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(visibleGroups, key = { it.provider }) { group ->
                    Text(group.provider, color = TvColors.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)) {
                        lazyItemsIndexed(group.items, key = { idx, item -> "${group.provider}|$idx|${item.url}" }) { _, item ->
                            val meta = lookupMeta(vm.searchMeta, item.name, item.releaseYearOrNull(), item.type?.name)
                            val sub = listOfNotNull(item.type?.name, meta?.rating?.let { "★ %.1f".format(it) }).joinToString(" · ")
                            TvPosterCard(
                                title = item.name,
                                posterUrl = item.posterUrl,
                                subtitle = sub.ifBlank { null },
                                width = 152.dp,
                                onClick = { vm.openDetail(group.provider, item.url, item.name, item.posterUrl) },
                            )
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(106.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                visibleGroups.forEach { group ->
                    if (selectedProvider == null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "${group.provider} · ${group.items.size}",
                                color = TvColors.Text,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                    gridItemsIndexed(group.items, key = { idx, item -> "${group.provider}|$idx|${item.url}" }) { _, item ->
                        val meta = lookupMeta(vm.searchMeta, item.name, item.releaseYearOrNull(), item.type?.name)
                        val sub = listOfNotNull(item.type?.name, meta?.rating?.let { "★ %.1f".format(it) }).joinToString(" · ")
                        TvPosterCard(
                            title = item.name,
                            posterUrl = item.posterUrl,
                            subtitle = sub.ifBlank { null },
                            onClick = { vm.openDetail(group.provider, item.url, item.name, item.posterUrl) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverProviderPickerPanel(
    vm: TvViewModel,
    entry: DiscoverEntry,
    draftUpdate: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(entry.title, color = TvColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (vm.discoverCamOnly) "Only CAM / theatre prints found — pick a provider manually:"
                    else if (vm.discoverHitsLoading) "Checking ${vm.discoverHitsPending} provider(s)..."
                    else "Select a provider to open:",
                    color = if (vm.discoverCamOnly) TvColors.AccentHover else TvColors.TextMuted,
                    fontSize = 13.sp,
                )
            }
            TvFocusButton(onClick = { vm.closeDiscoverPicker() }) { Text("Back") }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (vm.discoverHits.isEmpty() && !vm.discoverHitsLoading) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("No direct matches found across enabled providers.", color = TvColors.TextMuted, fontSize = 14.sp)
                        TvFocusButton(onClick = {
                            vm.closeDiscoverPicker()
                            draftUpdate(entry.title)
                            vm.runSearch(entry.title)
                        }, accent = true) { Text("Search all providers manually") }
                    }
                }
            }
            items(vm.discoverHits) { hit ->
                val badge = searchQualityBadge(hit.item, entry.title)
                val year = hit.item.releaseYearOrNull()?.toString()
                val detail = listOfNotNull(hit.item.name, year, badge).joinToString(" · ")
                SettingActionRow(
                    title = hit.provider,
                    subtitle = detail,
                    badge = badge ?: "Open",
                    accent = badge != "CAM",
                    onClick = {
                        vm.closeDiscoverPicker()
                        vm.openDetail(hit.provider, hit.item.url, hit.item.name, hit.item.posterUrl ?: entry.posterUrl)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvWatchPartyScreen(vm: TvViewModel, onShareText: (String, String) -> Unit) {
    val party = vm.watchParty
    var codeDraft by remember { mutableStateOf("") }
    var nickDraft by remember(vm.storeState.settings.watchPartyNickname) {
        mutableStateOf(vm.storeState.settings.watchPartyNickname)
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Watch Party", color = TvColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Sync playback with friends on Android, Windows, macOS, and Linux. Start any video to host, or enter a 6-character code below.",
                    color = TvColors.TextMuted,
                    fontSize = 13.sp,
                )
            }
        }

        party.pendingPluginInstall?.let { pending ->
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvColors.Surface)
                        .border(1.dp, TvColors.Accent, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Install Host Plugin?", color = TvColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Room ${pending.code} uses \"${pending.pluginName}\" from:\n${pending.repoUrl}",
                        color = TvColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvFocusButton(onClick = { party.confirmPendingPluginInstall() }, accent = true) {
                            Text("Trust Repo & Install")
                        }
                        TvFocusButton(onClick = { party.dismissPendingPluginInstall() }) { Text("Cancel") }
                    }
                }
            }
        }

        if (party.active) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvColors.Surface)
                        .border(1.dp, TvColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Room ${party.code.orEmpty()} · ${if (party.role == WatchPartyRole.Host) "Hosting" else "Joined"}",
                        color = TvColors.Text,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    party.media?.let {
                        Text("${it.showName} — ${it.episodeTitle}", color = TvColors.TextSecondary, fontSize = 14.sp)
                    }
                    Text(
                        "Members (${party.members.size}): ${party.members.joinToString { m -> m.name }.ifBlank { "Connected" }}",
                        color = TvColors.TextMuted,
                        fontSize = 12.sp,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!LocalIsTv.current && party.code != null) {
                            TvFocusButton(
                                onClick = { onShareText("Devuz Watch Party", "Join my Devuz Watch Party room: ${party.code}") },
                                accent = true,
                            ) { Text("Share Code") }
                        }
                        if (party.joinStreamError != null) {
                            TvFocusButton(onClick = { party.retryParticipantStream() }, accent = true) {
                                Text("Retry Stream")
                            }
                        }
                        TvFocusButton(onClick = { party.close() }, danger = true) {
                            Text(if (party.isHost) "End Party" else "Leave Party")
                        }
                    }
                }
            }
            item {
                WatchPartyTabChatCard(party = party)
            }
        } else {
            item {
                SettingSection("Join a Room") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = codeDraft,
                            onValueChange = { codeDraft = it.uppercase().take(7) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("ABC-123", color = TvColors.TextMuted) },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { party.joinRoom(codeDraft) }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TvColors.Accent,
                                unfocusedBorderColor = TvColors.Hairline,
                                focusedTextColor = TvColors.Text,
                                unfocusedTextColor = TvColors.Text,
                                focusedContainerColor = TvColors.Background,
                                unfocusedContainerColor = TvColors.Background,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        TvFocusButton(
                            onClick = { party.joinRoom(codeDraft) },
                            accent = true,
                            enabled = !party.busy && codeDraft.isNotBlank(),
                        ) { Text(if (party.busy) "Joining..." else "Join") }
                    }
                }
            }
        }

        party.statusNote?.let { note ->
            item { Text(note, color = TvColors.TextSecondary, fontSize = 13.sp) }
        }
        (party.joinStreamError ?: party.error)?.let { err ->
            item { Text(err, color = TvColors.Danger, fontSize = 13.sp) }
        }

        item {
            SettingSection("Profile") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = nickDraft,
                        onValueChange = { nickDraft = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = { Text("Android Guest", color = TvColors.TextMuted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvColors.Accent,
                            unfocusedBorderColor = TvColors.Hairline,
                            focusedTextColor = TvColors.Text,
                            unfocusedTextColor = TvColors.Text,
                            focusedContainerColor = TvColors.Background,
                            unfocusedContainerColor = TvColors.Background,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    TvFocusButton(onClick = { vm.updateWatchPartyNickname(nickDraft) }) { Text("Save") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchPartyTabChatCard(party: devuz.tv.runtime.AndroidWatchPartyService) {
    var chatDraft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(party.messages.size) {
        party.unreadChat = false
        party.chatPeek = null
        if (party.messages.isNotEmpty()) listState.animateScrollToItem(party.messages.lastIndex)
    }

    SettingSection("Room Chat") {
        Column(
            modifier = Modifier.fillMaxWidth().imePadding().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (party.messages.isEmpty()) {
                Text("No messages yet. Say hi or drop a reaction!", color = TvColors.TextMuted, fontSize = 13.sp)
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 210.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(party.messages, key = { it.id }) { msg ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (msg.role == "host") "${msg.senderName} (Host):" else "${msg.senderName}:",
                                color = if (msg.role == "host") TvColors.Accent else TvColors.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(msg.text, color = TvColors.Text, fontSize = 13.sp)
                        }
                    }
                }
            }
            WatchPartyEmojiStrip(onEmoji = { party.sendReaction(it) })
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = chatDraft,
                    onValueChange = { chatDraft = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("Message room...", color = TvColors.TextMuted) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        party.sendChat(chatDraft)
                        chatDraft = ""
                    }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvColors.Accent,
                        unfocusedBorderColor = TvColors.Hairline,
                        focusedTextColor = TvColors.Text,
                        unfocusedTextColor = TvColors.Text,
                        focusedContainerColor = TvColors.Background,
                        unfocusedContainerColor = TvColors.Background,
                    ),
                    modifier = Modifier.weight(1f),
                )
                TvFocusButton(
                    onClick = {
                        party.sendChat(chatDraft)
                        chatDraft = ""
                    },
                    accent = true,
                    enabled = chatDraft.isNotBlank(),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = TvColors.OnPrimarySurface, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun TvContinueScreen(vm: TvViewModel) {
    val isTv = LocalIsTv.current
    val entries = vm.storeState.history.filterNot { it.finished }.distinctBy { it.showKey }
    val minCell = if (isTv) 152.dp else 108.dp
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (isTv) {
                Text("Continue watching", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            } else {
                Text("${entries.size} title(s)", color = TvColors.TextMuted, fontSize = 13.sp)
            }
            if (vm.storeState.history.isNotEmpty()) {
                TvFocusButton(
                    onClick = { vm.clearHistory() },
                    danger = true,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("Clear History", fontSize = 12.sp)
                }
            }
        }
        PlayLoadingBanner(vm)
        if (entries.isEmpty()) {
            Text("Nothing in progress yet.", color = TvColors.TextMuted, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minCell),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            items(entries, key = { it.showKey }) { entry ->
                ContinueWatchCard(vm = vm, entry = entry, isTv = isTv)
            }
        }
    }
}

@Composable
private fun TvMyListScreen(vm: TvViewModel) {
    val bookmarks = vm.storeState.bookmarks
    val minCell = if (LocalIsTv.current) 152.dp else 108.dp
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (LocalIsTv.current) {
            Text("My List", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (bookmarks.isEmpty()) {
            Text("No saved titles yet.", color = TvColors.TextMuted, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            return
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minCell),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            items(bookmarks, key = { "${it.provider}|${it.url}" }) { item ->
                TvPosterCard(
                    title = item.name,
                    posterUrl = item.posterUrl,
                    subtitle = item.provider,
                    onClick = { vm.openDetail(item.provider, item.url, item.name, item.posterUrl) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvDetailScreen(vm: TvViewModel, detailScreen: TvScreen.Detail) {
    val loaded = vm.detailLoaded
    val resp = loaded?.response
    var selectedSeason by remember(resp) { mutableStateOf<Int?>(null) }
    val isTv = LocalIsTv.current
    val poster = resp?.posterUrl ?: detailScreen.fallbackPoster
    val title = resp?.name ?: detailScreen.fallbackTitle

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(TvColors.Background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().height(if (isTv) 280.dp else 250.dp)) {
                if (!poster.isNullOrBlank()) {
                    AsyncImage(
                        model = poster,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0x880B0B0E), Color(0xBB0B0B0E), TvColors.Background)
                            )
                        ),
                )
                if (!isTv) {
                    IconButton(
                        onClick = { vm.backFromDetail() },
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(12.dp)
                            .clip(CircleShape)
                            .background(Color(0x88000000)),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TvColors.Text)
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (isTv) 130.dp else 96.dp)
                            .height(if (isTv) 195.dp else 144.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(TvColors.Surface),
                    ) {
                        if (!poster.isNullOrBlank()) {
                            AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            listOfNotNull(detailScreen.provider, typeOf(resp)).joinToString(" · "),
                            color = TvColors.AccentHover,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            title,
                            color = TvColors.Text,
                            fontSize = if (isTv) 28.sp else 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (isTv) 32.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                resp?.plot?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = TvColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }

                if (vm.detailLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                        Text("Loading details...", color = TvColors.TextMuted, fontSize = 14.sp)
                    }
                } else if (vm.detailError != null) {
                    Text(vm.detailError!!, color = TvColors.Danger, fontSize = 14.sp)
                } else if (loaded != null && loaded.items.isNotEmpty()) {
                    val primary = loaded.items.first()
                    val savedEntry = vm.storeState.history.firstOrNull { it.provider == detailScreen.provider && it.loadUrl == detailScreen.url && !it.finished }
                    val playTarget = savedEntry?.let { entry -> loaded.items.firstOrNull { it.data == entry.itemData } ?: primary } ?: primary
                    val resumeMs = if (savedEntry?.itemData == playTarget.data) savedEntry.positionMs else 0L
                    val bookmarked = vm.isBookmarked(detailScreen.provider, detailScreen.url)
                    val isThisLoading = vm.loadingPlayData == playTarget.data
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvFocusButton(
                            onClick = { vm.playItem(detailScreen.provider, detailScreen.url, title, poster, playTarget, loaded.items, resumeMs) },
                            accent = true,
                            enabled = vm.loadingPlayData == null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isThisLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = TvColors.OnPrimarySurface)
                                    Text("Loading...")
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text(if (resumeMs > 5000L) "Resume" else "Play", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        TvFocusButton(
                            onClick = { vm.toggleBookmark(detailScreen.provider, detailScreen.url, title, poster, typeOf(resp)) },
                            selected = bookmarked,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    if (bookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = "My List",
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(if (bookmarked) "Saved" else "My List", fontSize = 13.sp)
                            }
                        }
                        if (isTv) {
                            TvFocusButton(onClick = { vm.backFromDetail() }) { Text("Back") }
                        }
                    }
                } else if (isTv) {
                    TvFocusButton(onClick = { vm.backFromDetail() }) { Text("Back") }
                }

                PlayLoadingBanner(vm)
                if (vm.loadingPlayLabel == null) {
                    StatusBanner(vm.statusMessage)
                }
            }
        }

        if (loaded != null && loaded.items.size > 1) {
            val seasons = loaded.items.mapNotNull { it.season }.distinct().sorted()
            if (seasons.size > 1) {
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = if (isTv) 32.dp else 16.dp),
                    ) {
                        items(seasons, key = { it }) { s ->
                            val active = (selectedSeason ?: seasons.first()) == s
                            FilterChipPill(label = "Season $s", selected = active, onClick = { selectedSeason = s })
                        }
                    }
                }
            }
            val currentSeason = if (seasons.size > 1) (selectedSeason ?: seasons.first()) else null
            val visibleItems = loaded.items.filter { currentSeason == null || it.season == currentSeason }
            lazyItemsIndexed(visibleItems, key = { idx, ep -> "$idx|${ep.data}" }) { _, ep ->
                val epLoading = vm.loadingPlayData == ep.data
                Box(modifier = Modifier.padding(horizontal = if (isTv) 32.dp else 16.dp)) {
                    if (isTv) {
                        TvFocusButton(
                            onClick = { vm.playItem(detailScreen.provider, detailScreen.url, title, poster, ep, loaded.items, 0L) },
                            selected = epLoading,
                            enabled = vm.loadingPlayData == null || epLoading,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(ep.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (epLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = TvColors.OnPrimarySurface)
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    } else {
                        M3Surface(
                            onClick = { vm.playItem(detailScreen.provider, detailScreen.url, title, poster, ep, loaded.items, 0L) },
                            enabled = vm.loadingPlayData == null || epLoading,
                            shape = RoundedCornerShape(12.dp),
                            color = if (epLoading) TvColors.SurfaceHigh else TvColors.Surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(ep.title, color = TvColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (epLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = TvColors.TextSecondary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPluginsScreen(vm: TvViewModel) {
    val isTv = LocalIsTv.current
    var codeInput by remember { mutableStateOf("") }
    var showKeypad by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<LoadedTvPlugin?>(null) }

    confirmDelete?.let { target ->
        val label = target.manifest.name ?: target.file.nameWithoutExtension
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(TvColors.Surface)
                .border(1.dp, TvColors.Danger, RoundedCornerShape(14.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Delete plugin '$label'?", color = TvColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvFocusButton(onClick = { vm.uninstallPlugin(target); confirmDelete = null }, danger = true) { Text("Delete") }
                TvFocusButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isTv) {
                Text("Plugins & Shortcodes", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
            TvFocusButton(onClick = { showKeypad = !showKeypad }, accent = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                Text(if (showKeypad) "Hide" else "+ Add Repo", fontSize = 13.sp)
            }
            if (vm.storeState.settings.repositories.isNotEmpty()) {
                TvFocusButton(onClick = { vm.refreshRepositories() }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                    Text("Refresh", fontSize = 13.sp)
                }
            }
        }

        if (showKeypad || vm.storeState.settings.repositories.isEmpty()) {
            SettingSection("Add CloudStream Repository") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Enter a shortcode (e.g. 3737) or GitHub repo URL.", color = TvColors.TextMuted, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            placeholder = { Text("3737 or github.com/user/repo", color = TvColors.TextMuted, fontSize = 13.sp) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = TvColors.Accent,
                                unfocusedBorderColor = TvColors.Hairline,
                                focusedTextColor = TvColors.Text,
                                unfocusedTextColor = TvColors.Text,
                                focusedContainerColor = TvColors.Background,
                                unfocusedContainerColor = TvColors.Background,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        TvFocusButton(
                            onClick = {
                                vm.addRepository(codeInput)
                                codeInput = ""
                                showKeypad = false
                            },
                            accent = true,
                            enabled = !vm.repoLoading && codeInput.isNotBlank(),
                        ) { Text(if (vm.repoLoading) "Adding..." else "Add") }
                    }
                    if (isTv) {
                        // Remote-friendly digit & quick clear pad strictly for 5-way TV remotes
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")) { digit ->
                                TvFocusButton(onClick = { codeInput += digit }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                                    Text(digit, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            item {
                                TvFocusButton(onClick = { if (codeInput.isNotEmpty()) codeInput = codeInput.dropLast(1) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text("Del", fontSize = 14.sp)
                                }
                            }
                            item {
                                TvFocusButton(onClick = { codeInput = "" }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text("Clear", fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (vm.installedPlugins.isNotEmpty()) {
                item {
                    Text(
                        "INSTALLED (${vm.installedPlugins.size})",
                        color = TvColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                }
                items(vm.installedPlugins) { plugin ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TvColors.Surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(plugin.manifest.name ?: plugin.file.nameWithoutExtension, color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("v${plugin.manifest.version} · ${plugin.apis.joinToString { it.name }.ifBlank { "No providers" }}", color = TvColors.TextMuted, fontSize = 12.sp)
                        }
                        TvFocusButton(onClick = { confirmDelete = plugin }, danger = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            vm.loadedRepos.forEach { repo ->
                item {
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${repo.name.uppercase()} (${repo.plugins.size})",
                            color = TvColors.TextMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TvFocusButton(onClick = { vm.removeRepository(repo.url) }, danger = true, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                            Text("Remove", fontSize = 11.sp)
                        }
                    }
                }
                items(repo.plugins) { entry ->
                    val installedMatch = vm.installedPlugins.firstOrNull {
                        it.manifest.name.equals(entry.name ?: entry.internalName, ignoreCase = true) ||
                            it.file.nameWithoutExtension.equals(entry.internalName, ignoreCase = true)
                    }
                    val hasUpdate = installedMatch != null && entry.version > (installedMatch.manifest.version ?: 0)
                    PluginOfferRow(
                        entry = entry,
                        installed = installedMatch != null,
                        hasUpdate = hasUpdate,
                        busy = vm.pluginBusy == entry.internalName,
                        onInstall = { vm.installPlugin(entry, repo.url) },
                        onDelete = { installedMatch?.let { confirmDelete = it } },
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginOfferRow(
    entry: RepositoryPlugin,
    installed: Boolean,
    hasUpdate: Boolean,
    busy: Boolean,
    onInstall: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(TvColors.Surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.name ?: entry.internalName, color = TvColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                listOfNotNull("v${entry.version}", entry.language?.takeIf { it.isNotBlank() }, entry.tvTypes.takeIf { it.isNotEmpty() }?.joinToString("/")).joinToString(" · "),
                color = TvColors.TextMuted,
                fontSize = 12.sp,
            )
        }
        if (installed && !hasUpdate) {
            TvFocusButton(onClick = onDelete, danger = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp)) {
                Text("Remove", fontSize = 12.sp)
            }
        } else {
            TvFocusButton(
                onClick = onInstall,
                accent = !installed || hasUpdate,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(if (busy) "..." else if (hasUpdate) "Update" else "Install", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TvSettingsScreen(vm: TvViewModel, appVersion: String, onInstallApk: (File) -> Unit) {
    val isTv = LocalIsTv.current
    val settings = vm.storeState.settings
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        if (isTv) {
            item { Text("Settings · Devuz $appVersion", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        }

        val activeQualityPref = vm.effectiveQualityPreference()
        item {
            SettingSection("Playback & History") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Default Stream Resolution", color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "Pick Best (4K) for maximum sharpness, or 1080p / 720p for smoother playback & lower data usage.",
                        color = TvColors.TextMuted,
                        fontSize = 12.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val labels = listOf(
                            QualityPreference.HIGHEST to "Best (4K)",
                            QualityPreference.P1080 to "1080p",
                            QualityPreference.P720 to "720p",
                            QualityPreference.P480 to "480p",
                            QualityPreference.LOWEST to "Data Saver",
                        )
                        items(labels) { (pref, label) ->
                            FilterChipPill(
                                label = label,
                                selected = activeQualityPref == pref,
                                onClick = { vm.updateDefaultQuality(pref) },
                            )
                        }
                    }
                }
                HorizontalDivider(color = TvColors.Hairline, modifier = Modifier.padding(horizontal = 16.dp))
                SettingActionRow(
                    title = "Clear Watch History",
                    subtitle = "${vm.storeState.history.size} title(s) stored locally.",
                    badge = "Clear",
                    enabled = vm.storeState.history.isNotEmpty(),
                    onClick = { vm.clearHistory() },
                )
            }
        }

        item {
            SettingSection("Network & ISP Bypass") {
                SettingSwitchRow(
                    title = "Encrypted DNS (Cloudflare DoH)",
                    subtitle = "Resolves blocked provider & video domains via 1.1.1.1 instead of carrier DNS.",
                    checked = settings.dnsOverHttps,
                    onToggle = { vm.toggleDoh() },
                )
                HorizontalDivider(color = TvColors.Hairline, modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitchRow(
                    title = "TLS SNI Bypass",
                    subtitle = "Splits TLS ClientHello headers to bypass ISP SNI inspection.",
                    checked = settings.fragmentTls,
                    onToggle = { vm.toggleFragmentTls() },
                )
            }
        }

        item {
            SettingSection("App & Updates") {
                vm.availableUpdate?.let { upd ->
                    val ready = vm.stagedUpdate?.version == upd.version
                    SettingActionRow(
                        title = "Install Update ${upd.version}",
                        subtitle = when {
                            ready -> "Verified Devuz APK ready — tap to install."
                            vm.updatingApp -> "Downloading and verifying SHA-256 in background…"
                            else -> "Update ${upd.version} available — tap to download."
                        },
                        badge = when {
                            ready -> "Install"
                            vm.updatingApp -> "Downloading"
                            else -> "Update"
                        },
                        accent = true,
                        enabled = !vm.updatingApp || ready,
                        onClick = { vm.downloadAndLaunchUpdate(onInstallApk) },
                    )
                    HorizontalDivider(color = TvColors.Hairline, modifier = Modifier.padding(horizontal = 16.dp))
                }
                SettingActionRow(
                    title = "Check for Updates",
                    subtitle = vm.availableUpdate?.let { "Update ${it.version} found (tap to refresh)." } ?: "Current version $appVersion (com.devuz.app).",
                    badge = "Check",
                    onClick = { vm.checkAppUpdates() },
                )
                HorizontalDivider(color = TvColors.Hairline, modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitchRow(
                    title = "Auto-check Updates",
                    subtitle = "Checks GitHub and GitLab releases automatically on launch.",
                    checked = settings.checkAppUpdates,
                    onToggle = { vm.toggleAutoUpdate() },
                )
                HorizontalDivider(color = TvColors.Hairline, modifier = Modifier.padding(horizontal = 16.dp))
                SettingSwitchRow(
                    title = "Anonymous Active-User Counter",
                    subtitle = "Sends an anonymous install ping once per session (zero personal data).",
                    checked = settings.shareAnonymousUsage,
                    onToggle = { vm.toggleUsagePing() },
                )
            }
        }
    }
}

private fun typeOf(resp: LoadResponse?): String? = when (resp) {
    is MovieLoadResponse -> "Movie"
    is TvSeriesLoadResponse -> "Series"
    is AnimeLoadResponse -> "Anime"
    else -> null
}
