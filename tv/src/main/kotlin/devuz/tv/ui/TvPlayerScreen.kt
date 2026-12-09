package devuz.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import androidx.tv.material3.Text
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import devuz.tv.TvPlaybackSession
import devuz.tv.TvViewModel
import devuz.tv.runtime.PlayerSyncSnapshot
import kotlinx.coroutines.delay
import seyir.core.nextAfter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val QUICK_REACTIONS = listOf("🔥", "😂", "😮", "👏", "❤️", "💀")

@OptIn(UnstableApi::class, ExperimentalLayoutApi::class)
@Composable
fun TvPlayerScreen(
    vm: TvViewModel,
    session: TvPlaybackSession,
    inPipMode: Boolean,
    onProgress: (positionMs: Long, durationMs: Long) -> Unit,
    onNextEpisode: () -> Unit,
    onEnterPip: () -> Unit,
    onSetFullscreen: (fullscreen: Boolean, forceLandscape: Boolean) -> Unit,
    onShareText: (title: String, text: String) -> Unit,
    onRegisterBackgroundPause: ((() -> Unit)?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val isTv = LocalIsTv.current
    val party = vm.watchParty

    var linkIndex by remember(session) { mutableIntStateOf(0) }
    var subIndex by remember(session) { mutableIntStateOf(if (session.subtitles.isNotEmpty()) 0 else -1) }
    var showOverlay by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf<String?>(null) } // "sources" | "subs" | null
    var forceLandscape by remember { mutableStateOf(!isTv) }
    var positionMs by remember(session) { mutableLongStateOf(session.resumeMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var isPlaying by remember { mutableStateOf(true) }
    var gestureBadge by remember { mutableStateOf<String?>(null) }
    var playerNotice by remember(session) { mutableStateOf<String?>(null) }
    var triedAutoSkip by remember(session) { mutableIntStateOf(0) }
    var useTextureSurface by remember { mutableStateOf(true) }
    var renderedFrames by remember(session) { mutableIntStateOf(0) }
    var videoCodec by remember(session) { mutableStateOf<String?>(null) }
    var videoRes by remember(session) { mutableStateOf("") }
    val currentLinkIndex by rememberUpdatedState(linkIndex)
    val playBtnFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }

    val currentLink = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]

    fun advanceOrWarn(reason: String) {
        val idx = currentLinkIndex
        if (idx + 1 < session.links.size && triedAutoSkip < session.links.size - 1) {
            triedAutoSkip += 1
            val nextIdx = idx + 1
            playerNotice = "$reason — switching to Source ${nextIdx + 1}..."
            linkIndex = nextIdx
        } else {
            playerNotice = reason
        }
    }

    val exoPlayer = remember {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        ExoPlayer.Builder(context, renderersFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply { playWhenReady = true }
    }

    DisposableEffect(isTv, forceLandscape) {
        onSetFullscreen(true, forceLandscape && !isTv)
        onDispose { onSetFullscreen(false, false) }
    }

    // Bind MediaSession, codec/frame analytics, Watch Party hooks, and background pause handler
    DisposableEffect(exoPlayer, session) {
        val mediaSession = MediaSession.Builder(context, exoPlayer).build()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoRes = "${videoSize.width}x${videoSize.height}"
                }
            }
            override fun onTracksChanged(tracks: Tracks) {
                val videoGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                val hasSupportedVideo = videoGroups.isEmpty() || videoGroups.any { it.isSupported }
                if (!hasSupportedVideo) {
                    val fmt = runCatching { videoGroups.first().getTrackFormat(0) }.getOrNull()
                    val desc = listOfNotNull(fmt?.codecs ?: fmt?.sampleMimeType, fmt?.takeIf { it.width > 0 }?.let { "${it.width}x${it.height}" }).joinToString(" ")
                    advanceOrWarn("Unsupported video (${desc.ifBlank { "codec" }})")
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                advanceOrWarn("Source ${currentLinkIndex + 1} failed (${error.errorCodeName})")
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && !party.isParticipant && session.allItems.nextAfter(session.playable) != null) {
                    onNextEpisode()
                }
            }
        }
        val analytics = object : AnalyticsListener {
            override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
                videoCodec = format.codecs ?: format.sampleMimeType
                if (format.width > 0 && format.height > 0) videoRes = "${format.width}x${format.height}"
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                renderedFrames += 1
                playerNotice = null
            }
            override fun onVideoCodecError(eventTime: AnalyticsListener.EventTime, videoCodecError: Exception) {
                advanceOrWarn("Decoder error (${videoCodec ?: "video"})")
            }
        }
        exoPlayer.addListener(listener)
        exoPlayer.addAnalyticsListener(analytics)
        onRegisterBackgroundPause { exoPlayer.pause() }

        vm.playerSnapshotProvider = {
            PlayerSyncSnapshot(
                loaded = exoPlayer.duration > 0L || exoPlayer.playbackState == Player.STATE_READY,
                positionSec = exoPlayer.currentPosition.coerceAtLeast(0L) / 1000.0,
                paused = !exoPlayer.isPlaying,
                speed = exoPlayer.playbackParameters.speed.toDouble(),
                media = vm.partyMediaFor(session),
            )
        }
        vm.playerParticipantApplier = { paused, speed, seekToSec ->
            if (exoPlayer.isPlaying == paused) {
                if (paused) exoPlayer.pause() else exoPlayer.play()
            }
            if (abs(exoPlayer.playbackParameters.speed - speed.toFloat()) > 0.01f) {
                exoPlayer.setPlaybackSpeed(speed.toFloat())
            }
            if (seekToSec != null) {
                val targetMs = (seekToSec * 1000.0).toLong().coerceAtLeast(0L)
                exoPlayer.seekTo(targetMs)
            }
        }

        onDispose {
            vm.playerSnapshotProvider = null
            vm.playerParticipantApplier = null
            onRegisterBackgroundPause(null)
            onProgress(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            exoPlayer.removeListener(listener)
            exoPlayer.removeAnalyticsListener(analytics)
            mediaSession.release()
            exoPlayer.release()
        }
    }

    LaunchedEffect(session, linkIndex, subIndex) {
        renderedFrames = 0
        videoCodec = null
        videoRes = ""
        val link = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]
        val headers = buildHttpHeaders(link)
        val dataSourceFactory = OkHttpDataSource.Factory(vm.httpClient)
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
            .apply {
                when (link.type) {
                    ExtractorLinkType.M3U8 -> setMimeType(MimeTypes.APPLICATION_M3U8)
                    ExtractorLinkType.DASH -> setMimeType(MimeTypes.APPLICATION_MPD)
                    else -> Unit
                }
            }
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

    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            if (!scrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
            if (tick++ % 10 == 0 && durationMs > 0L) {
                onProgress(positionMs, durationMs)
            }
            delay(1000L)
        }
    }

    LaunchedEffect(showOverlay, activeMenu, isPlaying, party.chatOpen, scrubbing) {
        if (showOverlay && activeMenu == null && !party.chatOpen && !scrubbing && isPlaying) {
            delay(4500L)
            showOverlay = false
        }
    }

    LaunchedEffect(gestureBadge) {
        if (gestureBadge != null) {
            delay(1100L)
            gestureBadge = null
        }
    }

    LaunchedEffect(showOverlay, isTv) {
        if (!isTv) return@LaunchedEffect
        if (showOverlay) runCatching { playBtnFocus.requestFocus() }
        else runCatching { overlayFocus.requestFocus() }
    }

    BackHandler {
        when {
            party.chatOpen -> party.closeChatDrawer()
            activeMenu != null -> activeMenu = null
            showOverlay -> showOverlay = false
            else -> onClose()
        }
    }

    var brightnessAccum by remember { mutableFloatStateOf(0.5f) }
    var volumeAccum by remember { mutableFloatStateOf(0.5f) }

    val baseModifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .let { m ->
            if (!isTv && !inPipMode) {
                m
                    .pointerInput(party.isParticipant) {
                        detectTapGestures(
                            onTap = { showOverlay = !showOverlay },
                            onDoubleTap = { offset ->
                                if (party.isParticipant) {
                                    gestureBadge = "Host controls seek"
                                    return@detectTapGestures
                                }
                                if (offset.x < size.width / 2f) {
                                    exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                    gestureBadge = "-10s"
                                } else {
                                    val cap = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(cap))
                                    gestureBadge = "+10s"
                                }
                            },
                        )
                    }
                    .pointerInput(Unit) {
                        var leftSide = true
                        detectVerticalDragGestures(
                            onDragStart = { start ->
                                leftSide = start.x < size.width / 2f
                                if (leftSide) {
                                    val lp = activity?.window?.attributes
                                    val cur = lp?.screenBrightness ?: -1f
                                    brightnessAccum = if (cur in 0f..1f) cur else 0.5f
                                } else {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    volumeAccum = curVol.toFloat() / maxVol
                                }
                            },
                            onVerticalDrag = { _, dragAmount ->
                                val delta = -dragAmount / size.height.coerceAtLeast(1)
                                if (leftSide) {
                                    brightnessAccum = (brightnessAccum + delta).coerceIn(0.05f, 1f)
                                    activity?.window?.let { w ->
                                        w.attributes = w.attributes.apply { screenBrightness = brightnessAccum }
                                    }
                                    gestureBadge = "Brightness ${(brightnessAccum * 100).roundToInt()}%"
                                } else {
                                    volumeAccum = (volumeAccum + delta).coerceIn(0f, 1f)
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val target = (volumeAccum * maxVol).roundToInt().coerceIn(0, maxVol)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                    gestureBadge = "Volume ${(volumeAccum * 100).roundToInt()}%"
                                }
                            },
                        )
                    }
            } else {
                m
                    .focusRequester(overlayFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (!showOverlay && !party.isParticipant) {
                                exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                                showOverlay = true
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (!showOverlay && !party.isParticipant) {
                                val cap = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                exoPlayer.seekTo((exoPlayer.currentPosition + 10_000L).coerceAtMost(cap))
                                showOverlay = true
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER -> if (!showOverlay) {
                                if (!party.isParticipant) {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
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
                    }
            }
        }

    val presentationState = rememberPresentationState(exoPlayer)

    Box(modifier = baseModifier) {
        androidx.compose.runtime.key(useTextureSurface) {
            PlayerSurface(
                player = exoPlayer,
                surfaceType = if (useTextureSurface) SURFACE_TYPE_TEXTURE_VIEW else SURFACE_TYPE_SURFACE_VIEW,
                modifier = Modifier
                    .align(Alignment.Center)
                    .resizeWithContentScale(ContentScale.Fit, presentationState.videoSizeDp),
            )
        }

        if (!inPipMode) {
            (gestureBadge ?: playerNotice)?.let { pill ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(pill, color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (party.reactions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = if (showOverlay) 128.dp else 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    party.reactions.takeLast(4).forEach { r ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xAA000000))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("${r.emoji} ${r.senderName}", color = TvColors.Text, fontSize = 13.sp)
                        }
                    }
                }
            }

            if (showOverlay && !party.chatOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xBB000000), Color.Transparent, Color(0xDD000000))
                            )
                        )
                        .padding(if (isTv) 36.dp else 18.dp),
                ) {
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.showName, color = TvColors.Text, fontSize = if (isTv) 24.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${session.playable.title} · ${currentLink.name}", color = TvColors.TextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val diag = listOfNotNull(videoCodec, videoRes.takeIf { it.isNotBlank() }, if (renderedFrames > 0) "Video OK" else "Waiting video").joinToString(" · ")
                            Text(diag, color = TvColors.TextMuted, fontSize = 11.sp, maxLines = 1)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TvFocusButton(onClick = { useTextureSurface = !useTextureSurface }) {
                                Text(if (useTextureSurface) "Texture" else "Surface", fontSize = 12.sp)
                            }
                            if (!party.active) {
                                TvFocusButton(onClick = { party.createRoom() }, enabled = !party.busy) {
                                    Text(if (party.busy) "Party..." else "Host Party", fontSize = 12.sp)
                                }
                            } else {
                                TvFocusButton(onClick = { party.openChatDrawer() }, accent = true) {
                                    val dot = if (party.unreadChat) " •" else ""
                                    Text("${party.code.orEmpty()} (${party.members.size})$dot", fontSize = 12.sp)
                                }
                                if (!isTv && party.code != null) {
                                    TvFocusButton(onClick = { onShareText("Devuz Watch Party", "Join room ${party.code}") }) {
                                        Text("Share", fontSize = 12.sp)
                                    }
                                }
                            }
                            if (!isTv) {
                                TvFocusButton(onClick = {
                                    exoPlayer.pause()
                                    openInExternalPlayer(context, currentLink, session.showName) {
                                        playerNotice = "No external video player (e.g. VLC/MPV) found."
                                    }
                                }) { Text("External", fontSize = 12.sp) }
                                TvFocusButton(onClick = onEnterPip) { Text("PiP", fontSize = 12.sp) }
                                TvFocusButton(onClick = { forceLandscape = !forceLandscape }) {
                                    Text(if (forceLandscape) "Portrait" else "Landscape", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                        if (activeMenu == "sources") {
                            Text("Stream Sources", color = TvColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                                itemsIndexed(session.links) { idx, item ->
                                    TvFocusButton(onClick = { linkIndex = idx; activeMenu = null }, selected = idx == linkIndex) {
                                        Text(item.name, fontSize = 12.sp)
                                    }
                                }
                            }
                        } else if (activeMenu == "subs") {
                            Text("Subtitles", color = TvColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                                item {
                                    TvFocusButton(onClick = { subIndex = -1; activeMenu = null }, selected = subIndex == -1) {
                                        Text("Off", fontSize = 12.sp)
                                    }
                                }
                                itemsIndexed(session.subtitles) { idx, sub ->
                                    TvFocusButton(onClick = { subIndex = idx; activeMenu = null }, selected = idx == subIndex) {
                                        Text(sub.lang, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        val pct = if (scrubbing) scrubFraction else if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                        if (!isTv && !party.isParticipant) {
                            Slider(
                                value = pct,
                                onValueChange = { scrubbing = true; scrubFraction = it },
                                onValueChangeFinished = {
                                    if (durationMs > 0L) exoPlayer.seekTo((scrubFraction * durationMs).toLong())
                                    scrubbing = false
                                },
                                colors = SliderDefaults.colors(thumbColor = TvColors.Accent, activeTrackColor = TvColors.Accent, inactiveTrackColor = TvColors.Outline),
                                modifier = Modifier.fillMaxWidth().height(24.dp),
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(TvColors.Outline)) {
                                Box(modifier = Modifier.fillMaxWidth(pct).height(6.dp).background(TvColors.Accent))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(formatTime(if (scrubbing && durationMs > 0L) (scrubFraction * durationMs).toLong() else positionMs), color = TvColors.TextSecondary, fontSize = 12.sp)
                            if (party.isParticipant) Text("Synced to host", color = TvColors.Accent, fontSize = 12.sp)
                            Text(formatTime(durationMs), color = TvColors.TextMuted, fontSize = 12.sp)
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!party.isParticipant) {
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
                            if (!party.isParticipant && session.allItems.nextAfter(session.playable) != null) {
                                TvFocusButton(onClick = onNextEpisode) { Text("Next Ep") }
                            }
                            TvFocusButton(onClick = onClose) { Text("Exit") }
                        }
                    }
                }
            }

            if (party.active && party.chatOpen) {
                PlayerWatchPartyDrawer(vm = vm, modifier = Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerWatchPartyDrawer(vm: TvViewModel, modifier: Modifier = Modifier) {
    val party = vm.watchParty
    var draft by remember { mutableStateOf("") }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(300.dp)
            .background(Color(0xEE151519))
            .border(1.dp, TvColors.Outline)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Room ${party.code.orEmpty()}", color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("${party.members.size} watching", color = TvColors.TextMuted, fontSize = 12.sp)
            }
            TvFocusButton(onClick = { party.closeChatDrawer() }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                Text("Hide", fontSize = 12.sp)
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            QUICK_REACTIONS.forEach { emoji ->
                TvFocusButton(
                    onClick = { party.sendReaction(emoji) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) { Text(emoji, fontSize = 14.sp) }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(party.messages) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TvColors.SurfaceHigh)
                        .padding(8.dp),
                ) {
                    Text(msg.senderName, color = TvColors.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(msg.text, color = TvColors.Text, fontSize = 13.sp)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                placeholder = { Text("Message...", color = TvColors.TextMuted) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    party.sendChat(draft)
                    draft = ""
                }),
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
                    party.sendChat(draft)
                    draft = ""
                },
                accent = true,
                enabled = draft.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            ) { Text("Send", fontSize = 12.sp) }
        }

        TvFocusButton(onClick = { party.close() }, danger = true, modifier = Modifier.fillMaxWidth()) {
            Text(if (party.isHost) "End Watch Party" else "Leave Watch Party", fontSize = 13.sp)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun buildHttpHeaders(link: ExtractorLink): Map<String, String> = buildMap {
    putAll(link.headers)
    if (link.referer.isNotBlank() && keys.none { it.equals("Referer", ignoreCase = true) }) {
        put("Referer", link.referer)
    }
}

private fun openInExternalPlayer(context: Context, link: ExtractorLink, title: String, onMissing: () -> Unit) {
    val headers = buildHttpHeaders(link)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(Uri.parse(link.url), "video/*")
        putExtra("title", title)
        if (headers.isNotEmpty()) {
            putExtra("headers", headers.entries.flatMap { listOf(it.key, it.value) }.toTypedArray())
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Play with...")) }
        .onFailure { onMissing() }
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
