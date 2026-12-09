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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import androidx.media3.ui.compose.modifiers.resizeWithContentScale
import androidx.media3.ui.compose.state.rememberPresentationState
import androidx.tv.material3.Icon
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

private data class TrackOption(
    val label: String,
    val group: TrackGroup,
    val trackIndex: Int,
    val selected: Boolean,
)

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
    var extSubIndex by remember(session) { mutableIntStateOf(if (session.subtitles.isNotEmpty()) 0 else -1) }
    var embeddedSubKey by remember(session) { mutableStateOf<Pair<TrackGroup, Int>?>(null) }
    var tracksSnapshot by remember(session) { mutableStateOf(Tracks.EMPTY) }
    var showOverlay by remember { mutableStateOf(true) }
    var activeMenu by remember { mutableStateOf<String?>(null) } // "sources" | "subs" | "audio" | null
    var forceLandscape by remember { mutableStateOf(!isTv) }
    var positionMs by remember(session) { mutableLongStateOf(session.resumeMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var isPlaying by remember { mutableStateOf(true) }
    var gestureBadge by remember { mutableStateOf<String?>(null) }
    var playerNotice by remember(session) { mutableStateOf<String?>(null) }
    var triedAutoSkip by remember(session) { mutableIntStateOf(0) }
    var doubleTapSide by remember { mutableIntStateOf(0) } // -1 left | 1 right
    var doubleTapSec by remember { mutableIntStateOf(0) }
    var doubleTapSeq by remember { mutableIntStateOf(0) }
    var prefetchedThisSession by remember(session) { mutableStateOf(false) }

    val currentLinkIndex by rememberUpdatedState(linkIndex)
    val latestPositionMs by rememberUpdatedState(positionMs)
    val latestDurationMs by rememberUpdatedState(durationMs)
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

    fun seekByMs(deltaMs: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, dur)
        positionMs = target
        exoPlayer.seekTo(target)
    }

    fun seekToFraction(fraction: Float) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs
        if (dur <= 0L) return
        val target = (fraction.coerceIn(0f, 1f) * dur).toLong()
        positionMs = target
        exoPlayer.seekTo(target)
    }

    DisposableEffect(isTv, forceLandscape) {
        onSetFullscreen(true, forceLandscape && !isTv)
        onDispose { onSetFullscreen(false, false) }
    }

    DisposableEffect(exoPlayer, session) {
        val mediaSession = MediaSession.Builder(context, exoPlayer).build()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onTracksChanged(tracks: Tracks) {
                tracksSnapshot = tracks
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
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                playerNotice = null
            }
            override fun onVideoCodecError(eventTime: AnalyticsListener.EventTime, videoCodecError: Exception) {
                advanceOrWarn("Decoder error on Source ${currentLinkIndex + 1}")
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
                positionMs = targetMs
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

    LaunchedEffect(session, linkIndex, extSubIndex) {
        val link = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]
        val headers = buildHttpHeaders(link)
        val dataSourceFactory = OkHttpDataSource.Factory(vm.httpClient).apply {
            headers["User-Agent"]?.let(::setUserAgent)
            if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val subConfigs = session.subtitles.getOrNull(extSubIndex)?.let { sub ->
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

        val seekTarget = if (linkIndex == 0 && latestPositionMs > 0L) latestPositionMs else exoPlayer.currentPosition.coerceAtLeast(0L)
        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        exoPlayer.prepare()
        if (seekTarget > 0L) exoPlayer.seekTo(seekTarget)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, extSubIndex < 0 && embeddedSubKey == null)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    LaunchedEffect(exoPlayer, showOverlay) {
        var tick = 0
        val stepMs = if (showOverlay) 250L else 1000L
        while (true) {
            if (!scrubbing) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
                if (!prefetchedThisSession && durationMs > 0L && positionMs >= (durationMs * 0.75).toLong()) {
                    prefetchedThisSession = true
                    vm.prefetchNextEpisode(session)
                }
            }
            val saveEvery = if (showOverlay) 40 else 10
            if (tick++ % saveEvery == 0 && durationMs > 0L) {
                onProgress(positionMs, durationMs)
            }
            delay(stepMs)
        }
    }

    LaunchedEffect(showOverlay, activeMenu, isPlaying, party.chatOpen, scrubbing, vm.loadingPlayData) {
        if (showOverlay && activeMenu == null && !party.chatOpen && !scrubbing && isPlaying && vm.loadingPlayData == null) {
            delay(4000L)
            showOverlay = false
        }
    }

    LaunchedEffect(gestureBadge) {
        if (gestureBadge != null) {
            delay(1000L)
            gestureBadge = null
        }
    }

    LaunchedEffect(doubleTapSeq) {
        if (doubleTapSeq > 0) {
            delay(1000L)
            doubleTapSide = 0
            doubleTapSec = 0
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

    val audioOptions = remember(tracksSnapshot) { extractTrackOptions(tracksSnapshot, C.TRACK_TYPE_AUDIO, "Audio") }
    val embeddedTextOptions = remember(tracksSnapshot, session.subtitles) {
        extractTrackOptions(tracksSnapshot, C.TRACK_TYPE_TEXT, "Sub")
            .filter { opt -> session.subtitles.none { it.lang == opt.label } }
    }

    val touchSlopPx = with(LocalDensity.current) { 20.dp.toPx() }
    var brightnessAccum by remember { mutableFloatStateOf(0.5f) }
    var volumeAccum by remember { mutableFloatStateOf(0.5f) }

    val baseModifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .let { m ->
            if (!isTv && !inPipMode) {
                m
                    .pointerInput(party.isParticipant, session) {
                        detectTapGestures(
                            onTap = { showOverlay = !showOverlay },
                            onDoubleTap = { offset ->
                                if (party.isParticipant) {
                                    gestureBadge = "Host controls seek"
                                    return@detectTapGestures
                                }
                                val left = offset.x < size.width / 2f
                                val side = if (left) -1 else 1
                                doubleTapSec = if (doubleTapSide == side) doubleTapSec + 10 else 10
                                doubleTapSide = side
                                doubleTapSeq += 1
                                seekByMs(if (left) -10_000L else 10_000L)
                            },
                        )
                    }
                    .pointerInput(party.isParticipant, touchSlopPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var axis = 0 // 0=none, 1=horizontal, 2=vertical
                            var accX = 0f
                            var accY = 0f
                            val startX = down.position.x
                            val startPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val totalDur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs
                            val initialLeft = startX < size.width / 2f
                            var pendingSeekMs = startPosMs

                            if (initialLeft) {
                                val lp = activity?.window?.attributes
                                val cur = lp?.screenBrightness ?: -1f
                                brightnessAccum = if (cur in 0f..1f) cur else 0.5f
                            } else {
                                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                volumeAccum = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol
                            }

                            while (true) {
                                val ev = awaitPointerEvent()
                                val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val dx = change.position.x - change.previousPosition.x
                                val dy = change.position.y - change.previousPosition.y
                                accX += dx
                                accY += dy

                                if (axis == 0) {
                                    if (abs(accX) > touchSlopPx && abs(accX) > abs(accY) * 1.2f) axis = 1
                                    else if (abs(accY) > touchSlopPx && abs(accY) > abs(accX) * 1.2f) axis = 2
                                }

                                if (axis == 1 && !party.isParticipant && totalDur > 0L) {
                                    change.consume()
                                    val deltaSec = ((accX / size.width.coerceAtLeast(1)) * 90f).roundToInt()
                                    pendingSeekMs = (startPosMs + deltaSec * 1000L).coerceIn(0L, totalDur)
                                    val sign = if (deltaSec >= 0) "+" else "-"
                                    gestureBadge = "${formatTime(pendingSeekMs)} ($sign${formatTime(abs(deltaSec) * 1000L)})"
                                } else if (axis == 2) {
                                    change.consume()
                                    val delta = -dy / size.height.coerceAtLeast(1)
                                    if (initialLeft) {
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
                                }
                            }
                            if (axis == 1 && !party.isParticipant && totalDur > 0L) {
                                positionMs = pendingSeekMs
                                exoPlayer.seekTo(pendingSeekMs)
                            }
                        }
                    }
            } else {
                m
                    .focusRequester(overlayFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (!showOverlay && !party.isParticipant) {
                                seekByMs(-10_000L)
                                showOverlay = true
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (!showOverlay && !party.isParticipant) {
                                seekByMs(10_000L)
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
        PlayerSurface(
            player = exoPlayer,
            surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
            modifier = Modifier
                .align(Alignment.Center)
                .resizeWithContentScale(ContentScale.Fit, presentationState.videoSizeDp),
        )

        if (!inPipMode) {
            if (doubleTapSide != 0 && doubleTapSec > 0) {
                Box(
                    modifier = Modifier
                        .align(if (doubleTapSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 44.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xAA000000))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Text(
                        if (doubleTapSide < 0) "-${doubleTapSec}s" else "+${doubleTapSec}s",
                        color = TvColors.Text,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            (gestureBadge ?: playerNotice ?: vm.statusMessage)?.let { pill ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(pill, color = TvColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            vm.loadingPlayLabel?.let { loadingText ->
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xDD141419))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                    Text(loadingText, color = TvColors.Text, fontSize = 13.sp)
                    TvFocusButton(onClick = { vm.cancelPlayLoading() }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                        Text("Cancel", fontSize = 12.sp)
                    }
                }
            }

            if (party.reactions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = if (showOverlay) 120.dp else 24.dp),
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
                                colors = listOf(Color(0xC8000000), Color.Transparent, Color(0xD8000000))
                            )
                        )
                        .padding(horizontal = if (isTv) 36.dp else 16.dp, vertical = if (isTv) 28.dp else 14.dp),
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!isTv) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TvColors.Text)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.showName, color = TvColors.Text, fontSize = if (isTv) 24.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${session.playable.title} · ${currentLink.name}", color = TvColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (party.active) {
                                TvFocusButton(onClick = { party.openChatDrawer() }, accent = true, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                    val dot = if (party.unreadChat) " •" else ""
                                    Text("${party.code.orEmpty()} (${party.members.size})$dot", fontSize = 12.sp)
                                }
                                if (!isTv && party.code != null) {
                                    PlayerIconBtn(Icons.Rounded.Share, "Share Code") {
                                        onShareText("Devuz Watch Party", "Join room ${party.code}")
                                    }
                                }
                            } else {
                                if (isTv) {
                                    TvFocusButton(onClick = { party.createRoom() }, enabled = !party.busy) {
                                        Text(if (party.busy) "Party..." else "Host Party", fontSize = 12.sp)
                                    }
                                } else {
                                    PlayerIconBtn(Icons.Rounded.Group, "Host Watch Party", enabled = !party.busy) { party.createRoom() }
                                }
                            }
                            if (!isTv) {
                                PlayerIconBtn(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", onClick = onEnterPip)
                                PlayerIconBtn(Icons.Rounded.ScreenRotation, "Rotate") { forceLandscape = !forceLandscape }
                                PlayerIconBtn(Icons.AutoMirrored.Rounded.OpenInNew, "External Player") {
                                    exoPlayer.pause()
                                    openInExternalPlayer(context, currentLink, session.showName) {
                                        playerNotice = "No external video player found."
                                    }
                                }
                            }
                        }
                    }

                    // Center mobile Play / Pause & -10s / +10s circles
                    if (!isTv && !party.isParticipant && vm.loadingPlayData == null) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(36.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircleOverlayBtn(Icons.Rounded.Replay10, "-10s", 46.dp) { seekByMs(-10_000L) }
                            CircleOverlayBtn(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (isPlaying) "Pause" else "Play",
                                62.dp,
                            ) {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            CircleOverlayBtn(Icons.Rounded.Forward10, "+10s", 46.dp) { seekByMs(10_000L) }
                        }
                    }

                    // Bottom bar & menus
                    Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()) {
                        when (activeMenu) {
                            "sources" -> {
                                Text("Stream Sources", color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                                    itemsIndexed(session.links) { idx, item ->
                                        FilterChipPill(item.name, selected = idx == linkIndex, onClick = { linkIndex = idx; activeMenu = null })
                                    }
                                }
                            }
                            "subs" -> {
                                Text("Subtitles", color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                                    item {
                                        FilterChipPill("Off", selected = extSubIndex == -1 && embeddedSubKey == null, onClick = {
                                            extSubIndex = -1
                                            embeddedSubKey = null
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                                                .build()
                                            activeMenu = null
                                        })
                                    }
                                    itemsIndexed(session.subtitles) { idx, sub ->
                                        FilterChipPill(sub.lang, selected = idx == extSubIndex && embeddedSubKey == null, onClick = {
                                            embeddedSubKey = null
                                            extSubIndex = idx
                                            activeMenu = null
                                        })
                                    }
                                    items(embeddedTextOptions) { opt ->
                                        val active = embeddedSubKey?.let { it.first == opt.group && it.second == opt.trackIndex } == true
                                        FilterChipPill(opt.label, selected = active, onClick = {
                                            embeddedSubKey = opt.group to opt.trackIndex
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                .build()
                                            activeMenu = null
                                        })
                                    }
                                }
                            }
                            "audio" -> {
                                Text("Audio Track", color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                                    items(audioOptions) { opt ->
                                        FilterChipPill(opt.label, selected = opt.selected, onClick = {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                .build()
                                            activeMenu = null
                                        })
                                    }
                                }
                            }
                        }

                        val pct = if (scrubbing) scrubFraction else if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                        if (!isTv && !party.isParticipant) {
                            YoutubeSeekBar(
                                fraction = pct,
                                durationMs = durationMs,
                                scrubbing = scrubbing,
                                onScrub = { f -> scrubbing = true; scrubFraction = f },
                                onScrubEnd = { f ->
                                    seekToFraction(f)
                                    scrubbing = false
                                },
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(TvColors.Outline)) {
                                Box(modifier = Modifier.fillMaxWidth(pct).height(4.dp).background(TvColors.Accent))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${formatTime(if (scrubbing && durationMs > 0L) (scrubFraction * durationMs).toLong() else positionMs)} / ${formatTime(durationMs)}",
                                color = TvColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (party.isParticipant) Text("Synced to host", color = TvColors.AccentHover, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }

                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (isTv && !party.isParticipant) {
                                TvFocusButton(
                                    onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                                    accent = true,
                                    modifier = Modifier.focusRequester(playBtnFocus),
                                ) { Text(if (isPlaying) "Pause" else "Play") }
                                TvFocusButton(onClick = { seekByMs(-10_000L) }) { Text("-10s") }
                                TvFocusButton(onClick = { seekByMs(10_000L) }) { Text("+10s") }
                            }
                            if (session.links.size > 1) {
                                FilterChipPill(
                                    label = "Source (${linkIndex + 1}/${session.links.size})",
                                    selected = activeMenu == "sources",
                                    onClick = { activeMenu = if (activeMenu == "sources") null else "sources" },
                                )
                            }
                            if (session.subtitles.isNotEmpty() || embeddedTextOptions.isNotEmpty()) {
                                FilterChipPill(
                                    label = "Subtitles",
                                    selected = activeMenu == "subs",
                                    onClick = { activeMenu = if (activeMenu == "subs") null else "subs" },
                                )
                            }
                            if (audioOptions.size > 1) {
                                FilterChipPill(
                                    label = "Audio",
                                    selected = activeMenu == "audio",
                                    onClick = { activeMenu = if (activeMenu == "audio") null else "audio" },
                                )
                            }
                            if (!party.isParticipant && session.allItems.nextAfter(session.playable) != null) {
                                val loadingNext = vm.loadingPlayData != null
                                TvFocusButton(
                                    onClick = onNextEpisode,
                                    enabled = !loadingNext,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (loadingNext) {
                                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = TvColors.OnAccent)
                                            Text("Loading...", fontSize = 12.sp)
                                        } else {
                                            Text("Next Ep", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            if (isTv) {
                                TvFocusButton(onClick = onClose) { Text("Exit") }
                            }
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

@Composable
private fun YoutubeSeekBar(
    fraction: Float,
    durationMs: Long,
    scrubbing: Boolean,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
) {
    val latestOnScrub by rememberUpdatedState(onScrub)
    val latestOnScrubEnd by rememberUpdatedState(onScrubEnd)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var cur = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestOnScrub(cur)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val change = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        cur = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestOnScrub(cur)
                    }
                    latestOnScrubEnd(cur)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val barWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val thumbSize = if (scrubbing) 16.dp else 12.dp
        val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
        val trackHeight = if (scrubbing) 5.dp else 3.dp

        if (scrubbing && durationMs > 0L) {
            val previewX = (fraction * barWidthPx - thumbPx).roundToInt().coerceIn(0, (barWidthPx - 60f).roundToInt().coerceAtLeast(0))
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(previewX, -48) }
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xEE141419))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(formatTime((fraction * durationMs).toLong()), color = TvColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(3.dp)).background(Color(0x55FFFFFF))) {
            Box(modifier = Modifier.fillMaxWidth(fraction).height(trackHeight).background(TvColors.Accent))
        }
        val thumbOffsetX = (fraction * (barWidthPx - thumbPx).coerceAtLeast(0f)).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetX, 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(TvColors.Accent),
        )
    }
}

@Composable
private fun PlayerIconBtn(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = description, tint = if (enabled) TvColors.Text else TvColors.TextMuted, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun CircleOverlayBtn(
    icon: ImageVector,
    description: String,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x88000000)),
    ) {
        Icon(icon, contentDescription = description, tint = TvColors.Text, modifier = Modifier.size(size * 0.56f))
    }
}

private fun extractTrackOptions(tracks: Tracks, type: Int, fallbackPrefix: String): List<TrackOption> {
    val result = mutableListOf<TrackOption>()
    tracks.groups.filter { it.type == type }.forEachIndexed { gIdx, group ->
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val fmt = group.getTrackFormat(i)
            val label = listOfNotNull(
                fmt.label?.takeIf { it.isNotBlank() },
                fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let { Locale(it).displayLanguage.ifBlank { it } },
            ).distinct().joinToString(" · ").ifBlank { "$fallbackPrefix ${result.size + 1}" }
            result += TrackOption(
                label = label,
                group = group.mediaTrackGroup,
                trackIndex = i,
                selected = group.isTrackSelected(i),
            )
        }
    }
    return result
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
