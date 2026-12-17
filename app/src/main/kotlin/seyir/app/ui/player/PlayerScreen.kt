package seyir.app.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.awt.ComposeDialog
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import seyir.app.AppController
import seyir.app.FullscreenController
import seyir.app.i18n.I18n
import seyir.app.i18n.LocalStrings
import seyir.app.i18n.UiStrings
import seyir.app.player.EmbeddedPlayer
import seyir.app.player.PlayerMenu
import seyir.app.player.ThumbnailSource
import seyir.app.ui.ButtonKind
import seyir.app.ui.SeyirButton
import seyir.app.ui.SeyirTextField
import seyir.app.ui.canDecreaseSubtitleScale
import seyir.app.ui.canIncreaseSubtitleScale
import seyir.app.ui.episodeCode
import seyir.app.ui.formatSubtitleScale
import seyir.app.ui.stepSubtitleScale
import seyir.core.Playable
import seyir.app.ui.SeyirColors
import seyir.app.ui.formatTime
import seyir.core.player.MediaTrack
import seyir.core.player.PlayerControls
import seyir.core.player.PlayerState
import java.awt.Component
import java.awt.Dialog
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyBoundsAdapter
import java.awt.event.HierarchyEvent
import java.awt.event.WindowStateListener
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Uygulama içi oynatıcı: video Seyir penceresini kaplar. mpv, pencereye gömülü yerel bir tuvale çizer; yerel pencere
 * Compose içeriğinin üstünde kaldığı için denetimler tuvalin üstüne oturan saydam, sahipli ayrı bir pencerede
 * çizilir. Fare olayları o pencereye gelir; klavye ana pencerede kalır ([handlePlayerKey]).
 */
@Composable
internal fun PlayerScreen(controller: AppController, window: ComposeWindow, fullscreen: FullscreenController) {
    val player = controller.playback.embedded
    val restoreOnDispose = remember(fullscreen) { !fullscreen.isFullscreen }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        SwingPanel(background = Color.Black, factory = { player.surface.canvas }, modifier = Modifier.fillMaxSize())
    }
    // Oynatıcıda tam ekrana geçildiyse kapatırken pencere durumuna dönülür
    DisposableEffect(fullscreen) {
        player.toggleFullscreen = { fullscreen.toggle() }
        player.exitFullscreen = { fullscreen.exit() }
        onDispose {
            player.toggleFullscreen = null
            player.exitFullscreen = null
            player.menu = null
            if (restoreOnDispose) fullscreen.exit()
        }
    }
    ControlsWindow(player.surface.canvas, window, focusable = controller.watchParty.chatOpen) {
        PlayerControlsLayer(
            controller = controller,
            player = player,
            fullscreen = player.fullscreen,
            onToggleFullscreen = { fullscreen.toggle() },
            owner = window,
        )
    }
}

/**
 * Oynatıcı açıkken ana pencerenin tuşları: oynat/duraklat, sarma, ses, tam ekran, bölüm geçişi. Arkadaki ekranlara
 * tuş gitmesin diye (Alt bileşimleri dışında) bütün tuşlar tüketilir.
 */
fun handlePlayerKey(event: KeyEvent, controller: AppController): Boolean {
    // Sistem ve pencere bileşimleri (Alt+F4, Ctrl+...) oynatıcıya değil pencereye kalır
    if (event.isAltPressed || event.isCtrlPressed) return false
    if (event.type != KeyEventType.KeyDown) return true
    val player = controller.playback.embedded
    val controls = player.controls
    val state = controls?.state?.value
    val locked = controller.watchParty.isParticipantLocked
    player.activity++
    when (event.key) {
        Key.Spacebar, Key.K, Key.MediaPlayPause -> if (!locked) controls?.togglePause() else player.showNotice(I18n.current.watchPartyHostOnlyNotice)
        Key.DirectionLeft -> if (!locked) controls?.seekBy(-SMALL_SEEK_S)
        Key.DirectionRight -> if (!locked) controls?.seekBy(SMALL_SEEK_S)
        Key.J -> if (!locked) controls?.seekBy(-LARGE_SEEK_S)
        Key.L -> if (!locked) controls?.seekBy(LARGE_SEEK_S)
        Key.DirectionUp -> state?.let { controls.setVolume(it.volume + VOLUME_STEP) }
        Key.DirectionDown -> state?.let { controls.setVolume(it.volume - VOLUME_STEP) }
        Key.M -> state?.let { controls.setMuted(!it.muted) }
        Key.F, Key.F11 -> player.toggleFullscreen?.invoke()
        Key.N -> if (!locked) { if (event.isShiftPressed) controller.playback.playerPrevious() else controller.playback.playerNext() }
        Key.MediaNext -> if (!locked) controller.playback.playerNext()
        Key.MediaPrevious -> if (!locked) controller.playback.playerPrevious()
        Key.Z -> adjustSubtitleDelay(controller, player, state, controls, -SUBTITLE_DELAY_STEP_S)
        Key.X -> adjustSubtitleDelay(controller, player, state, controls, SUBTITLE_DELAY_STEP_S)
        Key.C -> if (controls != null && state != null && state.subtitleTracks.isNotEmpty()) {
            controller.watchParty.onParticipantManualTrackPick()
            val active = state.subtitleTracks.firstOrNull { it.selected }
            if (active != null) {
                controls.selectSubtitle(null)
                controller.playback.rememberSubtitleChoice(null, enabled = false)
                player.showNotice(I18n.current.playerSubtitlesOffNotice)
            } else {
                val wanted = controller.playback.activeContext?.let {
                    controller.library.prefsFor(it.provider, it.loadUrl)?.subtitleLang
                } ?: controller.settings.subtitleLang
                val chosen = state.subtitleTracks.firstOrNull {
                    it.lang.equals(wanted, ignoreCase = true) || it.title.equals(wanted, ignoreCase = true)
                } ?: state.subtitleTracks.first()
                controls.selectSubtitle(chosen.id)
                controller.playback.rememberSubtitleChoice(chosen.lang ?: chosen.title, enabled = true)
                player.showNotice(I18n.current.playerSubtitlesOnNotice)
            }
        }
        Key.V -> if (controls != null && state != null && state.audioTracks.size > 1) {
            controller.watchParty.onParticipantManualTrackPick()
            val idx = state.audioTracks.indexOfFirst { it.selected }
            val next = state.audioTracks[(idx + 1) % state.audioTracks.size]
            controls.selectAudio(next.id)
            controller.playback.rememberAudioChoice(next.lang ?: next.title)
            player.showNotice("${I18n.current.playerAudio}: ${trackLabel(next, idx + 1, I18n.current)}")
        }
        // Esc sırayla: açık menüyü kapatır, tam ekrandan çıkar, oynatıcıyı kapatır
        Key.Escape -> when {
            controller.watchParty.chatOpen -> controller.watchParty.chatOpen = false
            player.menu != null -> player.menu = null
            player.fullscreen -> player.exitFullscreen?.invoke()
            else -> controller.playback.stop()
        }
        else -> Unit
    }
    return true
}

/**
 * Tuvalin üstüne oturan saydam, kenarsız, odak almayan pencere. Ana pencerenin sahipliğinde olduğu için onunla
 * birlikte küçülür ve hep onun üstünde durur; boyutu ve konumu tuvali izler.
 */
@Composable
private fun ControlsWindow(anchor: Component, owner: ComposeWindow, focusable: Boolean, content: @Composable () -> Unit) {
    DialogWindow(
        create = {
            ComposeDialog(owner, Dialog.ModalityType.MODELESS).apply {
                isUndecorated = true
                isTransparent = true
                // Klavye ana pencerede kalsın; sohbet kutusu açıkken odak alabilsin
                focusableWindowState = focusable
                if (anchor.isShowing) bounds = java.awt.Rectangle(anchor.locationOnScreen, anchor.size) else setSize(1, 1)
            }
        },
        dispose = { it.dispose() },
    ) {
        val dialog = window
        LaunchedEffect(focusable) {
            if (dialog.focusableWindowState != focusable) {
                dialog.focusableWindowState = focusable
                if (!focusable && !owner.isActive) owner.toFront()
            }
        }
        DisposableEffect(anchor, owner) {
            fun sync() {
                if (anchor.isShowing && anchor.width > 0 && anchor.height > 0) {
                    val target = java.awt.Rectangle(anchor.locationOnScreen, anchor.size)
                    if (dialog.bounds != target) dialog.bounds = target
                    if (!dialog.isVisible) dialog.isVisible = true
                } else if (dialog.isVisible) {
                    dialog.isVisible = false
                }
            }
            val components = object : ComponentAdapter() {
                override fun componentResized(e: ComponentEvent) = sync()
                override fun componentMoved(e: ComponentEvent) = sync()
                override fun componentShown(e: ComponentEvent) = sync()
                override fun componentHidden(e: ComponentEvent) = sync()
            }
            val ancestors = object : HierarchyBoundsAdapter() {
                override fun ancestorMoved(e: HierarchyEvent) = sync()
                override fun ancestorResized(e: HierarchyEvent) = sync()
            }
            val windowStates = WindowStateListener { sync() }
            anchor.addComponentListener(components)
            anchor.addHierarchyBoundsListener(ancestors)
            owner.addComponentListener(components)
            owner.addWindowStateListener(windowStates)
            sync()
            onDispose {
                anchor.removeComponentListener(components)
                anchor.removeHierarchyBoundsListener(ancestors)
                owner.removeComponentListener(components)
                owner.removeWindowStateListener(windowStates)
            }
        }
        // Tam ekran geçişi gibi olay kaçırılan durumlar için seyrek denetim
        LaunchedEffect(anchor) {
            while (true) {
                delay(400)
                if (anchor.isShowing) {
                    val target = java.awt.Rectangle(anchor.locationOnScreen, anchor.size)
                    if (dialog.bounds != target) dialog.bounds = target
                }
            }
        }
        content()
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PlayerControlsLayer(
    controller: AppController,
    player: EmbeddedPlayer,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    owner: ComposeWindow,
) {
    val t = LocalStrings.current
    val wp = controller.watchParty
    val locked = wp.isParticipantLocked
    val controls = player.controls
    val state by (controls?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(PlayerState()) }).collectAsState()

    var pointerActivity by remember { mutableLongStateOf(0L) }
    var idle by remember { mutableStateOf(false) }
    var hoveringBars by remember { mutableStateOf(false) }
    var menu by player::menu
    var flash by remember { mutableStateOf<Pair<Boolean, Long>?>(null) }
    LaunchedEffect(pointerActivity, player.activity) {
        idle = false
        delay(HIDE_AFTER_MS)
        idle = true
    }
    LaunchedEffect(menu) { if (menu == null) hoveringBars = false }
    val busy = player.preparing || controls == null || !state.loaded
    val visible = !idle || state.paused || menu != null || hoveringBars || busy || wp.chatOpen

    // Denetimler açıkken altyazı alt şeridin üstüne kayar (mpv'nin ölçeği pencere yüksekliğinin 720'de biridir)
    var layerHeight by remember { mutableIntStateOf(0) }
    val barPx = with(LocalDensity.current) { SUBTITLE_CLEARANCE.toPx() }
    LaunchedEffect(controls, visible, layerHeight) {
        if (controls == null || layerHeight <= 0) return@LaunchedEffect
        controls.setSubtitleMargin(if (visible) (barPx / layerHeight * 720).roundToInt() else DEFAULT_SUBTITLE_MARGIN)
    }
    LaunchedEffect(player.thumbnails, state.loaded, state.duration) {
        val source = player.thumbnails ?: return@LaunchedEffect
        if (state.loaded && state.duration != null) {
            delay(WARMUP_AFTER_LOAD_MS)
            source.warmUp(state)
        }
    }

    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { layerHeight = it.height }
            // Tamamen saydam nokta fareyi alttaki pencereye geçirir; neredeyse saydam zemin olayları bu katmanda tutar
            .background(Color.Black.copy(alpha = 0.004f))
            .pointerHoverIcon(if (visible) PointerIcon.Default else HiddenCursor)
            .onPointerEvent(PointerEventType.Move) { pointerActivity++ }
            .onPointerEvent(PointerEventType.Enter) { pointerActivity++ }
            .onPointerEvent(PointerEventType.Exit) {
                hoveringBars = false
                idle = true
            }
            .onPointerEvent(PointerEventType.Press) { if (!wp.chatOpen && !owner.isActive) owner.toFront() }
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (dy != 0f && controls != null) controls.setVolume(state.volume - dy.coerceIn(-3f, 3f) * VOLUME_STEP)
                pointerActivity++
            }
            .pointerInput(controls, locked) {
                detectTapGestures(
                    onTap = {
                        if (menu != null) {
                            menu = null
                        } else if (!locked && controls != null && state.loaded) {
                            controls.togglePause()
                            flash = !state.paused to System.nanoTime()
                        } else if (locked) {
                            player.showNotice(t.watchPartyHostOnlyNotice)
                        }
                    },
                    onDoubleTap = { onToggleFullscreen() },
                )
            },
    ) {
        // Denetimler görünürken üstte ve altta siyaha doğru koyulaşan geçiş: açık renkli sahnelerde de başlık ve
        // çubuk okunur. Yalnız boya; fare olaylarını almaz
        AnimatedVisibility(visible, Modifier.fillMaxSize(), enter = fadeIn(tween(220)), exit = fadeOut(tween(340))) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(TOP_SCRIM_HEIGHT).background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.72f),
                            0.5f to Color.Black.copy(alpha = 0.32f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BOTTOM_SCRIM_HEIGHT).background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Black.copy(alpha = 0.38f),
                            1f to Color.Black.copy(alpha = 0.82f),
                        ),
                    ),
                )
            }
        }

        // Üst şerit: geri, başlık ve Birlikte İzle
        AnimatedVisibility(
            visible,
            Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 4 },
            exit = fadeOut(tween(240)) + slideOutVertically(tween(240)) { -it / 4 },
        ) {
            TopBar(controller, player, onBack = { controller.playback.stop() }, onHover = { hoveringBars = it })
        }

        // Ortada: hazırlanırken/önbellek beklenirken dönen gösterge, hazır olduğunda Apple TV yüzen orta denetimler
        if (busy || state.buffering) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(Modifier.size(48.dp), color = Color.White, strokeWidth = 3.5.dp, trackColor = Color.White.copy(alpha = 0.16f))
                if (player.preparing) {
                    Spacer(Modifier.height(16.dp))
                    Text(t.playerPreparing, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
        AnimatedVisibility(
            visible && !busy && !state.buffering && !locked && menu == null && !wp.chatOpen,
            Modifier.align(Alignment.Center),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            CenterTransport(
                paused = state.paused,
                playLabel = if (state.paused) t.play else t.pause,
                backLabel = t.seekBack10,
                forwardLabel = t.playerForward10,
                onTogglePlay = { controls?.togglePause() },
                onBack10 = { controls?.seekBy(-LARGE_SEEK_S) },
                onForward10 = { controls?.seekBy(LARGE_SEEK_S) },
            )
        }
        flash?.let { (playing, id) -> CenterFlash(playing, id, Modifier.align(Alignment.Center)) }

        // Kısa ileti (kaynak değişti, sıradaki bölüm)
        NoticePill(player, Modifier.align(Alignment.TopCenter).padding(top = 84.dp))

        // Yüzen emoji tepkileri (box/isim yok, < 1 sn içinde yükselip kaybolur)
        if (wp.active && wp.reactions.isNotEmpty()) {
            ReactionOverlay(
                wp.reactions,
                Modifier.align(Alignment.BottomStart).padding(start = 36.dp, bottom = if (visible) 212.dp else 80.dp),
            )
        }

        // Sohbet kapalıyken gelen son mesaj için 2.5 sn önizleme
        if (wp.active && !wp.chatOpen) {
            ChatPeekPill(
                wp.chatPeek,
                Modifier.align(Alignment.BottomStart).padding(start = 32.dp, bottom = if (visible) 168.dp else 36.dp),
            )
        }

        // Bölüm sonuna doğru "sıradaki bölüm" düğmesi (yalnız kurucu / tek başına)
        val remaining = state.duration?.let { d -> state.position?.let { d - it } }
        val upNext = player.nextTitle?.takeIf { !locked && state.loaded && !player.preparing && remaining != null && remaining <= UP_NEXT_BEFORE_END_S }
        AnimatedVisibility(
            upNext != null,
            Modifier.align(Alignment.BottomEnd).padding(end = 32.dp, bottom = if (visible) 168.dp else 40.dp),
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
        ) {
            UpNextCard(upNext.orEmpty()) { controller.playback.playerNext() }
        }

        // Alt şerit: yüzen cam kontrol kapsülü
        AnimatedVisibility(
            visible,
            Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 4 },
            exit = fadeOut(tween(240)) + slideOutVertically(tween(240)) { it / 4 },
        ) {
            BottomBar(
                state = state,
                controls = controls,
                player = player,
                locked = locked,
                showReactions = wp.active,
                onSendReaction = wp::sendReaction,
                fullscreen = fullscreen,
                menu = menu,
                onMenu = { menu = if (menu == it) null else it },
                onToggleFullscreen = onToggleFullscreen,
                onNext = { controller.playback.playerNext() },
                onPrevious = { controller.playback.playerPrevious() },
                onHover = { hoveringBars = it },
            )
        }

        if (wp.active && wp.chatOpen) {
            WatchPartyChatDrawer(
                controller = controller,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 80.dp, end = 28.dp, bottom = 152.dp),
                onClose = { wp.chatOpen = false },
                onHover = { hoveringBars = it },
            )
        }

        menu?.let { open ->
            if (open == PlayerMenu.Episodes) {
                EpisodesDrawer(
                    controller, player,
                    Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 28.dp, bottom = 152.dp),
                    onClose = { menu = null },
                    onHover = { hoveringBars = it },
                )
            } else if (controls != null) {
                MenuPanel(
                    open, state, controls, controller, player, t,
                    Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 152.dp),
                    onPicked = { menu = null },
                    onHover = { hoveringBars = it },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CenterTransport(
    paused: Boolean,
    playLabel: String,
    backLabel: String,
    forwardLabel: String,
    onTogglePlay: () -> Unit,
    onBack10: () -> Unit,
    onForward10: () -> Unit,
) {
    Row(
        Modifier.pointerInput(Unit) { detectTapGestures { } },
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerIconButton(Icons.Rounded.Replay10, backLabel, size = 50.dp, iconSize = 26.dp, glass = true, onClick = onBack10)
        PlayerIconButton(
            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            playLabel,
            size = 76.dp,
            iconSize = 38.dp,
            glass = true,
            onClick = onTogglePlay,
        )
        PlayerIconButton(Icons.Rounded.Forward10, forwardLabel, size = 50.dp, iconSize = 26.dp, glass = true, onClick = onForward10)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TopBar(controller: AppController, player: EmbeddedPlayer, onBack: () -> Unit, onHover: (Boolean) -> Unit) {
    val t = LocalStrings.current
    val wp = controller.watchParty
    val textShadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 8f)
    Row(
        Modifier.fillMaxWidth()
            .padding(start = 28.dp, end = 28.dp, top = 22.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.onPointerEvent(PointerEventType.Enter) { onHover(true) }
                .onPointerEvent(PointerEventType.Exit) { onHover(false) }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            PlayerIconButton(Icons.AutoMirrored.Rounded.ArrowBack, t.back, size = 42.dp, iconSize = 22.dp, glass = true, onClick = onBack)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                player.title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, shadow = textShadow),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            player.subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = textShadow),
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.onPointerEvent(PointerEventType.Enter) { onHover(true) }
                .onPointerEvent(PointerEventType.Exit) { onHover(false) }
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (!wp.active) {
                SeyirButton(t.watchPartyTitle, { wp.createRoom() }, kind = ButtonKind.Secondary, busy = wp.busy, icon = Icons.Rounded.Group)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${wp.code.orEmpty()} · ${wp.members.size}/4",
                        Modifier.appleGlass(RoundedCornerShape(50))
                            .clickable {
                                val code = wp.code.orEmpty()
                                Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(code), null)
                                player.showNotice("${t.watchPartyCopied}: $code")
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Box {
                        PlayerIconButton(
                            Icons.AutoMirrored.Rounded.Chat,
                            t.watchPartyChat,
                            size = 42.dp,
                            iconSize = 20.dp,
                            active = wp.chatOpen,
                            glass = true,
                        ) {
                            wp.chatOpen = !wp.chatOpen
                            if (wp.chatOpen) {
                                wp.unreadChat = false
                                wp.chatPeek = null
                            }
                        }
                        if (wp.unreadChat && !wp.chatOpen) {
                            Box(Modifier.align(Alignment.TopEnd).offset(x = (-5).dp, y = 5.dp).size(9.dp).clip(CircleShape).background(Color.White))
                        }
                    }
                    SeyirButton(
                        if (wp.isHost) t.watchPartyEnd else t.watchPartyLeave,
                        onClick = { if (wp.isHost) wp.endParty() else wp.leaveParty() },
                        kind = ButtonKind.Secondary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BottomBar(
    state: PlayerState,
    controls: PlayerControls?,
    player: EmbeddedPlayer,
    locked: Boolean,
    showReactions: Boolean,
    onSendReaction: (String) -> Unit,
    fullscreen: Boolean,
    menu: PlayerMenu?,
    onMenu: (PlayerMenu) -> Unit,
    onToggleFullscreen: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onHover: (Boolean) -> Unit,
) {
    val t = LocalStrings.current
    val enabled = controls != null && state.loaded && !locked
    val position = state.position
    val duration = state.duration
    val timeStyle = MaterialTheme.typography.labelMedium.copy(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
        letterSpacing = 0.2.sp,
    )
    Box(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 16.dp, bottom = 22.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .appleGlass(RoundedCornerShape(22.dp), elevated = true)
                .onPointerEvent(PointerEventType.Enter) {
                    onHover(true)
                    player.thumbnails?.warmUp(state)
                }
                .onPointerEvent(PointerEventType.Exit) { onHover(false) }
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            SeekBar(
                position = position,
                duration = duration,
                cachedUntil = state.cachedUntil,
                enabled = enabled,
                onSeek = { controls?.seekTo(it) },
                thumbnails = player.thumbnails,
                state = state,
            )
            if (position != null || duration != null) {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        position?.let(::formatTime).orEmpty(),
                        style = timeStyle,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Text(
                        when {
                            duration != null && position != null -> "-${formatTime((duration - position).coerceAtLeast(0.0))}"
                            duration != null -> formatTime(duration)
                            else -> ""
                        },
                        style = timeStyle,
                        color = Color.White.copy(alpha = 0.62f),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                PlayerIconButton(
                    if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (state.paused) t.play else t.pause,
                    size = 40.dp, iconSize = 24.dp, enabled = enabled,
                ) { controls?.togglePause() }
                VolumeControl(state, controls)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (showReactions) {
                        Row(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            QUICK_EMOJIS.forEach { emoji ->
                                Box(
                                    Modifier.clip(RoundedCornerShape(50))
                                        .clickable { onSendReaction(emoji) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    Text(emoji, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
                if (!locked) {
                    player.previousTitle?.let { title ->
                        PlayerIconButton(Icons.Rounded.SkipPrevious, "${t.playerPreviousEpisode}: $title", size = 38.dp, iconSize = 22.dp, onClick = onPrevious)
                    }
                    player.nextTitle?.let { title ->
                        PlayerIconButton(Icons.Rounded.SkipNext, "${t.playerNextEpisode}: $title", size = 38.dp, iconSize = 22.dp, onClick = onNext)
                    }
                    if (player.episodes.size > 1) {
                        PlayerIconButton(Icons.Rounded.VideoLibrary, t.playerEpisodes, size = 38.dp, iconSize = 21.dp, active = menu == PlayerMenu.Episodes) {
                            onMenu(PlayerMenu.Episodes)
                        }
                    }
                }
                if (player.sources.size > 1 || player.providerOptions.size > 1 || player.providerOptionsLoading) {
                    PlayerIconButton(Icons.Rounded.Dns, t.playerSources, size = 38.dp, iconSize = 20.dp, active = menu == PlayerMenu.Sources) { onMenu(PlayerMenu.Sources) }
                }
                if (state.subtitleTracks.isNotEmpty()) {
                    PlayerIconButton(
                        Icons.Rounded.Subtitles, t.playerSubtitles,
                        size = 38.dp, iconSize = 21.dp,
                        active = menu == PlayerMenu.Subtitles,
                        dimmed = state.subtitleTracks.none { it.selected },
                    ) { onMenu(PlayerMenu.Subtitles) }
                }
                if (state.audioTracks.size > 1) {
                    PlayerIconButton(Icons.Rounded.Audiotrack, t.playerAudio, size = 38.dp, iconSize = 21.dp, active = menu == PlayerMenu.Audio) { onMenu(PlayerMenu.Audio) }
                }
                val resolutionLabel = state.currentQuality?.label
                    ?: state.videoHeight?.takeIf { it > 0 }?.let { "${it}p" }
                if (controls != null && state.loaded && (state.qualities.size > 1 || resolutionLabel != null || player.sources.size > 1)) {
                    ResolutionPillButton(
                        label = resolutionLabel ?: t.playerQuality,
                        active = menu == PlayerMenu.Quality,
                        onClick = { onMenu(PlayerMenu.Quality) },
                    )
                }
                PlayerIconButton(Icons.Rounded.Settings, t.playerSettings, size = 38.dp, iconSize = 21.dp, active = menu == PlayerMenu.Settings, enabled = controls != null) {
                    onMenu(PlayerMenu.Settings)
                }
                PlayerIconButton(
                    if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    if (fullscreen) t.playerExitFullscreen else t.playerFullscreen,
                    size = 38.dp, iconSize = 22.dp,
                    onClick = onToggleFullscreen,
                )
            }
        }
    }
}

@Composable
private fun ResolutionPillButton(label: String, active: Boolean, onClick: () -> Unit) {
    val t = LocalStrings.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.padding(horizontal = 4.dp)
            .clip(shape)
            .background(
                when {
                    active -> Color.White
                    hovered -> Color.White.copy(alpha = 0.20f)
                    else -> Color.White.copy(alpha = 0.11f)
                },
            )
            .border(1.dp, Color.White.copy(alpha = if (active) 0f else 0.18f), shape)
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = t.playerQuality }
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
            color = if (active) Color(0xFF101014) else Color.White,
            maxLines = 1,
        )
    }
}

/** Sesi kapat düğmesi; üzerine gelince yanında ses çubuğu açılır. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun VolumeControl(state: PlayerState, controls: PlayerControls?) {
    val t = LocalStrings.current
    var hovered by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (hovered) 96.dp else 0.dp, tween(180))
    Row(
        Modifier.onPointerEvent(PointerEventType.Enter) { hovered = true }.onPointerEvent(PointerEventType.Exit) { hovered = false },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val silent = state.muted || state.volume <= 0.5
        PlayerIconButton(
            if (silent) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
            if (state.muted) t.playerUnmute else t.playerMute,
            enabled = controls != null,
        ) { controls?.setMuted(!state.muted) }
        Box(Modifier.width(width).height(32.dp), contentAlignment = Alignment.CenterStart) {
            if (width > 8.dp) {
                ThinSlider(
                    fraction = if (state.muted) 0f else (state.volume / 100.0).toFloat().coerceIn(0f, 1f),
                    onChange = { controls?.setVolume(it * 100.0) },
                    modifier = Modifier.width(88.dp),
                )
            }
        }
    }
}

/**
 * İlerleme çubuğu: önbellekteki kısım açık, izlenen kısım vurgu renginde. Üzerine gelince kalınlaşır ve imlecin
 * altındaki zamanı gösterir; sürükleyince bırakılan yere sarar.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SeekBar(
    position: Double?,
    duration: Double?,
    cachedUntil: Double?,
    enabled: Boolean,
    onSeek: (Double) -> Unit,
    thumbnails: ThumbnailSource?,
    state: PlayerState,
    modifier: Modifier = Modifier,
) {
    var width by remember { mutableIntStateOf(1) }
    var hoverX by remember { mutableStateOf<Float?>(null) }
    var preview by remember(thumbnails) { mutableStateOf<ImageBitmap?>(null) }
    var previewBucket by remember(thumbnails) { mutableStateOf<Long?>(null) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val total = duration?.takeIf { it > 0 }
    val canSeek = enabled && total != null
    val currentTotal by rememberUpdatedState(total)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val progress = dragFraction ?: if (total != null && position != null) (position / total).toFloat().coerceIn(0f, 1f) else 0f
    val buffered = if (total != null && cachedUntil != null) (cachedUntil / total).toFloat().coerceIn(0f, 1f) else 0f
    val active = canSeek && (hoverX != null || dragFraction != null)
    val thickness by animateDpAsState(if (active) 6.dp else 4.dp, tween(120))
    val thumb by animateFloatAsState(if (active) 1f else 0f, tween(120))
    val density = LocalDensity.current
    fun fractionAt(x: Float) = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)

    Box(
        modifier.fillMaxWidth().height(26.dp)
            .onSizeChanged { width = it.width }
            .onPointerEvent(PointerEventType.Move) { hoverX = it.changes.firstOrNull()?.position?.x }
            .onPointerEvent(PointerEventType.Exit) { hoverX = null }
            .pointerInput(canSeek) {
                if (!canSeek) return@pointerInput
                awaitEachGesture {
                    val activeTotal = currentTotal ?: return@awaitEachGesture
                    val down = awaitFirstDown()
                    dragFraction = fractionAt(down.position.x)
                    down.consume()
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            dragFraction = fractionAt(change.position.x)
                            hoverX = change.position.x
                            change.consume()
                        }
                        dragFraction?.let { currentOnSeek(it * activeTotal) }
                    } finally {
                        dragFraction = null
                    }
                }
            }
            .semantics { contentDescription = "seek" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(thickness)) {
            val radius = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.18f), cornerRadius = radius)
            if (buffered > 0f) drawRoundRect(Color.White.copy(alpha = 0.34f), size = Size(size.width * buffered, size.height), cornerRadius = radius)
            if (progress > 0f) drawRoundRect(Color.White, size = Size(size.width * progress, size.height), cornerRadius = radius)
        }
        if (thumb > 0f) {
            val thumbPx = with(density) { 14.dp.toPx() }
            Box(
                Modifier.offset { IntOffset((progress * width - thumbPx / 2).roundToInt(), 0) }
                    .size(14.dp * thumb).shadow(8.dp, CircleShape).clip(CircleShape).background(Color.White),
            )
        }
        val hover = hoverX
        val hoverSeconds = if (active && hover != null) fractionAt(hover) * total else null
        val hoverBucket = hoverSeconds?.let { sec -> thumbnails?.bucketOf(sec) ?: (sec / 2).toLong() }
        val latestHoverSeconds by rememberUpdatedState(hoverSeconds)
        val latestHoverBucket by rememberUpdatedState(hoverBucket)
        val latestState by rememberUpdatedState(state)
        LaunchedEffect(thumbnails) {
            val source = thumbnails ?: return@LaunchedEffect
            // Conflate + pace instead of cancelling so previews keep updating continuously while scrubbing
            snapshotFlow { latestHoverBucket }
                .conflate()
                .collect { bucket ->
                    if (bucket == null) {
                        preview = null
                        previewBucket = null
                        return@collect
                    }
                    val seconds = latestHoverSeconds ?: return@collect
                    source.cached(seconds)?.let {
                        preview = it
                        previewBucket = bucket
                        return@collect
                    }
                    source.request(seconds, latestState) { bitmap ->
                        preview = bitmap
                        previewBucket = bucket
                    }
                    delay(PREVIEW_POLL_MS)
                }
        }
        if (hoverSeconds != null && hover != null) {
            val hasThumbs = thumbnails != null
            val cachedNow = thumbnails?.cached(hoverSeconds)
            val nearPreview = preview?.takeIf {
                hasThumbs && hoverBucket != null && previewBucket != null && abs(hoverBucket - previewBucket!!) <= 2L
            }
            val exactImage = cachedNow ?: nearPreview
            val fallbackImage = if (hasThumbs) exactImage ?: preview else null
            val loading = hasThumbs && exactImage == null
            val aspect = state.videoWidth?.takeIf { it > 0 }?.let { w ->
                state.videoHeight?.takeIf { it > 0 }?.let { h -> h.toFloat() / w }
            } ?: (9f / 16f)
            val boxWidth = if (hasThumbs) PREVIEW_WIDTH else 68.dp
            val imageHeight = PREVIEW_WIDTH * aspect
            val gapPx = with(density) { 10.dp.roundToPx() }
            val popupShape = RoundedCornerShape(12.dp)
            Column(
                Modifier.align(Alignment.TopStart)
                    .zIndex(1f)
                    .layout { measurable, _ ->
                        // Measure unconstrained so SeekBar's 26.dp height never squishes the preview popup
                        val placeable = measurable.measure(Constraints())
                        layout(0, 0) {
                            val px = (hover - placeable.width / 2f)
                                .roundToInt()
                                .coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                            placeable.placeRelative(px, -(placeable.height + gapPx))
                        }
                    }
                    .width(boxWidth)
                    .appleGlass(popupShape, elevated = true),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (hasThumbs) {
                    if (fallbackImage != null) {
                        Box(Modifier.width(PREVIEW_WIDTH).height(imageHeight)) {
                            Image(fallbackImage, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            if (loading) {
                                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)))
                                CircularProgressIndicator(
                                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp),
                                    strokeWidth = 1.8.dp,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    } else {
                        Box(
                            Modifier.width(PREVIEW_WIDTH).height(imageHeight).background(Color(0xFF1A1A24)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White.copy(alpha = 0.5f))
                        }
                    }
                }
                Text(
                    formatTime(hoverSeconds),
                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
    }
}

/** Ses için ince kaydırıcı. */
@Composable
private fun ThinSlider(fraction: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier) {
    var width by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableFloatStateOf(-1f) }
    val shown = if (dragging >= 0f) dragging else fraction
    val density = LocalDensity.current
    Box(
        modifier.height(24.dp)
            .onSizeChanged { width = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun at(x: Float) = (x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    dragging = at(down.position.x)
                    onChange(dragging)
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        dragging = at(change.position.x)
                        onChange(dragging)
                        change.consume()
                    }
                    dragging = -1f
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            val radius = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.25f), cornerRadius = radius)
            drawRoundRect(Color.White, size = Size(size.width * shown, size.height), cornerRadius = radius)
        }
        val thumbPx = with(density) { 12.dp.toPx() }
        Box(
            Modifier.offset { IntOffset((shown * width - thumbPx / 2).roundToInt(), 0) }
                .size(12.dp).clip(CircleShape).background(Color.White),
        )
    }
}

/** Oynatıcı düğmesi: yuvarlak, üzerine gelince hafif zemin; [active] açık menünün düğmesi. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    description: String,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    iconSize: androidx.compose.ui.unit.Dp = 26.dp,
    enabled: Boolean = true,
    active: Boolean = false,
    dimmed: Boolean = false,
    glass: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        active -> Color(0xFF101014)
        dimmed && !hovered -> Color.White.copy(alpha = 0.56f)
        else -> Color.White
    }
    androidx.compose.foundation.TooltipArea(
        tooltip = {
            Text(
                description,
                Modifier.appleGlass(RoundedCornerShape(10.dp), elevated = true).padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        },
        delayMillis = 500,
        tooltipPlacement = androidx.compose.foundation.TooltipPlacement.ComponentRect(
            anchor = Alignment.TopCenter, alignment = Alignment.TopCenter, offset = androidx.compose.ui.unit.DpOffset(0.dp, (-8).dp),
        ),
    ) {
        val baseModifier = Modifier.size(size).let { base ->
            when {
                active -> base.clip(CircleShape).background(Color.White)
                glass -> base.appleGlass(CircleShape).let { g ->
                    if (hovered && enabled) g.background(Color.White.copy(alpha = 0.14f)) else g
                }
                else -> base.clip(CircleShape).background(if (hovered && enabled) Color.White.copy(alpha = 0.15f) else Color.Transparent)
            }
        }
        Box(
            baseModifier
                .hoverable(interaction)
                .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
        }
    }
}

/** Dokununca ortada kısa süre görünüp kaybolan oynat/duraklat işareti. */
@Composable
private fun CenterFlash(playing: Boolean, id: Long, modifier: Modifier) {
    var shown by remember(id) { mutableStateOf(true) }
    LaunchedEffect(id) {
        delay(80)
        shown = false
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 0 else 520))
    val scale by animateFloatAsState(if (shown) 1f else 1.35f, tween(if (shown) 0 else 520))
    if (alpha <= 0.01f) return
    Box(
        modifier.size(84.dp * scale).clip(CircleShape)
            .background(Color(0xAA1C1C22).copy(alpha = 0.72f * alpha))
            .border(1.dp, Color.White.copy(alpha = 0.24f * alpha), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (playing) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null,
            tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(42.dp * scale),
        )
    }
}

@Composable
private fun NoticePill(player: EmbeddedPlayer, modifier: Modifier) {
    val notice = player.notice
    var shown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(notice?.id) {
        val text = notice?.text ?: return@LaunchedEffect
        shown = text
        delay(NOTICE_MS)
        shown = null
    }
    AnimatedVisibility(shown != null, modifier, enter = fadeIn(tween(180)), exit = fadeOut(tween(300))) {
        Text(
            shown.orEmpty(),
            Modifier.appleGlass(RoundedCornerShape(50), elevated = true).padding(horizontal = 18.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
        )
    }
}

/** Bölüm sonuna doğru sağ altta çıkan "Sıradaki bölüm" kartı. */
@Composable
private fun UpNextCard(title: String, onClick: () -> Unit) {
    val t = LocalStrings.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.appleGlass(RoundedCornerShape(18.dp), elevated = true)
            .let { if (hovered) it.background(Color.White.copy(alpha = 0.12f)) else it }
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.SkipNext, null, tint = Color(0xFF101014), modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(t.playerUpNext, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.72f))
            Text(
                title, Modifier.widthLimit(), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun Modifier.widthLimit() = this.then(Modifier.heightIn(max = 40.dp)).then(Modifier.width(220.dp))

/** Altyazı, ses ya da ayarlar (kalite, hız) menüsü. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MenuPanel(
    menu: PlayerMenu,
    state: PlayerState,
    controls: PlayerControls,
    controller: AppController,
    player: EmbeddedPlayer,
    t: UiStrings,
    modifier: Modifier,
    onPicked: () -> Unit,
    onHover: (Boolean) -> Unit,
) {
    Column(
        modifier.width(304.dp).heightIn(max = 420.dp)
            .appleGlass(RoundedCornerShape(18.dp), elevated = true)
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Exit) { onHover(false) }
            .pointerInput(Unit) { detectTapGestures { } }
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
    ) {
        val locked = controller.watchParty.isParticipantLocked
        when (menu) {
            PlayerMenu.Subtitles -> {
                MenuHeader(t.playerSubtitles)
                if (locked) {
                    MenuItem(t.watchPartyFollowHost, selected = controller.watchParty.followHostTracks) {
                        controller.watchParty.toggleFollowHostTracks(!controller.watchParty.followHostTracks)
                        onPicked()
                    }
                }
                MenuItem(t.playerSubtitlesOff, selected = state.subtitleTracks.none { it.selected }) {
                    controller.watchParty.onParticipantManualTrackPick()
                    controls.selectSubtitle(null)
                    controller.playback.rememberSubtitleChoice(null, enabled = false)
                    onPicked()
                }
                state.subtitleTracks.forEachIndexed { index, track ->
                    MenuItem(trackLabel(track, index, t), trackDetail(track), selected = track.selected) {
                        controller.watchParty.onParticipantManualTrackPick()
                        controls.selectSubtitle(track.id)
                        controller.playback.rememberSubtitleChoice(track.lang ?: track.title, enabled = true)
                        onPicked()
                    }
                }
                MenuItem("Load subtitle file…", "SRT · VTT · ASS · SUB", selected = false) {
                    onPicked()
                    controller.scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Load subtitle file", java.awt.FileDialog.LOAD).apply {
                            file = "*.srt;*.vtt;*.ass;*.ssa;*.sub"
                            setFilenameFilter { _, name ->
                                val lower = name.lowercase()
                                lower.endsWith(".srt") || lower.endsWith(".vtt") || lower.endsWith(".ass") || lower.endsWith(".ssa") || lower.endsWith(".sub")
                            }
                            isVisible = true
                        }
                        val chosen = dialog.file ?: return@launch
                        val subFile = java.io.File(dialog.directory, chosen)
                        if (subFile.isFile) {
                            controller.watchParty.onParticipantManualTrackPick()
                            controls.addSubtitle(subFile.absolutePath, subFile.nameWithoutExtension)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                MenuHeader(t.playerSubtitleSize)
                val current = controller.settings.subtitleScale
                fun step(delta: Int) {
                    val next = stepSubtitleScale(current, delta)
                    controls.setSubtitleScale(next)
                    controller.updateSettings { it.copy(subtitleScale = next) }
                }
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScaleStepButton(Icons.Rounded.Remove, "${t.playerSubtitleSize} -", canDecreaseSubtitleScale(current), Modifier.weight(1f)) { step(-1) }
                    Text(
                        formatSubtitleScale(current),
                        Modifier.weight(1.2f),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                    )
                    ScaleStepButton(Icons.Rounded.Add, "${t.playerSubtitleSize} +", canIncreaseSubtitleScale(current), Modifier.weight(1f)) { step(1) }
                }
                Spacer(Modifier.height(6.dp))
                MenuHeader(t.subtitleTimingTitle)
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ScaleStepButton(Icons.Rounded.Remove, "${t.subtitleTimingTitle} -0.5s", true, Modifier.weight(1f)) {
                        adjustSubtitleDelay(controller, player, state, controls, -SUBTITLE_DELAY_STEP_S, showPill = false)
                    }
                    Text(
                        formatSubtitleDelay(state.subtitleDelay),
                        Modifier.weight(1.2f)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                controls.setSubtitleDelay(0.0)
                                controller.playback.rememberSubtitleDelay(0.0)
                            }
                            .padding(vertical = 6.dp),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (abs(state.subtitleDelay) < 0.05) Color.White else Color.White.copy(alpha = 0.9f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                    )
                    ScaleStepButton(Icons.Rounded.Add, "${t.subtitleTimingTitle} +0.5s", true, Modifier.weight(1f)) {
                        adjustSubtitleDelay(controller, player, state, controls, SUBTITLE_DELAY_STEP_S, showPill = false)
                    }
                }
            }
            PlayerMenu.Sources -> {
                MenuHeader(t.playerSources)
                player.sources.forEach { source ->
                    MenuItem(source.name, source.detail, selected = source.index == player.currentSource) {
                        controller.playback.playerSwitchSource(source.index)
                        onPicked()
                    }
                }
                if (!locked && (player.providerOptions.isNotEmpty() || player.providerOptionsLoading)) {
                    MenuHeader(t.playerProviders)
                    val activeUrl = controller.playback.activeContext?.loadUrl
                    player.providerOptions.forEach { option ->
                        MenuItem(
                            label = option.provider,
                            detail = option.detail,
                            selected = option.provider == player.provider && (activeUrl == null || option.url == activeUrl),
                        ) {
                            controller.playback.playerSwitchProvider(option)
                            onPicked()
                        }
                    }
                    if (player.providerOptionsLoading) {
                        Text(
                            t.findingProvidersNote,
                            Modifier.padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = SeyirColors.textMuted,
                        )
                    }
                }
            }
            PlayerMenu.Episodes -> Unit
            PlayerMenu.Audio -> {
                MenuHeader(t.playerAudio)
                if (locked) {
                    MenuItem(t.watchPartyFollowHost, selected = controller.watchParty.followHostTracks) {
                        controller.watchParty.toggleFollowHostTracks(!controller.watchParty.followHostTracks)
                        onPicked()
                    }
                }
                state.audioTracks.forEachIndexed { index, track ->
                    MenuItem(trackLabel(track, index, t), trackDetail(track), selected = track.selected) {
                        controller.watchParty.onParticipantManualTrackPick()
                        controls.selectAudio(track.id)
                        controller.playback.rememberAudioChoice(track.lang ?: track.title)
                        onPicked()
                    }
                }
            }
            PlayerMenu.Quality -> {
                MenuHeader(t.playerQuality)
                if (state.qualities.size > 1) {
                    val current = state.currentQuality
                    state.qualities.forEach { layer ->
                        MenuItem(
                            layer.label,
                            layer.kbps.takeIf { it > 0 }?.let { if (it >= 1000) String.format(Locale.ROOT, "%.1f Mbps", it / 1000) else "${it.roundToInt()} kbps" },
                            selected = layer == current,
                        ) {
                            if (layer != current) controls.selectQuality(layer.editionId)
                            onPicked()
                        }
                    }
                } else {
                    val liveLabel = state.videoHeight?.takeIf { it > 0 }?.let { h ->
                        state.videoWidth?.takeIf { it > 0 }?.let { w -> "${h}p ($w×$h)" } ?: "${h}p"
                    } ?: t.playerQuality
                    MenuItem(liveLabel, selected = true, enabled = false) {}
                    Text(
                        t.singleResolutionHint,
                        Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = SeyirColors.textMuted,
                    )
                }
                if (player.sources.size > 1) {
                    MenuHeader(t.playerSources)
                    player.sources.forEach { source ->
                        MenuItem(source.name, source.detail, selected = source.index == player.currentSource) {
                            controller.playback.playerSwitchSource(source.index)
                            onPicked()
                        }
                    }
                }
                if (!locked && player.providerOptions.size > 1) {
                    MenuHeader(t.playerProviders)
                    val activeUrl = controller.playback.activeContext?.loadUrl
                    player.providerOptions.forEach { option ->
                        MenuItem(
                            label = option.provider,
                            detail = option.detail,
                            selected = option.provider == player.provider && (activeUrl == null || option.url == activeUrl),
                        ) {
                            controller.playback.playerSwitchProvider(option)
                            onPicked()
                        }
                    }
                }
            }
            PlayerMenu.Settings -> {
                if (!locked) {
                    MenuHeader(t.playerSpeed)
                    SPEEDS.forEach { speed ->
                        MenuItem(
                            if (speed == 1.0) t.playerSpeedNormal else String.format(Locale.ROOT, "%sx", speed.toString().removeSuffix(".0")),
                            selected = kotlin.math.abs(state.speed - speed) < 0.01,
                        ) {
                            controls.setSpeed(speed)
                            onPicked()
                        }
                    }
                }
            }
        }
    }
}

/** Altyazı boyutu artırma/azaltma düğmesi. */
@Composable
private fun ScaleStepButton(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .background(if (hovered && enabled) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f))
            .hoverable(interaction)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .height(38.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (enabled) Color.White else Color.White.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
    }
}

/**
 * Sağdan açılan bölüm listesi: sezon başlıklarıyla, oynayan bölüm vurgulu, izlenenler tikli, yarım kalanlarda
 * ilerleme çizgisi. Bölüme tıklayınca bağlantıları aranıp açılır.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun EpisodesDrawer(
    controller: AppController,
    player: EmbeddedPlayer,
    modifier: Modifier,
    onClose: () -> Unit,
    onHover: (Boolean) -> Unit,
) {
    val t = LocalStrings.current
    val episodes = player.episodes
    val currentIndex = episodes.indexOfFirst { it.data == player.currentEpisode }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    // Geçmiş değişince (bölüm bitti, izlendi işaretlendi) liste yenilensin
    @Suppress("UNUSED_VARIABLE") val version = controller.libraryVersion
    val provider = player.provider
    Column(
        modifier.fillMaxHeight().width(400.dp)
            .appleGlass(RoundedCornerShape(20.dp), elevated = true)
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Exit) { onHover(false) }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.playerEpisodes, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(player.title, style = MaterialTheme.typography.bodySmall, color = SeyirColors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PlayerIconButton(Icons.Rounded.Close, t.close, onClick = onClose)
        }
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            itemsIndexed(episodes, key = { index, item -> "$index:${item.data}" }) { index, item ->
                val season = item.season
                val previousSeason = episodes.getOrNull(index - 1)?.season
                if (season != null && (index == 0 || season != previousSeason)) {
                    Text(
                        t.seasonLabel(season),
                        Modifier.padding(start = 24.dp, top = if (index == 0) 4.dp else 18.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp),
                        color = SeyirColors.textMuted,
                    )
                }
                val entry = provider?.let { controller.library.entry(it, item.data) }
                EpisodeItem(
                    item = item,
                    current = item.data == player.currentEpisode,
                    finished = entry?.finished == true,
                    progress = entry?.progress?.takeIf { entry.finished.not() && it > 0.01f },
                ) {
                    controller.playback.playerPlayEpisode(item)
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun EpisodeItem(item: Playable, current: Boolean, finished: Boolean, progress: Float?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val code = episodeCode(item)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp).clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    current -> Color.White.copy(alpha = 0.14f)
                    hovered -> Color.White.copy(alpha = 0.08f)
                    else -> Color.Transparent
                },
            )
            .hoverable(interaction)
            .clickable(interaction, indication = null, role = Role.Button, enabled = !current, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                code,
                style = MaterialTheme.typography.labelMedium,
                color = if (current) Color.White else SeyirColors.textMuted,
            )
            val title = item.title.takeIf { it.isNotBlank() && it != code }
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (current) Color.White else SeyirColors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                Spacer(Modifier.height(6.dp))
                Canvas(Modifier.fillMaxWidth().height(3.dp)) {
                    val radius = CornerRadius(size.height / 2, size.height / 2)
                    drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = radius)
                    drawRoundRect(Color.White, size = Size(size.width * progress, size.height), cornerRadius = radius)
                }
            }
        }
        if (current) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
        } else if (finished) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Rounded.CheckCircle, null, tint = SeyirColors.textMuted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text,
        Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp),
        color = SeyirColors.textMuted,
    )
}

@Composable
private fun MenuItem(label: String, detail: String? = null, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    selected -> Color.White.copy(alpha = 0.12f)
                    hovered && enabled -> Color.White.copy(alpha = 0.08f)
                    else -> Color.Transparent
                },
            )
            .hoverable(interaction, enabled)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(
            label, Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                !enabled -> SeyirColors.textMuted
                selected -> Color.White
                else -> SeyirColors.textSecondary
            },
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted, maxLines = 1) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun WatchPartyChatDrawer(
    controller: AppController,
    modifier: Modifier,
    onClose: () -> Unit,
    onHover: (Boolean) -> Unit,
) {
    val t = LocalStrings.current
    val wp = controller.watchParty
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(wp.messages.size) {
        if (wp.messages.isNotEmpty()) listState.animateScrollToItem(wp.messages.lastIndex)
    }

    Column(
        modifier.fillMaxHeight().width(340.dp)
            .appleGlass(RoundedCornerShape(20.dp), elevated = true)
            .onPointerEvent(PointerEventType.Enter) { onHover(true) }
            .onPointerEvent(PointerEventType.Exit) { onHover(false) }
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.watchPartyChat, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text("${wp.code.orEmpty()} · ${wp.members.size}/4", style = MaterialTheme.typography.labelSmall, color = SeyirColors.textMuted)
            }
            PlayerIconButton(Icons.Rounded.Close, t.close, size = 36.dp, iconSize = 20.dp, onClick = onClose)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(wp.messages, key = { it.id }) { msg ->
                Column {
                    Text(
                        if (msg.role == "host") "${msg.senderName} (${t.watchPartyHostBadge})" else msg.senderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (msg.role == "host") SeyirColors.accent else SeyirColors.textMuted,
                    )
                    Text(msg.text, style = MaterialTheme.typography.bodySmall, color = Color.White)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QUICK_EMOJIS.forEach { emoji ->
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { wp.sendReaction(emoji) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(emoji, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SeyirTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = t.watchPartyChatPlaceholder,
                onSubmit = {
                    wp.sendChat(draft)
                    draft = ""
                },
            )
            PlayerIconButton(Icons.AutoMirrored.Rounded.Send, t.watchPartySend, size = 38.dp, iconSize = 20.dp) {
                wp.sendChat(draft)
                draft = ""
            }
        }
    }
}

@Composable
private fun ReactionOverlay(reactions: List<seyir.app.WatchPartyReaction>, modifier: Modifier) {
    val recent = reactions.takeLast(8)
    if (recent.isEmpty()) return
    Box(modifier.size(width = 160.dp, height = 140.dp)) {
        recent.forEach { reaction ->
            androidx.compose.runtime.key(reaction.id) {
                FloatingEmoji(reaction, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

@Composable
private fun FloatingEmoji(reaction: seyir.app.WatchPartyReaction, modifier: Modifier) {
    val progress = remember(reaction.id) { Animatable(0f) }
    LaunchedEffect(reaction.id) {
        progress.animateTo(1f, tween(durationMillis = 850, easing = LinearEasing))
    }
    val p = progress.value
    if (p >= 1f) return
    val xOffset = remember(reaction.id) { ((reaction.id.hashCode() and 0x7FFF) % 92).dp }
    val alpha = when {
        p < 0.12f -> p / 0.12f
        p < 0.55f -> 1f
        else -> (1f - p) / 0.45f
    }.coerceIn(0f, 1f)
    val scale = when {
        p < 0.16f -> 0.55f + (p / 0.16f) * 0.7f
        p < 0.30f -> 1.25f - ((p - 0.16f) / 0.14f) * 0.25f
        else -> 1f
    }
    val liftPx = with(LocalDensity.current) { 96.dp.toPx() } * p
    Text(
        reaction.emoji,
        modifier = modifier
            .offset(x = xOffset)
            .graphicsLayer {
                translationY = -liftPx
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            },
        style = MaterialTheme.typography.headlineMedium.copy(
            shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f),
        ),
    )
}

@Composable
private fun ChatPeekPill(peek: seyir.app.WatchPartyChatMessage?, modifier: Modifier) {
    var shown by remember { mutableStateOf<seyir.app.WatchPartyChatMessage?>(null) }
    LaunchedEffect(peek?.id) {
        val msg = peek ?: run {
            shown = null
            return@LaunchedEffect
        }
        shown = msg
        delay(2_500L)
        if (shown?.id == msg.id) shown = null
    }
    AnimatedVisibility(shown != null, modifier, enter = fadeIn(tween(150)), exit = fadeOut(tween(260))) {
        val msg = shown ?: return@AnimatedVisibility
        Text(
            "${msg.senderName}: ${msg.text}",
            Modifier.appleGlass(RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val QUICK_EMOJIS = listOf("😂", "🔥", "😱", "❤️", "👏", "😭")

/**
 * İzin adı: başlık, yoksa dil adı (arayüz dilinde), o da yoksa "İz n". Başlık yalnızca dilin İngilizce ya da yerel
 * adıysa ("English") arayüz dilindeki ad gösterilir.
 */
private fun trackLabel(track: MediaTrack, index: Int, t: UiStrings): String {
    val locale = Locale.forLanguageTag(if (t === seyir.app.i18n.EnglishStrings) "en" else "tr")
    val tag = track.lang?.let { Locale.forLanguageTag(it) }
    val language = tag?.getDisplayLanguage(locale)
        ?.takeIf { it.isNotBlank() && !it.equals(track.lang, true) }
        ?.replaceFirstChar { it.titlecase(locale) }
    val title = track.title?.takeUnless { tag != null && (it.equals(tag.getDisplayLanguage(Locale.ENGLISH), true) || it.equals(tag.getDisplayLanguage(tag), true)) }
    return when {
        title != null && language != null && !title.contains(language, ignoreCase = true) -> "$title · $language"
        title != null -> title
        language != null -> language
        else -> t.playerTrack(index + 1)
    }
}

private fun trackDetail(track: MediaTrack): String? = listOfNotNull(
    track.codec?.uppercase(Locale.ROOT),
    track.channels?.let { if (it == 6) "5.1" else if (it == 8) "7.1" else if (it == 2) "Stereo" else null },
).joinToString(" · ").ifBlank { null }

/** Denetimler gizliyken imleç de gizlenir. */
private val HiddenCursor: PointerIcon by lazy {
    PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), Point(0, 0), "seyir-hidden"))
}

private val SPEEDS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

/** Üst ve alt koyu geçişlerin yüksekliği (başlık ve yüzen cam kapsülü rahatça okunur kılar). */
private val TOP_SCRIM_HEIGHT = 170.dp
private val BOTTOM_SCRIM_HEIGHT = 240.dp

private fun Modifier.appleGlass(
    shape: androidx.compose.ui.graphics.Shape,
    elevated: Boolean = false,
): Modifier = this
    .shadow(if (elevated) 28.dp else 16.dp, shape)
    .clip(shape)
    .background(
        Brush.verticalGradient(
            0f to Color(if (elevated) 0xE223232A else 0xC61E1E24),
            1f to Color(if (elevated) 0xEE131318 else 0xD6121216),
        ),
    )
    .border(
        1.dp,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (elevated) 0.24f else 0.20f),
            1f to Color.White.copy(alpha = 0.08f),
        ),
        shape,
    )

/** İleri sarma önizlemesinin genişliği ve sürekli sürükleme sırasındaki istek aralığı. */
private val PREVIEW_WIDTH = 192.dp
private const val PREVIEW_POLL_MS = 60L
private const val WARMUP_AFTER_LOAD_MS = 1_000L

/** Denetimler açıkken altyazının alt kenardan uzaklığı (yüzen alt kapsülün üstünde kalır). */
private val SUBTITLE_CLEARANCE = 148.dp

/** mpv'nin varsayılan altyazı payı. */
private const val DEFAULT_SUBTITLE_MARGIN = 22
private const val HIDE_AFTER_MS = 1_600L
private const val NOTICE_MS = 4_000L
private const val UP_NEXT_BEFORE_END_S = 40.0
private fun adjustSubtitleDelay(
    controller: AppController,
    player: EmbeddedPlayer,
    state: PlayerState?,
    controls: PlayerControls?,
    deltaSeconds: Double,
    showPill: Boolean = true,
) {
    if (controls == null || state == null) return
    val next = (((state.subtitleDelay + deltaSeconds) * 10.0).roundToInt() / 10.0).coerceIn(-30.0, 30.0)
    controls.setSubtitleDelay(next)
    controller.playback.rememberSubtitleDelay(next)
    if (showPill) player.showNotice("${I18n.current.subtitleTimingTitle}: ${formatSubtitleDelay(next)}")
}

private fun formatSubtitleDelay(seconds: Double): String {
    val clean = (seconds * 10.0).roundToInt() / 10.0
    return if (abs(clean) < 0.05) "0.0s" else String.format(Locale.ROOT, "%+.1fs", clean)
}

private const val SUBTITLE_DELAY_STEP_S = 0.5
private const val SMALL_SEEK_S = 5.0
private const val LARGE_SEEK_S = 10.0
private const val VOLUME_STEP = 5.0
