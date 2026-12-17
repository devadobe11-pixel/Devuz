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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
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
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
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
import seyir.core.hls.QualityTarget
import seyir.core.nextAfter
import seyir.shared.WatchPartyChatMessage
import seyir.shared.WatchPartyReaction
import seyir.shared.linkBadge
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal val WATCH_PARTY_QUICK_EMOJIS = listOf("😂", "🔥", "😱", "❤️", "👏", "😭")

private data class TrackOption(
    val label: String,
    val group: TrackGroup,
    val trackIndex: Int,
    val selected: Boolean,
)

internal data class VideoQualityOption(
    val label: String,
    val height: Int,
    val group: TrackGroup,
    val trackIndex: Int,
    val selected: Boolean,
)

internal data class VideoQualityCandidate<T>(
    val height: Int,
    val bitrate: Int,
    val selected: Boolean,
    val payload: T,
)

internal fun <T> rankVideoQualityCandidates(candidates: List<VideoQualityCandidate<T>>): List<VideoQualityCandidate<T>> {
    val bestByHeight = linkedMapOf<Int, VideoQualityCandidate<T>>()
    for (candidate in candidates) {
        if (candidate.height <= 0) continue
        val cur = bestByHeight[candidate.height]
        if (cur == null || (candidate.selected && !cur.selected) || (candidate.selected == cur.selected && candidate.bitrate > cur.bitrate)) {
            bestByHeight[candidate.height] = candidate
        }
    }
    return bestByHeight.values.sortedByDescending { it.height }
}

internal fun videoHeightLabel(height: Int): String = if (height >= 2160) "4K" else "${height}p"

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
    var activeMenu by remember { mutableStateOf<String?>(null) } // "sources" | "quality" | "subs" | "audio" | null
    var selectedVideoHeight by remember(session) { mutableStateOf<Int?>(null) }
    var focusTargetAfterReveal by remember { mutableStateOf("play") } // "play" | "seek"
    var forceLandscape by remember { mutableStateOf(!isTv) }
    var positionMs by remember(session) { mutableLongStateOf(session.resumeMs) }
    var durationMs by remember(session) { mutableLongStateOf(0L) }
    var pendingSeekMs by remember(session) { mutableLongStateOf(-1L) }
    var preSeekPosMs by remember(session) { mutableLongStateOf(-1L) }
    var pendingSeekAtMs by remember(session) { mutableLongStateOf(0L) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember(session) { mutableStateOf(true) }
    var gestureBadge by remember { mutableStateOf<String?>(null) }
    var playerNotice by remember(session) { mutableStateOf<String?>(null) }
    var triedAutoSkip by remember(session) { mutableIntStateOf(0) }
    var doubleTapSide by remember { mutableIntStateOf(0) } // -1 left | 1 right
    var doubleTapSec by remember { mutableIntStateOf(0) }
    var doubleTapSeq by remember { mutableIntStateOf(0) }
    var prefetchedThisSession by remember(session) { mutableStateOf(false) }

    val latestSession by rememberUpdatedState(session)
    val latestOnNextEpisode by rememberUpdatedState(onNextEpisode)
    val latestOnProgress by rememberUpdatedState(onProgress)
    val currentLinkIndex by rememberUpdatedState(linkIndex)
    val latestPositionMs by rememberUpdatedState(positionMs)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val playBtnFocus = remember { FocusRequester() }
    val seekBarFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }

    val currentLink = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]

    fun advanceOrWarn(reason: String) {
        val activeSession = latestSession
        val idx = currentLinkIndex
        if (idx + 1 < activeSession.links.size && triedAutoSkip < activeSession.links.size - 1) {
            triedAutoSkip += 1
            val nextIdx = idx + 1
            playerNotice = "$reason — switching to Source ${nextIdx + 1}..."
            linkIndex = nextIdx
        } else {
            playerNotice = reason
            isBuffering = false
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
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 35_000, 1_000, 1_500)
            .build()
        ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                playWhenReady = true
            }
    }

    fun seekToTargetMs(targetMs: Long) {
        val clean = targetMs.coerceAtLeast(0L)
        preSeekPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        pendingSeekMs = clean
        pendingSeekAtMs = System.currentTimeMillis()
        positionMs = clean
        interactionTick += 1
        exoPlayer.seekTo(clean)
    }

    fun seekByMs(deltaMs: Long) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        val base = if (pendingSeekMs >= 0L) pendingSeekMs else exoPlayer.currentPosition.coerceAtLeast(0L)
        seekToTargetMs((base + deltaMs).coerceIn(0L, dur))
    }

    fun seekToFraction(fraction: Float) {
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs
        if (dur <= 0L) return
        seekToTargetMs((fraction.coerceIn(0f, 1f) * dur).toLong())
    }

    DisposableEffect(isTv, forceLandscape) {
        onSetFullscreen(true, forceLandscape && !isTv)
        onDispose { onSetFullscreen(false, false) }
    }

    // Lifecycle ties to exoPlayer, NOT session, so Next Ep doesn't release the active player.
    DisposableEffect(exoPlayer) {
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
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) playerNotice = null
                val activeSession = latestSession
                val playlist = vm.currentPlaylist.ifEmpty { activeSession.allItems }
                if (state == Player.STATE_ENDED && !party.isParticipant && playlist.nextAfter(activeSession.playable) != null) {
                    latestOnNextEpisode()
                }
            }
        }
        val analytics = object : AnalyticsListener {
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                playerNotice = null
                isBuffering = false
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
                media = vm.partyMediaFor(latestSession),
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
                preSeekPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                pendingSeekMs = targetMs
                pendingSeekAtMs = System.currentTimeMillis()
                positionMs = targetMs
                exoPlayer.seekTo(targetMs)
            }
        }

        onDispose {
            vm.playerSnapshotProvider = null
            vm.playerParticipantApplier = null
            onRegisterBackgroundPause(null)
            exoPlayer.removeListener(listener)
            exoPlayer.removeAnalyticsListener(analytics)
            mediaSession.release()
            exoPlayer.release()
        }
    }

    DisposableEffect(session) {
        onDispose {
            latestOnProgress(exoPlayer.currentPosition.coerceAtLeast(0L), exoPlayer.duration.coerceAtLeast(0L))
        }
    }

    LaunchedEffect(session, linkIndex) {
        selectedVideoHeight = null
        val target = vm.effectiveQualityPreference().target
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearVideoSizeConstraints()
            .setForceLowestBitrate(false)
            .apply {
                when (target) {
                    QualityTarget.Highest -> Unit
                    QualityTarget.Lowest -> setForceLowestBitrate(true)
                    is QualityTarget.MaxHeight -> setMaxVideoSize(Int.MAX_VALUE, target.height)
                }
            }
            .build()
    }

    LaunchedEffect(session, linkIndex, extSubIndex) {
        isBuffering = true
        val link = session.links[linkIndex.coerceIn(0, session.links.lastIndex)]
        val headers = buildHttpHeaders(link)
        val dataSourceFactory = OkHttpDataSource.Factory(vm.streamClient).apply {
            headers["User-Agent"]?.let(::setUserAgent)
            if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
        }
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(1))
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

        val seekTarget = latestPositionMs.coerceAtLeast(0L)
        if (seekTarget > 0L) {
            preSeekPosMs = 0L
            pendingSeekMs = seekTarget
            pendingSeekAtMs = System.currentTimeMillis()
        } else {
            pendingSeekMs = -1L
            preSeekPosMs = -1L
        }
        exoPlayer.stop()
        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        exoPlayer.prepare()
        if (seekTarget > 0L) exoPlayer.seekTo(seekTarget)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, extSubIndex < 0 && embeddedSubKey == null)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .build()
    }

    LaunchedEffect(exoPlayer, session, showOverlay) {
        var tick = 0
        var activeWatchMs = 0L
        val stepMs = if (showOverlay) 250L else 1000L
        while (true) {
            if (!scrubbing) {
                val actualPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val actualDur = exoPlayer.duration.coerceAtLeast(0L)
                if (actualDur > 0L) durationMs = actualDur
                if (exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY) {
                    activeWatchMs += stepMs
                }
                if (pendingSeekMs >= 0L) {
                    val elapsed = System.currentTimeMillis() - pendingSeekAtMs
                    val settled = abs(actualPos - pendingSeekMs) <= 4_000L ||
                        (exoPlayer.playbackState == Player.STATE_READY && preSeekPosMs >= 0L && abs(actualPos - preSeekPosMs) > 2_000L && elapsed > 400L) ||
                        (elapsed > 6_000L && exoPlayer.playbackState == Player.STATE_READY)
                    if (settled) {
                        pendingSeekMs = -1L
                        preSeekPosMs = -1L
                        positionMs = actualPos
                    } else {
                        positionMs = pendingSeekMs
                    }
                } else {
                    positionMs = actualPos
                }
                if (!prefetchedThisSession && activeWatchMs >= 15_000L) {
                    prefetchedThisSession = true
                    vm.prefetchNextEpisode(latestSession)
                }
            }
            val saveEvery = if (showOverlay) 40 else 10
            if (tick++ % saveEvery == 0 && durationMs > 0L) {
                latestOnProgress(positionMs, durationMs)
            }
            delay(stepMs)
        }
    }

    LaunchedEffect(showOverlay, activeMenu, isPlaying, party.chatOpen, scrubbing, vm.loadingPlayData, interactionTick) {
        if (showOverlay && activeMenu == null && !party.chatOpen && !scrubbing && isPlaying && vm.loadingPlayData == null) {
            delay(2500L)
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

    LaunchedEffect(showOverlay, party.chatOpen, isTv) {
        if (!isTv || party.chatOpen) return@LaunchedEffect
        if (showOverlay) {
            val target = if (focusTargetAfterReveal == "seek" && !party.isParticipant) seekBarFocus else playBtnFocus
            runCatching { target.requestFocus() }
        } else {
            runCatching { overlayFocus.requestFocus() }
        }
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
    val videoOptions = remember(tracksSnapshot) { extractVideoQualityOptions(tracksSnapshot) }
    val currentQualityLabel = remember(selectedVideoHeight, videoOptions, currentLink) {
        val selH = selectedVideoHeight
        when {
            selH != null -> if (selH >= 2160) "4K" else "${selH}p"
            videoOptions.size > 1 -> videoOptions.firstOrNull { it.selected }?.let { "Auto (${it.label})" } ?: "Auto"
            videoOptions.size == 1 -> videoOptions.first().label
            else -> linkBadge(currentLink) ?: "Auto"
        }
    }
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
                            // Never hijack touches already claimed by YoutubeSeekBar or overlay buttons.
                            val down = awaitFirstDown(requireUnconsumed = true)
                            var axis = 0 // 0=none, 1=horizontal, 2=vertical
                            var accX = 0f
                            var accY = 0f
                            val startX = down.position.x
                            val startPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                            val totalDur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs
                            val initialLeft = startX < size.width / 2f
                            var pendingSwipeMs = startPosMs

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
                                if (!change.pressed || change.isConsumed) break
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
                                    pendingSwipeMs = (startPosMs + deltaSec * 1000L).coerceIn(0L, totalDur)
                                    val sign = if (deltaSec >= 0) "+" else "-"
                                    gestureBadge = "${formatTime(pendingSwipeMs)} ($sign${formatTime(abs(deltaSec) * 1000L)})"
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
                                seekToTargetMs(pendingSwipeMs)
                            }
                        }
                    }
            } else {
                m
                    .focusRequester(overlayFocus)
                    .focusable(enabled = isTv && !showOverlay && !party.chatOpen)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown || party.chatOpen) return@onPreviewKeyEvent false
                        if (showOverlay) interactionTick += 1
                        when (ev.nativeKeyEvent.keyCode) {
                            AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                if (!party.isParticipant) {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                                focusTargetAfterReveal = "play"
                                showOverlay = true
                                interactionTick += 1
                                true
                            }
                            AndroidKeyEvent.KEYCODE_MEDIA_PLAY -> {
                                if (!party.isParticipant) exoPlayer.play()
                                focusTargetAfterReveal = "play"
                                showOverlay = true
                                interactionTick += 1
                                true
                            }
                            AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                if (!party.isParticipant) exoPlayer.pause()
                                focusTargetAfterReveal = "play"
                                showOverlay = true
                                interactionTick += 1
                                true
                            }
                            AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                                if (!party.isParticipant) seekByMs(if (ev.nativeKeyEvent.repeatCount >= 4) -30_000L else -10_000L)
                                focusTargetAfterReveal = "seek"
                                showOverlay = true
                                interactionTick += 1
                                true
                            }
                            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                                if (!party.isParticipant) seekByMs(if (ev.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L)
                                focusTargetAfterReveal = "seek"
                                showOverlay = true
                                interactionTick += 1
                                true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (!showOverlay && !party.isParticipant) {
                                seekByMs(-10_000L)
                                focusTargetAfterReveal = "seek"
                                showOverlay = true
                                interactionTick += 1
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (!showOverlay && !party.isParticipant) {
                                seekByMs(10_000L)
                                focusTargetAfterReveal = "seek"
                                showOverlay = true
                                interactionTick += 1
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER -> if (!showOverlay) {
                                if (!party.isParticipant) {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }
                                focusTargetAfterReveal = "play"
                                showOverlay = true
                                interactionTick += 1
                                true
                            } else false
                            AndroidKeyEvent.KEYCODE_DPAD_UP,
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                            AndroidKeyEvent.KEYCODE_MENU -> if (!showOverlay) {
                                focusTargetAfterReveal = "play"
                                showOverlay = true
                                interactionTick += 1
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
            surfaceType = preferredPlayerSurfaceType(isTv),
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

            val centerNotice = gestureBadge ?: playerNotice ?: if (vm.loadingPlayLabel == null) vm.statusMessage else null
            centerNotice?.let { pill ->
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

            if (isBuffering && vm.loadingPlayLabel == null && centerNotice == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(36.dp),
                    strokeWidth = 3.dp,
                    color = TvColors.Accent,
                )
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

            // Desktop-style floating emojis (bare glyph + shadow, 850ms rise & fade)
            if (party.active && party.reactions.isNotEmpty()) {
                WatchPartyReactionOverlay(
                    reactions = party.reactions,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = if (showOverlay) 126.dp else 32.dp),
                )
            }

            // 2.5s incoming chat peek when drawer is closed
            if (party.active && !party.chatOpen) {
                WatchPartyChatPeekPill(
                    peek = party.chatPeek,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 24.dp, bottom = if (showOverlay) 114.dp else 24.dp),
                )
            }

            if (showOverlay && !party.chatOpen) {
                val overlayShadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 8f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xB80A0608), Color.Transparent, Color(0xCE0A0608))
                            )
                        )
                        .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 24.dp else 14.dp),
                ) {
                    // Top bar
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!isTv) {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.size(40.dp).appleTvGlass(CircleShape),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                session.showName,
                                color = Color.White,
                                fontSize = if (isTv) 24.sp else 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = androidx.compose.ui.text.TextStyle(shadow = overlayShadow),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${session.playable.title} · ${currentLink.name}",
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                style = androidx.compose.ui.text.TextStyle(shadow = overlayShadow),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (party.active) {
                                FilterChipPill(
                                    label = "${party.code.orEmpty()} (${party.members.size})",
                                    selected = false,
                                    onClick = {
                                        if (!isTv && party.code != null) {
                                            onShareText("Devuz Watch Party", "Join room ${party.code}")
                                        } else {
                                            party.openChatDrawer()
                                        }
                                    },
                                )
                                if (isTv) {
                                    TvFocusButton(onClick = { party.openChatDrawer() }, accent = party.unreadChat, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                                        Text(if (party.unreadChat) "Chat •" else "Chat", fontSize = 12.sp)
                                    }
                                } else {
                                    Box {
                                        PlayerIconBtn(Icons.AutoMirrored.Rounded.Chat, "Watch Party Chat") {
                                            party.openChatDrawer()
                                        }
                                        if (party.unreadChat) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(top = 8.dp, end = 8.dp)
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(TvColors.Accent),
                                            )
                                        }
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

                    // Center mobile frosted Apple orbs: -10s / Play-Pause / +10s
                    if (!isTv && !party.isParticipant && vm.loadingPlayData == null && !isBuffering) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircleOverlayBtn(Icons.Rounded.Replay10, "-10s", 48.dp) { seekByMs(-10_000L) }
                            CircleOverlayBtn(
                                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                if (isPlaying) "Pause" else "Play",
                                68.dp,
                            ) {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            CircleOverlayBtn(Icons.Rounded.Forward10, "+10s", 48.dp) { seekByMs(10_000L) }
                        }
                    }

                    // Bottom floating smoked-glass dock & menus
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .appleTvGlass(RoundedCornerShape(22.dp), elevated = true)
                            .padding(horizontal = if (isTv) 20.dp else 16.dp, vertical = if (isTv) 14.dp else 12.dp),
                    ) {
                        when (activeMenu) {
                            "sources" -> {
                                Text("Stream Sources", color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                                    itemsIndexed(session.links) { idx, item ->
                                        val badge = linkBadge(item)?.takeUnless { item.name.contains(it, ignoreCase = true) }
                                        val sourceLabel = listOfNotNull(item.name.takeIf { it.isNotBlank() } ?: "Source ${idx + 1}", badge).joinToString(" · ")
                                        FilterChipPill(sourceLabel, selected = idx == linkIndex, onClick = {
                                            interactionTick += 1
                                            linkIndex = idx
                                            activeMenu = null
                                        })
                                    }
                                }
                            }
                            "quality" -> {
                                Text("Resolution", color = TvColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 6.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                                    item {
                                        FilterChipPill("Auto", selected = selectedVideoHeight == null, onClick = {
                                            interactionTick += 1
                                            selectedVideoHeight = null
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .clearVideoSizeConstraints()
                                                .setForceLowestBitrate(false)
                                                .build()
                                            activeMenu = null
                                        })
                                    }
                                    items(videoOptions) { opt ->
                                        FilterChipPill(opt.label, selected = selectedVideoHeight == opt.height, onClick = {
                                            interactionTick += 1
                                            selectedVideoHeight = opt.height
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .clearVideoSizeConstraints()
                                                .setForceLowestBitrate(false)
                                                .setOverrideForType(TrackSelectionOverride(opt.group, opt.trackIndex))
                                                .build()
                                            activeMenu = null
                                        })
                                    }
                                    if (session.links.size > 1) {
                                        item {
                                            FilterChipPill("Switch Source (${linkIndex + 1}/${session.links.size})", selected = false, onClick = {
                                                interactionTick += 1
                                                activeMenu = "sources"
                                            })
                                        }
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
                        } else if (isTv && !party.isParticipant) {
                            TvFocusableSeekBar(
                                fraction = pct,
                                focusRequester = seekBarFocus,
                                onStepSeek = { deltaMs -> seekByMs(deltaMs) },
                                onTogglePlay = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    interactionTick += 1
                                },
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x44FFFFFF))) {
                                Box(modifier = Modifier.fillMaxWidth(pct).height(4.dp).background(Color.White))
                            }
                        }

                        val curMs = if (scrubbing && durationMs > 0L) (scrubFraction * durationMs).toLong() else positionMs
                        val timeStyle = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                formatTime(curMs),
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                style = timeStyle,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (party.isParticipant) {
                                    Text("Synced to host", color = TvColors.AccentHover, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (durationMs > 0L) {
                                    Text(
                                        "-${formatTime((durationMs - curMs).coerceAtLeast(0L))}",
                                        color = Color.White.copy(alpha = 0.64f),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        style = timeStyle,
                                    )
                                }
                            }
                        }

                        val playerBarItems: @Composable () -> Unit = {
                            if (isTv && !party.isParticipant) {
                                TvFocusButton(
                                    onClick = {
                                        interactionTick += 1
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    },
                                    accent = true,
                                    modifier = Modifier.focusRequester(playBtnFocus),
                                ) { Text(if (isPlaying) "Pause" else "Play") }
                            }
                            FilterChipPill(
                                label = "Res: $currentQualityLabel",
                                selected = activeMenu == "quality",
                                onClick = {
                                    interactionTick += 1
                                    if (videoOptions.size > 1) {
                                        activeMenu = if (activeMenu == "quality") null else "quality"
                                    } else {
                                        playerNotice = if (session.links.size > 1) {
                                            "Only $currentQualityLabel in this link — open Source to switch"
                                        } else {
                                            "Stream provides $currentQualityLabel only"
                                        }
                                    }
                                },
                            )
                            if (session.links.size > 1) {
                                FilterChipPill(
                                    label = "Source (${linkIndex + 1}/${session.links.size})",
                                    selected = activeMenu == "sources",
                                    onClick = {
                                        interactionTick += 1
                                        activeMenu = if (activeMenu == "sources") null else "sources"
                                    },
                                )
                            }
                            if (session.subtitles.isNotEmpty() || embeddedTextOptions.isNotEmpty()) {
                                FilterChipPill(
                                    label = "Subtitles",
                                    selected = activeMenu == "subs",
                                    onClick = {
                                        interactionTick += 1
                                        activeMenu = if (activeMenu == "subs") null else "subs"
                                    },
                                )
                            }
                            if (audioOptions.size > 1) {
                                FilterChipPill(
                                    label = "Audio",
                                    selected = activeMenu == "audio",
                                    onClick = {
                                        interactionTick += 1
                                        activeMenu = if (activeMenu == "audio") null else "audio"
                                    },
                                )
                            }
                            val playlist = vm.currentPlaylist.ifEmpty { session.allItems }
                            if (!party.isParticipant && playlist.nextAfter(session.playable) != null) {
                                val loadingNext = vm.loadingPlayData != null
                                TvFocusButton(
                                    onClick = {
                                        interactionTick += 1
                                        onNextEpisode()
                                    },
                                    enabled = !loadingNext,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (loadingNext) {
                                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = TvColors.Accent)
                                            Text("Loading...", fontSize = 12.sp)
                                        } else {
                                            Text("Next Ep", fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            if (party.active) {
                                WatchPartyEmojiStrip(
                                    onEmoji = { emoji ->
                                        interactionTick += 1
                                        party.sendReaction(emoji)
                                    },
                                )
                            }
                            if (isTv) {
                                TvFocusButton(
                                    onClick = onClose,
                                    modifier = if (party.isParticipant) Modifier.focusRequester(playBtnFocus) else Modifier,
                                ) { Text("Exit") }
                            }
                        }

                        if (isTv) {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) { playerBarItems() }
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) { playerBarItems() }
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
private fun TvFocusableSeekBar(
    fraction: Float,
    focusRequester: FocusRequester,
    onStepSeek: (deltaMs: Long) -> Unit,
    onTogglePlay: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                        onStepSeek(if (ev.nativeKeyEvent.repeatCount >= 4) -30_000L else -10_000L)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        onStepSeek(if (ev.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER -> {
                        onTogglePlay()
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val barWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val trackHeight = if (focused) 7.dp else 4.dp
        val thumbSize = if (focused) 16.dp else 10.dp
        val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(4.dp))
                .background(if (focused) Color(0x66FFFFFF) else Color(0x38FFFFFF)),
        ) {
            Box(modifier = Modifier.fillMaxWidth(fraction).height(trackHeight).background(Color.White))
        }
        val thumbX = (fraction * (barWidthPx - thumbPx).coerceAtLeast(0f)).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbX, 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White),
        )
        if (focused) {
            Text(
                "◀ -10s  ·  Hold to scrub  ·  +10s ▶",
                color = TvColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, -22) }
                    .appleTvGlass(RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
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
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xE0181013))
                    .border(1.dp, TvColors.Hairline, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(formatTime((fraction * durationMs).toLong()), color = TvColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(3.dp)).background(Color(0x44FFFFFF))) {
            Box(modifier = Modifier.fillMaxWidth(fraction).height(trackHeight).background(Color.White))
        }
        val thumbOffsetX = (fraction * (barWidthPx - thumbPx).coerceAtLeast(0f)).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetX, 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(Color.White),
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
            .appleTvGlass(CircleShape, elevated = true),
    ) {
        Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size * 0.54f))
    }
}

private fun extractTrackOptions(tracks: Tracks, type: Int, fallbackPrefix: String): List<TrackOption> {
    val result = mutableListOf<TrackOption>()
    tracks.groups.filter { it.type == type }.forEachIndexed { _, group ->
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

internal fun extractVideoQualityOptions(tracks: Tracks): List<VideoQualityOption> {
    val raw = mutableListOf<VideoQualityCandidate<Pair<TrackGroup, Int>>>()
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val fmt = group.getTrackFormat(i)
            if (fmt.height <= 0) continue
            raw += VideoQualityCandidate(
                height = fmt.height,
                bitrate = fmt.bitrate.coerceAtLeast(0),
                selected = group.isTrackSelected(i),
                payload = group.mediaTrackGroup to i,
            )
        }
    }
    return rankVideoQualityCandidates(raw).map { best ->
        VideoQualityOption(
            label = videoHeightLabel(best.height),
            height = best.height,
            group = best.payload.first,
            trackIndex = best.payload.second,
            selected = best.selected,
        )
    }
}

@Composable
private fun WatchPartyReactionOverlay(reactions: List<WatchPartyReaction>, modifier: Modifier) {
    val recent = reactions.takeLast(8)
    if (recent.isEmpty()) return
    Box(modifier.size(width = 160.dp, height = 140.dp)) {
        recent.forEach { reaction ->
            key(reaction.id) {
                FloatingPartyEmoji(reaction, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

@Composable
private fun FloatingPartyEmoji(reaction: WatchPartyReaction, modifier: Modifier) {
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
        fontSize = 28.sp,
        style = androidx.compose.ui.text.TextStyle(
            shadow = Shadow(Color.Black.copy(alpha = 0.7f), Offset(0f, 2f), 6f),
        ),
    )
}

@Composable
private fun WatchPartyChatPeekPill(peek: WatchPartyChatMessage?, modifier: Modifier) {
    var shown by remember { mutableStateOf<WatchPartyChatMessage?>(null) }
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
            modifier = Modifier
                .shadow(8.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xD8161619))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            color = TvColors.Text,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchPartyEmojiStrip(onEmoji: (String) -> Unit) {
    if (LocalIsTv.current) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WATCH_PARTY_QUICK_EMOJIS.forEach { emoji ->
                TvFocusButton(
                    onClick = { onEmoji(emoji) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) { Text(emoji, fontSize = 15.sp) }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(TvColors.SurfaceHigh)
                .border(1.dp, TvColors.Hairline, RoundedCornerShape(20.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WATCH_PARTY_QUICK_EMOJIS.forEach { emoji ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onEmoji(emoji) }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(emoji, fontSize = 16.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerWatchPartyDrawer(vm: TvViewModel, modifier: Modifier = Modifier) {
    val party = vm.watchParty
    val isTv = LocalIsTv.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val hideFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (isTv) runCatching { hideFocus.requestFocus() }
    }
    LaunchedEffect(party.messages.size) {
        if (party.messages.isNotEmpty()) listState.animateScrollToItem(party.messages.lastIndex)
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 280.dp, max = 340.dp)
            .background(Color(0xEE151519))
            .border(1.dp, TvColors.Outline)
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .imePadding()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Room ${party.code.orEmpty()}", color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("${party.members.size} watching", color = TvColors.TextMuted, fontSize = 12.sp)
            }
            TvFocusButton(
                onClick = { party.closeChatDrawer() },
                modifier = Modifier.focusRequester(hideFocus),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("Hide", fontSize = 12.sp)
            }
        }

        WatchPartyEmojiStrip(onEmoji = { party.sendReaction(it) })

        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (party.messages.isEmpty()) {
                item {
                    Text("No messages yet.", color = TvColors.TextMuted, fontSize = 12.sp)
                }
            }
            items(party.messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(TvColors.SurfaceHigh)
                        .padding(8.dp),
                ) {
                    Text(
                        if (msg.role == "host") "${msg.senderName} (Host)" else msg.senderName,
                        color = if (msg.role == "host") TvColors.Accent else TvColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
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
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = TvColors.OnPrimarySurface, modifier = Modifier.size(16.dp))
            }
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

@OptIn(UnstableApi::class)
internal fun preferredPlayerSurfaceType(isTv: Boolean): Int =
    if (isTv) SURFACE_TYPE_SURFACE_VIEW else SURFACE_TYPE_TEXTURE_VIEW

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
