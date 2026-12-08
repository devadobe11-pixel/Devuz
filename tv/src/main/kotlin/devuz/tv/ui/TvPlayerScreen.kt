package devuz.tv.ui

import android.net.Uri
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import com.lagradost.cloudstream3.utils.ExtractorLink
import devuz.tv.TvPlaybackSession
import kotlinx.coroutines.delay
import seyir.core.nextAfter
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun TvPlayerScreen(
    session: TvPlaybackSession,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onNextEpisode: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var linkIndex by remember(session) { mutableIntStateOf(0) }
    var subIndex by remember(session) { mutableIntStateOf(if (session.subtitles.isNotEmpty()) 0 else -1) }
    var showOverlay by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf<String?>(null) } // "sources" | "subs" | null
    var positionMs by remember { mutableLongStateOf(session.resumeMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isPlaying by remember { mutableStateOf(true) }
    val playBtnFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }

    val currentLink = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    // Bind MediaSession so TV remote media buttons and Google Assistant voice commands control ExoPlayer
    DisposableEffect(exoPlayer) {
        val mediaSession = MediaSession.Builder(context, exoPlayer).build()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && session.allItems.nextAfter(session.playable) != null) {
                    onNextEpisode()
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            onProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
            mediaSession.release()
            exoPlayer.release()
        }
    }

    // Load or switch stream source while preserving HTTP Referer/User-Agent headers and selected external subtitle
    LaunchedEffect(session, linkIndex, subIndex) {
        val link = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]
        val headers = buildHttpHeaders(link)
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .apply {
                headers["User-Agent"]?.let(::setUserAgent)
                if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
            }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val subConfigs = session.subtitles.getOrNull(subIndex)?.let { sub ->
            listOf(
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(guessSubtitleMime(sub.url))
                    .setLanguage(sub.lang)
                    .setLabel(sub.lang)
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
            )
        }.orEmpty()

        val mediaItem = MediaItem.Builder()
            .setUri(link.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle("${session.showName} — ${session.playable.title}").build())
            .setSubtitleConfigurations(subConfigs)
            .build()

        val seekTarget = if (linkIndex == 0 && positionMs > 0L) positionMs else exoPlayer.currentPosition.coerceAtLeast(0L)
        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        exoPlayer.prepare()
        if (seekTarget > 0L) exoPlayer.seekTo(seekTarget)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subIndex < 0 && session.subtitles.isNotEmpty())
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    // Poll playback position and persist Continue Watching every 10s
    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            if (tick++ % 10 == 0 && durationMs > 0L) {
                onProgress(positionMs, durationMs)
            }
            delay(1000L)
        }
    }

    // Auto-hide controls while playing
    LaunchedEffect(showOverlay, activeMenu, isPlaying) {
        if (showOverlay && activeMenu == null && isPlaying) {
            delay(4500L)
            showOverlay = false
        }
    }

    LaunchedEffect(showOverlay) {
        if (showOverlay) runCatching { playBtnFocus.requestFocus() }
        else runCatching { overlayFocus.requestFocus() }
    }

    BackHandler {
        when {
            activeMenu != null -> activeMenu = null
            showOverlay -> showOverlay = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(overlayFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (!showOverlay) {
                        exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                        showOverlay = true
                        true
                    } else false
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (!showOverlay) {
                        val cap = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(cap))
                        showOverlay = true
                        true
                    } else false
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER -> if (!showOverlay) {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        showOverlay = true
                        true
                    } else false
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_MENU -> if (!showOverlay) {
                        showOverlay = true
                        true
                    } else false
                    else -> false
                }
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (showOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xBB000000), Color.Transparent, Color(0xDD000000))
                        )
                    )
                    .padding(36.dp),
            ) {
                Column(modifier = Modifier.align(Alignment.TopStart)) {
                    Text(session.showName, color = TvColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("${session.playable.title} · ${currentLink.name}", color = TvColors.TextSecondary, fontSize = 14.sp)
                }

                Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                    if (activeMenu == "sources") {
                        Text("Stream Sources", color = TvColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                            itemsIndexed(session.links) { idx, item ->
                                TvFocusButton(
                                    onClick = { linkIndex = idx; activeMenu = null },
                                    selected = idx == linkIndex,
                                ) { Text(item.name, fontSize = 13.sp) }
                            }
                        }
                    } else if (activeMenu == "subs") {
                        Text("Subtitles", color = TvColors.TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                            item {
                                TvFocusButton(onClick = { subIndex = -1; activeMenu = null }, selected = subIndex == -1) {
                                    Text("Off", fontSize = 13.sp)
                                }
                            }
                            itemsIndexed(session.subtitles) { idx, sub ->
                                TvFocusButton(onClick = { subIndex = idx; activeMenu = null }, selected = idx == subIndex) {
                                    Text(sub.lang, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    val pct = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                    Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(TvColors.Outline)) {
                        Box(modifier = Modifier.fillMaxWidth(pct).height(6.dp).background(TvColors.Accent))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(formatTime(positionMs), color = TvColors.TextSecondary, fontSize = 13.sp)
                        Text(formatTime(durationMs), color = TvColors.TextMuted, fontSize = 13.sp)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvFocusButton(
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            accent = true,
                            modifier = Modifier.focusRequester(playBtnFocus),
                        ) { Text(if (isPlaying) "Pause" else "Play") }

                        TvFocusButton(onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                            Text("-10s")
                        }
                        TvFocusButton(onClick = { exoPlayer.seekTo(exoPlayer.currentPosition + 10_000L) }) {
                            Text("+10s")
                        }
                        if (session.links.size > 1) {
                            TvFocusButton(
                                onClick = { activeMenu = if (activeMenu == "sources") null else "sources" },
                                selected = activeMenu == "sources",
                            ) { Text("Source (${linkIndex + 1}/${session.links.size})") }
                        }
                        if (session.subtitles.isNotEmpty()) {
                            TvFocusButton(
                                onClick = { activeMenu = if (activeMenu == "subs") null else "subs" },
                                selected = activeMenu == "subs",
                            ) { Text(if (subIndex >= 0) "Sub: ${session.subtitles[subIndex].lang}" else "Sub: Off") }
                        }
                        if (session.allItems.nextAfter(session.playable) != null) {
                            TvFocusButton(onClick = onNextEpisode) { Text("Next Ep") }
                        }
                        Spacer(Modifier.weight(1f))
                        TvFocusButton(onClick = onClose, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("Exit")
                        }
                    }
                }
            }
        }
    }
}

private fun buildHttpHeaders(link: ExtractorLink): Map<String, String> = buildMap {
    putAll(link.headers)
    if (link.referer.isNotBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
        put("Referer", link.referer)
    }
}

private fun guessSubtitleMime(url: String): String = when {
    url.lowercase(Locale.ROOT).contains(".vtt") -> MimeTypes.TEXT_VTT
    url.lowercase(Locale.ROOT).contains(".ass") || url.lowercase(Locale.ROOT).contains(".ssa") -> MimeTypes.TEXT_SSA
    else -> MimeTypes.APPLICATION_SUBRIP
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
