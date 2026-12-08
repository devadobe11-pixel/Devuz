package devuz.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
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
import devuz.tv.runtime.LoadedTvPlugin
import seyir.shared.RepositoryPlugin
import java.io.File

@Composable
fun DevuzTvRoot(
    vm: TvViewModel,
    appVersion: String,
    onLaunchVoice: () -> Unit,
    onInstallApk: (File) -> Unit,
) {
    val activePlayer = vm.playerSession
    if (activePlayer != null) {
        TvPlayerScreen(
            session = activePlayer,
            onProgress = { pos, dur -> vm.saveProgress(activePlayer, pos, dur) },
            onNextEpisode = { vm.playNextEpisode(activePlayer) },
            onClose = { vm.closePlayer() },
        )
        return
    }

    val currentScreen = vm.screen
    if (currentScreen is TvScreen.Detail) {
        BackHandler { vm.backFromDetail() }
        TvDetailScreen(vm, currentScreen)
        return
    }

    if (vm.navTab != TvNavTab.Home) {
        BackHandler { vm.selectTab(TvNavTab.Home) }
    }

    var railFocused by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(TvColors.Background)) {
        Row(modifier = Modifier.fillMaxSize()) {
            TvNavRail(
                selected = vm.navTab,
                expanded = railFocused,
                hasUpdate = vm.availableUpdate != null,
                onFocusChange = { railFocused = it },
                onSelect = { vm.selectTab(it) },
                onVoice = onLaunchVoice,
            )

            Box(modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 28.dp, vertical = 20.dp)) {
                Column(modifier = Modifier.fillMaxSize()) {
                    vm.statusMessage?.let { msg ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(TvColors.SurfaceHigh)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(msg, color = TvColors.TextSecondary, fontSize = 13.sp)
                        }
                    }

                    when (vm.navTab) {
                        TvNavTab.Home -> TvHomeScreen(vm)
                        TvNavTab.Search -> TvSearchScreen(vm, onLaunchVoice)
                        TvNavTab.Continue -> TvContinueScreen(vm)
                        TvNavTab.MyList -> TvMyListScreen(vm)
                        TvNavTab.Plugins -> TvPluginsScreen(vm)
                        TvNavTab.Settings -> TvSettingsScreen(vm, appVersion, onInstallApk)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvNavRail(
    selected: TvNavTab,
    expanded: Boolean,
    hasUpdate: Boolean,
    onFocusChange: (Boolean) -> Unit,
    onSelect: (TvNavTab) -> Unit,
    onVoice: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(if (expanded) 188.dp else 72.dp)
            .animateContentSize()
            .background(TvColors.Surface)
            .onFocusChanged { onFocusChange(it.hasFocus) }
            .padding(vertical = 20.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (expanded) "DEVUZ TV" else "D",
            color = TvColors.Accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
        )
        TvFocusButton(
            onClick = onVoice,
            accent = true,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice Search", modifier = Modifier.size(20.dp))
                if (expanded) Text("Voice", fontSize = 14.sp, maxLines = 1)
            }
        }
        val items: List<Pair<TvNavTab, ImageVector>> = listOf(
            TvNavTab.Home to Icons.Rounded.Home,
            TvNavTab.Search to Icons.Rounded.Search,
            TvNavTab.Continue to Icons.Rounded.History,
            TvNavTab.MyList to Icons.Rounded.Bookmark,
            TvNavTab.Plugins to Icons.Rounded.Extension,
            TvNavTab.Settings to Icons.Rounded.Settings,
        )
        items.forEach { (tab, icon) ->
            TvFocusButton(
                onClick = { onSelect(tab) },
                selected = selected == tab,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(icon, contentDescription = tab.label, modifier = Modifier.size(20.dp))
                    if (expanded) {
                        val suffix = if (tab == TvNavTab.Settings && hasUpdate) " •" else ""
                        Text("${tab.label}$suffix", fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TvHomeScreen(vm: TvViewModel) {
    val history = vm.storeState.history.filterNot { it.finished }
    if (vm.enabledApis.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(top = 24.dp)) {
            Text("Welcome to Devuz TV", color = TvColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                "No plugins installed yet. Add a CloudStream repository using a quick numeric shortcode (like 3737) or a GitHub repo URL.",
                color = TvColors.TextSecondary,
                fontSize = 16.sp,
            )
            TvFocusButton(onClick = { vm.selectTab(TvNavTab.Plugins) }, accent = true) {
                Text("Add Plugins by Code", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        return
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        if (history.isNotEmpty()) {
            item {
                Text("Continue watching", color = TvColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(history.take(15)) { entry ->
                        TvPosterCard(
                            title = entry.showName,
                            posterUrl = entry.posterUrl,
                            subtitle = "${entry.provider} · ${entry.itemTitle}",
                            progress = entry.progress,
                            onClick = { vm.openDetail(entry.provider, entry.loadUrl, entry.showName, entry.posterUrl) },
                        )
                    }
                }
            }
        }

        if (vm.enabledApis.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(vm.enabledApis) { api ->
                        TvFocusButton(
                            onClick = { vm.loadHome(api.name) },
                            selected = vm.selectedHomeProvider == api.name,
                        ) { Text(api.name, fontSize = 14.sp) }
                    }
                }
            }
        }

        if (vm.homeLoading) {
            item { Text("Loading ${vm.selectedHomeProvider}...", color = TvColors.TextMuted, fontSize = 16.sp) }
        } else if (vm.homeError != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(vm.homeError!!, color = TvColors.Danger, fontSize = 15.sp)
                    TvFocusButton(onClick = { vm.loadHome(vm.selectedHomeProvider) }) { Text("Retry") }
                }
            }
        }

        items(vm.homeRows) { row ->
            Text(row.name, color = TvColors.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(row.list) { item ->
                    TvPosterCard(
                        title = item.name,
                        posterUrl = item.posterUrl,
                        subtitle = item.type?.name,
                        onClick = { vm.openDetail(vm.selectedHomeProvider, item.url, item.name, item.posterUrl) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSearchScreen(vm: TvViewModel, onLaunchVoice: () -> Unit) {
    var draft by remember(vm.searchQuery) { mutableStateOf(vm.searchQuery) }
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                placeholder = { Text("Search movies, series, anime...", color = TvColors.TextMuted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.runSearch(draft) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvColors.Accent,
                    unfocusedBorderColor = TvColors.Outline,
                    focusedTextColor = TvColors.Text,
                    unfocusedTextColor = TvColors.Text,
                    focusedContainerColor = TvColors.Surface,
                    unfocusedContainerColor = TvColors.Surface,
                ),
                modifier = Modifier.weight(1f),
            )
            TvFocusButton(onClick = { vm.runSearch(draft) }, accent = true) { Text("Search") }
            TvFocusButton(onClick = onLaunchVoice) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Voice", modifier = Modifier.size(18.dp))
                    Text("Speak")
                }
            }
        }

        if (vm.searching) {
            Text("Searching ${vm.enabledApis.size} provider(s)...", color = TvColors.TextMuted, fontSize = 15.sp)
        } else if (vm.searchGroups.isEmpty() && vm.searchQuery.isNotBlank()) {
            Text("No results for \"${vm.searchQuery}\".", color = TvColors.TextMuted, fontSize = 16.sp)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            items(vm.searchGroups) { group ->
                Text(group.provider, color = TvColors.Text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(group.items) { item ->
                        TvPosterCard(
                            title = item.name,
                            posterUrl = item.posterUrl,
                            subtitle = item.type?.name,
                            onClick = { vm.openDetail(group.provider, item.url, item.name, item.posterUrl) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvContinueScreen(vm: TvViewModel) {
    val entries = vm.storeState.history.filterNot { it.finished }
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Continue watching", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (entries.isEmpty()) {
            Text("Nothing in progress yet.", color = TvColors.TextMuted, fontSize = 16.sp)
            return
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(152.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(entries) { entry ->
                TvPosterCard(
                    title = entry.showName,
                    posterUrl = entry.posterUrl,
                    subtitle = entry.itemTitle,
                    progress = entry.progress,
                    onClick = { vm.openDetail(entry.provider, entry.loadUrl, entry.showName, entry.posterUrl) },
                )
            }
        }
    }
}

@Composable
private fun TvMyListScreen(vm: TvViewModel) {
    val bookmarks = vm.storeState.bookmarks
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("My List", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (bookmarks.isEmpty()) {
            Text("No saved titles yet.", color = TvColors.TextMuted, fontSize = 16.sp)
            return
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(152.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            items(bookmarks) { item ->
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

@Composable
private fun TvDetailScreen(vm: TvViewModel, detailScreen: TvScreen.Detail) {
    val loaded = vm.detailLoaded
    val resp = loaded?.response
    var selectedSeason by remember(resp) { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize().background(TvColors.Background).padding(32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            val poster = resp?.posterUrl ?: detailScreen.fallbackPoster
            Box(
                modifier = Modifier
                    .width(180.dp)
                    .height(270.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvColors.Surface)
                    .border(1.dp, TvColors.Outline, RoundedCornerShape(12.dp)),
            ) {
                if (!poster.isNullOrBlank()) {
                    AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(resp?.name ?: detailScreen.fallbackTitle, color = TvColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(detailScreen.provider, color = TvColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                resp?.plot?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = TvColors.TextSecondary, fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
                if (vm.detailLoading) {
                    Text("Loading...", color = TvColors.TextMuted, fontSize = 15.sp)
                } else if (vm.detailError != null) {
                    Text(vm.detailError!!, color = TvColors.Danger, fontSize = 15.sp)
                } else if (loaded != null && loaded.items.isNotEmpty()) {
                    val primary = loaded.items.first()
                    val savedEntry = vm.storeState.history.firstOrNull { it.provider == detailScreen.provider && it.loadUrl == detailScreen.url && !it.finished }
                    val playTarget = savedEntry?.let { entry -> loaded.items.firstOrNull { it.data == entry.itemData } ?: primary } ?: primary
                    val resumeMs = if (savedEntry?.itemData == playTarget.data) savedEntry.positionMs else 0L
                    val title = resp?.name ?: detailScreen.fallbackTitle
                    val bookmarked = vm.isBookmarked(detailScreen.provider, detailScreen.url)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvFocusButton(
                            onClick = { vm.playItem(detailScreen.provider, detailScreen.url, title, poster, playTarget, loaded.items, resumeMs) },
                            accent = true,
                        ) { Text(if (resumeMs > 5000L) "Resume" else "Play") }
                        TvFocusButton(
                            onClick = { vm.toggleBookmark(detailScreen.provider, detailScreen.url, title, poster, typeOf(resp)) },
                            selected = bookmarked,
                        ) { Text(if (bookmarked) "In My List" else "+ My List") }
                        TvFocusButton(onClick = { vm.backFromDetail() }) { Text("Back") }
                    }
                } else {
                    TvFocusButton(onClick = { vm.backFromDetail() }) { Text("Back") }
                }
            }
        }

        if (loaded != null && loaded.items.size > 1) {
            val seasons = loaded.items.mapNotNull { it.season }.distinct().sorted()
            if (seasons.size > 1) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(seasons) { s ->
                        val active = (selectedSeason ?: seasons.first()) == s
                        TvFocusButton(onClick = { selectedSeason = s }, selected = active) { Text("Season $s", fontSize = 13.sp) }
                    }
                }
            }
            val currentSeason = if (seasons.size > 1) (selectedSeason ?: seasons.first()) else null
            val visibleItems = loaded.items.filter { currentSeason == null || it.season == currentSeason }
            val title = resp?.name ?: detailScreen.fallbackTitle
            val poster = resp?.posterUrl ?: detailScreen.fallbackPoster
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleItems) { ep ->
                    TvFocusButton(
                        onClick = { vm.playItem(detailScreen.provider, detailScreen.url, title, poster, ep, loaded.items, 0L) },
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(ep.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("Play", color = TvColors.TextSecondary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvPluginsScreen(vm: TvViewModel) {
    var codeInput by remember { mutableStateOf("") }
    var showKeypad by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<LoadedTvPlugin?>(null) }

    confirmDelete?.let { target ->
        val label = target.manifest.name ?: target.file.nameWithoutExtension
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(TvColors.SurfaceHigh)
                .border(2.dp, TvColors.Danger, RoundedCornerShape(12.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Delete plugin '$label'?", color = TvColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvFocusButton(onClick = { vm.uninstallPlugin(target); confirmDelete = null }, danger = true) { Text("Yes, Delete") }
                TvFocusButton(onClick = { confirmDelete = null }) { Text("Cancel") }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Plugins & Shortcodes", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TvFocusButton(onClick = { showKeypad = !showKeypad }, accent = true) {
                Text(if (showKeypad) "Hide Keypad" else "+ Add by Code / URL")
            }
            if (vm.storeState.settings.repositories.isNotEmpty()) {
                TvFocusButton(onClick = { vm.refreshRepositories() }) { Text("Refresh") }
            }
        }

        if (showKeypad || vm.storeState.settings.repositories.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Enter a CloudStream shortcode (e.g. 3737, megarepo) or GitHub repo URL:", color = TvColors.TextSecondary, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it },
                        singleLine = true,
                        placeholder = { Text("3737 or github.com/user/repo", color = TvColors.TextMuted) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = TvColors.Accent,
                            unfocusedBorderColor = TvColors.Outline,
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
                // Remote-friendly digit & quick clear pad so 5-way remotes can punch numeric codes without an on-screen keyboard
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

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (vm.installedPlugins.isNotEmpty()) {
                item { Text("Installed (${vm.installedPlugins.size})", color = TvColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                items(vm.installedPlugins) { plugin ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(TvColors.Surface).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(plugin.manifest.name ?: plugin.file.nameWithoutExtension, color = TvColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("v${plugin.manifest.version} · ${plugin.apis.joinToString { it.name }.ifBlank { "No providers" }}", color = TvColors.TextMuted, fontSize = 13.sp)
                        }
                        TvFocusButton(onClick = { confirmDelete = plugin }, danger = true) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                Text("Delete", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            vm.loadedRepos.forEach { repo ->
                item {
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${repo.name} (${repo.plugins.size})", color = TvColors.TextSecondary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TvFocusButton(onClick = { vm.removeRepository(repo.url) }, danger = true, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Text("Remove Repo", fontSize = 12.sp)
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
                        onInstall = { vm.installPlugin(entry) },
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
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(TvColors.Surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name ?: entry.internalName, color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                listOfNotNull("v${entry.version}", entry.language?.takeIf { it.isNotBlank() }, entry.tvTypes.takeIf { it.isNotEmpty() }?.joinToString("/")).joinToString(" · "),
                color = TvColors.TextMuted,
                fontSize = 12.sp,
            )
        }
        if (installed && !hasUpdate) {
            TvFocusButton(onClick = onDelete, danger = true) { Text("Delete", fontSize = 13.sp) }
        } else {
            TvFocusButton(onClick = onInstall, accent = !installed || hasUpdate, enabled = !busy) {
                Text(if (busy) "..." else if (hasUpdate) "Update" else "Install", fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun TvSettingsScreen(vm: TvViewModel, appVersion: String, onInstallApk: (File) -> Unit) {
    val settings = vm.storeState.settings
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Settings · Devuz TV $appVersion", color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        TvFocusButton(onClick = { vm.checkAppUpdates() }, accent = vm.availableUpdate != null) {
            Text(vm.availableUpdate?.let { "Update available: ${it.version} (Refresh)" } ?: "Check for Updates")
        }
        vm.availableUpdate?.let { upd ->
            TvFocusButton(
                onClick = { vm.downloadAndLaunchUpdate(onInstallApk) },
                accent = true,
                enabled = !vm.updatingApp,
            ) { Text(if (vm.updatingApp) "Downloading ${upd.version}..." else "Download & Install ${upd.version} APK") }
        }
        TvFocusButton(onClick = { vm.toggleAutoUpdate() }, selected = settings.checkAppUpdates) {
            Text("Auto-check Updates: ${if (settings.checkAppUpdates) "On" else "Off"}")
        }
        TvFocusButton(onClick = { vm.toggleUsagePing() }, selected = settings.shareAnonymousUsage) {
            Text("Anonymous Active-User Counter: ${if (settings.shareAnonymousUsage) "On" else "Off"}")
        }
    }
}

private fun typeOf(resp: LoadResponse?): String? = when (resp) {
    is MovieLoadResponse -> "Movie"
    is TvSeriesLoadResponse -> "Series"
    is AnimeLoadResponse -> "Anime"
    else -> null
}
