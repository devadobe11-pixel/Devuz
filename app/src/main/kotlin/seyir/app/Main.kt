package seyir.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath
import seyir.app.ui.BookmarksScreen
import seyir.app.ui.ButtonKind
import seyir.app.ui.CenteredLoading
import seyir.app.ui.DetailScreen
import seyir.app.ui.DownloadsScreen
import seyir.app.ui.GuideScreen
import seyir.app.ui.formatTime
import seyir.app.ui.HistoryScreen
import seyir.app.ui.HomeScreen
import seyir.app.ui.LinksDialog
import seyir.app.ui.PageGutter
import seyir.app.ui.PluginsScreen
import seyir.app.ui.QuietIconButton
import seyir.app.ui.SearchScreen
import seyir.app.ui.SettingsScreen
import seyir.app.ui.SeyirButton
import seyir.app.ui.SeyirColors
import seyir.app.ui.SeyirTheme
import seyir.app.ui.WatchPartyScreen
import seyir.app.ui.focusRing
import seyir.app.ui.player.PlayerScreen
import seyir.app.ui.player.handlePlayerKey
import androidx.compose.ui.awt.ComposeWindow
import seyir.core.AppDirs
import seyir.core.RotatingLogStream
import seyir.core.SeyirLog
import seyir.app.i18n.I18n
import seyir.app.i18n.LocalStrings
import seyir.app.i18n.UiStrings
import seyir.core.net.Network
import java.io.File
import java.io.PrintStream

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    redirectLogs()
    application {
        val state = rememberWindowState(size = DpSize(1440.dp, 900.dp))
        val scope = rememberCoroutineScope()
        val controller = remember { AppController(scope).also { it.start() } }
        DisposableEffect(Unit) { onDispose { controller.shutdown() } }
        // Pencere içinde yakalanmamış hata olursa Compose varsayılan olarak pencereyi kapatıyor
        // (tek pencere olduğu için uygulama da kapanıyor). Bunun yerine hata günlüğe yazılır ve
        // pencere sıfırdan kurulur; uygulama durumu AppController'da olduğu için kaybolmaz.
        var windowGeneration by remember { mutableIntStateOf(0) }
        val exceptionHandler = remember {
            WindowExceptionHandlerFactory {
                WindowExceptionHandler { error ->
                    controller.recoverFromUiError(error)
                    windowGeneration++
                }
            }
        }

        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides exceptionHandler) {
            key(windowGeneration) { MainWindow(controller, state) }
        }
    }
}

@Composable
private fun ApplicationScope.MainWindow(controller: AppController, state: WindowState) {
    val fullscreenRef = remember { arrayOfNulls<FullscreenController>(1) }
    Window(
        onCloseRequest = {
            controller.shutdown()
            exitApplication()
        },
        state = state,
        title = "Devuz",
        icon = painterResource("devuz.png"),
        // Önizleme aşaması: metin kutusundayken de çalışan bileşimler (Alt+Sol, Ctrl+F, F11); oynatıcı açıkken bütün
        // tuşlar oynatıcıya gider
        onPreviewKeyEvent = { event ->
            if (controller.playback.embedded.open) {
                handlePlayerKey(event, controller)
            } else {
                controller.handleShortcut(event, preview = true) { fullscreenRef[0]?.toggle() }
            }
        },
        // Gelen aşama: Esc ve "/" yalnız alt bileşenler (menü, pencere, metin kutusu) tüketmediyse
        onKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.key == androidx.compose.ui.input.key.Key.Escape && fullscreenRef[0]?.isFullscreen == true) {
                fullscreenRef[0]?.exit()
                true
            } else {
                controller.handleShortcut(event, preview = false) { fullscreenRef[0]?.toggle() }
            }
        },
    ) {
        val fullscreen = remember(window, state) {
            FullscreenController(window, state) { controller.playback.embedded.fullscreen = it }
        }
        fullscreenRef[0] = fullscreen
        LaunchedEffect(Unit) { DarkTitleBar.apply(window) }
        setSingletonImageLoaderFactory { context ->
            ImageLoader.Builder(context)
                // Posterler de engelli alan adlarında durduğu için uygulamanın ağ istemcisi kullanılır
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { ImageCallFactory })) }
                .memoryCache { MemoryCache.Builder().maxSizeBytes(160L * 1024 * 1024).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(AppDirs.data, "cache/images").toOkioPath())
                        .maxSizeBytes(300L * 1024 * 1024)
                        .build()
                }
                .crossfade(true)
                .build()
        }
        // Dil ayarı değişince bütün arayüz yeni metinlerle yeniden çizilir
        val strings = I18n.resolve(controller.settings.language)
        I18n.current = strings
        CompositionLocalProvider(LocalStrings provides strings) {
            SeyirTheme {
                Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    AppShell(controller, window, fullscreen)
                }
            }
        }
    }
}

/** Pencere kısayolunu işler; işlediyse true döner. */
private fun AppController.handleShortcut(event: KeyEvent, preview: Boolean, onToggleFullscreen: () -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val action = shortcutFor(
        key = event.key,
        codePoint = event.utf16CodePoint,
        alt = event.isAltPressed,
        ctrl = event.isCtrlPressed,
        preview = preview,
        overlayOpen = linksRequest != null || search.state.pickedDiscover != null || pluginActions.pickerRepository != null || watchParty.pendingPluginInstall != null,
        canGoBack = navigator.canGoBack,
    ) ?: return false
    when (action) {
        ShortcutAction.Back -> navigator.back()
        ShortcutAction.FocusSearch -> openSearch()
        ShortcutAction.ToggleFullscreen -> onToggleFullscreen()
    }
    return true
}

/**
 * Görsel istemcisi: OkHttp'nin varsayılan `okhttp/x` kimliği Cloudflare'e takıldığı için tarayıcı
 * User-Agent'ı ve (verilmemişse) görselin kendi sitesini Referer olarak ekler. İstemci her çağrıda
 * o anki [Network.client]'tan alınır; vekil/DoH ayarı değişince görseller de yeni ayarı kullanır.
 */
private object ImageCallFactory : okhttp3.Call.Factory {
    private class Cached(val base: okhttp3.OkHttpClient, val image: okhttp3.OkHttpClient)

    @Volatile
    private var cached: Cached? = null

    override fun newCall(request: okhttp3.Request): okhttp3.Call = imageClient().newCall(request)

    private fun imageClient(): okhttp3.OkHttpClient {
        val base = Network.client
        cached?.takeIf { it.base === base }?.let { return it.image }
        val image = base.newBuilder()
            .addInterceptor { chain ->
                val request = chain.request()
                val builder = request.newBuilder()
                if (request.header("User-Agent").isNullOrBlank()) builder.header("User-Agent", com.lagradost.cloudstream3.USER_AGENT)
                if (request.header("Referer").isNullOrBlank()) builder.header("Referer", "${request.url.scheme}://${request.url.host}/")
                chain.proceed(builder.build())
            }
            .build()
        cached = Cached(base, image)
        return image
    }
}

/**
 * Kütüphane ve eklenti günlükleri konsola ve `seyir.log` dosyasına gider; dosya 5 MB'ı aşınca
 * `seyir.1.log`'a döner (bir eski dosya tutulur). `java.util.logging` çıktısı da aynı yere akar.
 */
private fun redirectLogs() {
    val stream = PrintStream(RotatingLogStream(File(AppDirs.data, "seyir.log")), true, Charsets.UTF_8)
    System.setOut(stream)
    System.setErr(stream)
    SeyirLog.installJulBridge()
}

private data class NavItem(val screen: Screen, val label: (UiStrings) -> String, val icon: ImageVector, val selectedIcon: ImageVector)

private val navItems = listOf(
    NavItem(Screen.Home, { it.navHome }, Icons.Outlined.Home, Icons.Rounded.Home),
    NavItem(Screen.Search, { it.navSearch }, Icons.Outlined.Search, Icons.Rounded.Search),
    NavItem(Screen.History, { it.navContinue }, Icons.Outlined.History, Icons.Rounded.History),
    NavItem(Screen.Bookmarks, { it.navLibrary }, Icons.Outlined.Bookmarks, Icons.Rounded.Bookmarks),
    NavItem(Screen.Downloads, { it.navDownloads }, Icons.Outlined.FileDownload, Icons.Rounded.Download),
    NavItem(Screen.WatchParty, { it.navWatchParty }, Icons.Outlined.Group, Icons.Rounded.Group),
    NavItem(Screen.Plugins, { it.navPlugins }, Icons.Outlined.Extension, Icons.Rounded.Extension),
)

private val guideItem = NavItem(Screen.Guide, { it.navGuide }, Icons.AutoMirrored.Outlined.HelpOutline, Icons.AutoMirrored.Rounded.HelpOutline)
private val settingsItem = NavItem(Screen.Settings, { it.navSettings }, Icons.Outlined.Settings, Icons.Rounded.Settings)

@Composable
private fun AppShell(controller: AppController, window: ComposeWindow, fullscreen: FullscreenController) {
    val t = LocalStrings.current
    val navigator = controller.navigator
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0xFF190C11),
                    0.38f to SeyirColors.background,
                    1f to Color(0xFF090507),
                ),
            ),
        ) {
            TvTopNav(navigator, onWatchPartyClick = controller::openWatchParty, onBrandClick = controller::openSupport)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Geri düğmesi içerikten önce kurulur ki Tab sırasında içerikten önce gelsin; zIndex
                // ile yine de içeriğin üstünde çizilir
                if (navigator.canGoBack) {
                    Box(Modifier.zIndex(1f).padding(start = 24.dp, top = 18.dp)) {
                        QuietIconButton(Icons.AutoMirrored.Rounded.ArrowBack, t.back, filled = true, tint = SeyirColors.text) {
                            navigator.back()
                        }
                    }
                }
                if (!controller.ready) {
                    CenteredLoading(controller.status)
                } else {
                    when (val screen = navigator.current) {
                        Screen.Home -> HomeScreen(controller)
                        Screen.Search -> SearchScreen(controller)
                        Screen.History -> HistoryScreen(controller)
                        Screen.Bookmarks -> BookmarksScreen(controller)
                        Screen.Downloads -> DownloadsScreen(controller)
                        Screen.WatchParty -> WatchPartyScreen(controller)
                        Screen.Plugins -> PluginsScreen(controller)
                        Screen.Guide -> GuideScreen(controller)
                        Screen.Settings -> SettingsScreen(controller)
                        is Screen.Detail -> DetailScreen(controller, screen)
                    }
                }
            }
            StatusBar(controller)
        }
        // Uygulama içi oynatıcı bütün pencereyi kaplar
        if (controller.playback.embedded.open) PlayerScreen(controller, window, fullscreen)
    }
    controller.linksRequest?.let { context ->
        LinksDialog(controller, context, onDismiss = { controller.linksRequest = null })
    }
    val currentVer = controller.updates.currentVersion
    val whatsNewNotes = t.whatsNewBody(currentVer)
    if (controller.ready && shouldShowWhatsNew(currentVer, controller.settings.lastSeenVersion, whatsNewNotes != null)) {
        WhatsNewDialog(
            title = t.whatsNewTitle(currentVer),
            body = whatsNewNotes.orEmpty(),
            guideLabel = t.navGuide,
            confirmLabel = t.watchPartyGotIt,
            onOpenGuide = {
                controller.updateSettings { it.copy(lastSeenVersion = currentVer) }
                navigator.root(Screen.Guide)
            },
            onDismiss = {
                controller.updateSettings { it.copy(lastSeenVersion = currentVer) }
            },
        )
    }
}

internal fun shouldShowWhatsNew(currentVersion: String, lastSeenVersion: String, hasNotes: Boolean): Boolean =
    hasNotes && currentVersion.isNotBlank() && lastSeenVersion != currentVersion

@Composable
private fun WhatsNewDialog(
    title: String,
    body: String,
    guideLabel: String,
    confirmLabel: String,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.width(520.dp)
                .shadow(32.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(SeyirColors.surface)
                .border(1.dp, SeyirColors.hairline, shape)
                .padding(24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textSecondary)
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                SeyirButton(guideLabel, onOpenGuide, kind = ButtonKind.Quiet)
                Spacer(Modifier.width(10.dp))
                SeyirButton(confirmLabel, onDismiss, kind = ButtonKind.Primary)
            }
        }
    }
}

/** Apple TV tarzı üst gezinme çubuğu: solda Devuz logosu, ortada cam sekme kapsülü, sağda rehber ve ayarlar. */
@Composable
internal fun TvTopNav(
    navigator: Navigator,
    onWatchPartyClick: () -> Unit = { navigator.root(Screen.WatchParty) },
    onBrandClick: () -> Unit,
) {
    val root = navigator.stack.first()
    val brandInteraction = remember { MutableInteractionSource() }
    val brandHovered by brandInteraction.collectIsHoveredAsState()
    val brandShape = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth().height(68.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF1C0E13), SeyirColors.background)))
            .drawBehind {
                drawLine(SeyirColors.hairline, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .padding(horizontal = PageGutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(brandShape)
                .background(if (brandHovered) Color.White.copy(alpha = 0.09f) else Color.Transparent)
                .focusRing(brandInteraction, brandShape)
                .hoverable(brandInteraction)
                .clickable(brandInteraction, indication = null, role = Role.Button, onClick = onBrandClick)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Image(painterResource("devuz-mark.png"), "Devuz", Modifier.size(26.dp))
            Text("Devuz", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = SeyirColors.text)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.055f))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                navItems.forEach { item ->
                    TopNavTab(item, root == item.screen) {
                        if (item.screen == Screen.WatchParty) onWatchPartyClick() else navigator.root(item.screen)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TopNavUtilityButton(guideItem, root == guideItem.screen) { navigator.root(guideItem.screen) }
            TopNavUtilityButton(settingsItem, root == settingsItem.screen) { navigator.root(settingsItem.screen) }
        }
    }
}

@Composable
private fun TopNavTab(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    val background by animateColorAsState(
        when {
            selected -> SeyirColors.primarySurface
            hovered -> Color.White.copy(alpha = 0.11f)
            else -> Color.Transparent
        },
        tween(160),
    )
    val content = when {
        selected -> SeyirColors.onPrimarySurface
        hovered -> SeyirColors.text
        else -> SeyirColors.textSecondary
    }
    Row(
        Modifier.height(34.dp)
            .clip(shape)
            .background(background)
            .focusRing(interaction, shape)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(if (selected) item.selectedIcon else item.icon, null, tint = content, modifier = Modifier.size(17.dp))
        Text(
            item.label(LocalStrings.current),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = 0.sp,
            ),
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun TopNavUtilityButton(item: NavItem, selected: Boolean, onClick: () -> Unit) {
    val label = item.label(LocalStrings.current)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        when {
            selected -> SeyirColors.primarySurface
            hovered -> Color.White.copy(alpha = 0.14f)
            else -> Color.White.copy(alpha = 0.06f)
        },
        tween(150),
    )
    val tint = if (selected) SeyirColors.onPrimarySurface else if (hovered) SeyirColors.text else SeyirColors.textSecondary
    Box(
        Modifier.size(38.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, Color.White.copy(alpha = if (selected) 0f else 0.12f), CircleShape)
            .focusRing(interaction, CircleShape)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                this.contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (selected) item.selectedIcon else item.icon, null, tint = tint, modifier = Modifier.size(19.dp))
    }
}

/** Alt şerit: çalan içerik (bilgisayarda ya da televizyonda) ve son oynatma hatası. */
@Composable
private fun StatusBar(controller: AppController) {
    val t = LocalStrings.current
    val playing = controller.playback.nowPlaying
    val casting = controller.cast.state
    val error = controller.playback.lastError ?: controller.downloads.lastError ?: controller.uiError
    val update = controller.updates.ready?.takeIf { !controller.updates.dismissed }
    if (playing == null && casting == null && error == null && update == null) return
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(SeyirColors.surface)
            .drawBehind { drawLine(SeyirColors.hairline, Offset(0f, 0f), Offset(size.width, 0f), 1f) }
            .padding(start = PageGutter, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (casting != null) {
            CastControls(controller, casting)
        } else if (playing != null) {
            Icon(Icons.Rounded.PlayCircle, null, tint = SeyirColors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(t.nowPlaying, style = MaterialTheme.typography.labelMedium, color = SeyirColors.textMuted)
            Spacer(Modifier.width(10.dp))
            Text(
                playing, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            SeyirButton(t.stop, { controller.playback.stop() }, kind = ButtonKind.Quiet, icon = Icons.Rounded.Stop)
        } else if (error == null && update != null) {
            val isStaged = controller.updates.readyVersion == update.version
            Icon(Icons.Rounded.SystemUpdateAlt, null, tint = SeyirColors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                if (isStaged) t.appUpdateReady(update.version) else t.appReleased(update.version),
                Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            SeyirButton(t.later, { controller.updates.dismissed = true }, kind = ButtonKind.Quiet)
            Spacer(Modifier.width(8.dp))
            val buttonLabel = when {
                isStaged && controller.updates.willSelfRestart(update) -> t.restartToUpdate
                isStaged || seyir.core.AppUpdate.packageFor(update) != null -> t.update
                else -> t.releasePage
            }
            SeyirButton(
                buttonLabel,
                { controller.updates.install { controller.uiError = it } },
                kind = ButtonKind.Primary, icon = Icons.Rounded.SystemUpdateAlt, busy = controller.updates.installing,
            )
        } else if (error != null) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = SeyirColors.danger, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                error, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = SeyirColors.textSecondary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            QuietIconButton(Icons.Rounded.Close, t.close) {
                controller.playback.lastError = null
                controller.downloads.lastError = null
                controller.uiError = null
            }
        }
    }
}

/** Televizyonda çalan içerik: cihaz, başlık, konum ve kumanda düğmeleri. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.CastControls(controller: AppController, casting: CastState) {
    val t = LocalStrings.current
    val status = casting.status
    Icon(Icons.Rounded.CastConnected, null, tint = SeyirColors.accent, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(
        if (casting.connecting) t.deviceConnecting(casting.device) else casting.device,
        style = MaterialTheme.typography.labelMedium, color = SeyirColors.textMuted, maxLines = 1,
    )
    Spacer(Modifier.width(10.dp))
    Text(
        casting.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
    if (status != null && !casting.connecting) {
        Text(
            listOfNotNull(formatTime(status.position), status.duration?.let(::formatTime)).joinToString(" / "),
            style = MaterialTheme.typography.labelMedium, color = SeyirColors.textMuted,
        )
        Spacer(Modifier.width(12.dp))
        QuietIconButton(Icons.Rounded.Replay10, t.seekBack10) { controller.cast.seekBy(-10.0) }
        val paused = status.state == "PAUSED"
        QuietIconButton(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) t.resume else t.pause) {
            controller.cast.togglePause()
        }
        QuietIconButton(Icons.Rounded.Forward30, t.seekForward30) { controller.cast.seekBy(30.0) }
        Spacer(Modifier.width(4.dp))
    }
    SeyirButton(t.stop, { controller.cast.stop() }, kind = ButtonKind.Quiet, icon = Icons.Rounded.Stop)
}
