package seyir.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import seyir.app.data.JsonStore
import seyir.app.i18n.I18n
import seyir.core.Playable
import seyir.core.SeyirLog
import seyir.core.playables
import seyir.core.player.ControlCommand
import seyir.core.player.MediaTrack
import seyir.core.player.PlayerState
import seyir.core.player.SubtitlePlanner
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletionStage
import kotlin.math.abs

enum class WatchPartyRole { Host, Participant }

@JsonIgnoreProperties(ignoreUnknown = true)
data class WatchPartyMedia(
    val pluginInternalName: String,
    val provider: String,
    val repoUrl: String? = null,
    val loadUrl: String,
    val showName: String,
    val posterUrl: String? = null,
    val episodeUrl: String,
    val episodeTitle: String,
    val season: Int? = null,
    val episode: Int? = null,
) {
    fun key(): String = "$provider|$loadUrl|$episodeUrl"
}

@JsonIgnoreProperties(ignoreUnknown = true)
data class WatchPartySync(
    val positionSec: Double = 0.0,
    val paused: Boolean = false,
    val speed: Double = 1.0,
    val subtitleLang: String? = null,
    val audioLang: String? = null,
    val revision: Long = 0L,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WatchPartyMember(
    val id: String = "",
    val name: String = "",
    val role: String = "participant",
)

data class WatchPartyChatMessage(
    val id: String,
    val senderName: String,
    val role: String,
    val text: String,
    val ts: Long,
)

data class WatchPartyReaction(
    val id: String,
    val senderName: String,
    val emoji: String,
    val ts: Long,
)

data class PendingPluginInstall(
    val code: String,
    val pluginName: String,
    val repoUrl: String,
    val media: WatchPartyMedia,
)

@JsonIgnoreProperties(ignoreUnknown = true)
private data class RoomInfoDto(
    val exists: Boolean = false,
    val code: String? = null,
    val formattedCode: String? = null,
    val hostToken: String? = null,
    val memberCount: Int = 0,
    val maxMembers: Int = 4,
    val media: WatchPartyMedia? = null,
    val sync: WatchPartySync? = null,
    val members: List<WatchPartyMember> = emptyList(),
    val error: String? = null,
)

/**
 * Step 1 Watch Party client service: room creation/joining, plugin auto-install,
 * host-authoritative playback sync, and room text chat + emoji reactions.
 */
class WatchPartyService(private val controller: AppController) {
    var active by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var code by mutableStateOf<String?>(null)
        private set
    var role by mutableStateOf<WatchPartyRole?>(null)
        private set
    var members by mutableStateOf<List<WatchPartyMember>>(emptyList())
        private set
    var media by mutableStateOf<WatchPartyMedia?>(null)
        private set
    var statusNote by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var joinStreamError by mutableStateOf<String?>(null)
        private set
    var unreadChat by mutableStateOf(false)
    var chatOpen by mutableStateOf(false)
    var chatPeek by mutableStateOf<WatchPartyChatMessage?>(null)
    var followHostTracks by mutableStateOf(true)
        private set
    var pendingPluginInstall by mutableStateOf<PendingPluginInstall?>(null)
        private set

    val messages = mutableStateListOf<WatchPartyChatMessage>()
    val reactions = mutableStateListOf<WatchPartyReaction>()

    val isHost: Boolean get() = active && role == WatchPartyRole.Host
    val isParticipantLocked: Boolean get() = active && role == WatchPartyRole.Participant

    private val http: HttpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    @Volatile
    private var ws: WebSocket? = null
    private var hostToken: String? = null
    private var syncJob: Job? = null
    private var playJob: Job? = null
    private var latestSync: WatchPartySync? = null
    private var latestSyncAtMs: Long = 0L
    private var loadedMediaKey: String? = null
    private var lastParticipantSeekAtMs = 0L

    fun effectiveNickname(): String =
        controller.settings.watchPartyNickname.trim()
            .ifBlank { System.getProperty("user.name")?.trim().orEmpty() }
            .ifBlank { "Guest" }

    fun createRoom() {
        if (busy || active) return
        val ctx = controller.playback.activeContext ?: run {
            error = I18n.current.watchPartyCreateNeedMovie
            return
        }
        val (internalName, repoUrl) = controller.plugins.originOf(ctx.provider)
            ?: (ctx.provider to null)
        val partyMedia = ctx.toPartyMedia(internalName, repoUrl)
        val state = controller.playback.embedded.controls?.state?.value
        val activePrefs = controller.playback.currentEffectiveTrackPrefs(ctx)
        val initialSub = subtitleKeyOf(state)
            ?: if (!activePrefs.subtitleEnabled) "" else activePrefs.subtitleLang
        val initialAudio = audioKeyOf(state) ?: activePrefs.audioLang
        val initialSync = WatchPartySync(
            positionSec = state?.position ?: 0.0,
            paused = state?.paused ?: false,
            speed = state?.speed ?: 1.0,
            subtitleLang = initialSub,
            audioLang = initialAudio,
        )

        error = null
        statusNote = null
        joinStreamError = null
        busy = true

        controller.scope.launch(Dispatchers.IO) {
            try {
                val base = normalizeServerUrl(controller.settings.watchPartyServerUrl)
                val body = JsonStore.mapper.writeValueAsString(mapOf("media" to partyMedia, "sync" to initialSync))
                val req = HttpRequest.newBuilder(URI.create("$base/rooms"))
                    .timeout(Duration.ofSeconds(10))
                    .header("content-type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build()
                val res = http.send(req, HttpResponse.BodyHandlers.ofString())
                if (res.statusCode() !in 200..299) {
                    throw IllegalStateException("Server returned HTTP ${res.statusCode()}")
                }
                val dto = JsonStore.mapper.readValue(res.body(), RoomInfoDto::class.java)
                val createdCode = dto.code ?: throw IllegalStateException("Missing room code")
                val token = dto.hostToken ?: throw IllegalStateException("Missing host token")

                openSocket(base, createdCode, token)
                withContext(Dispatchers.Main) {
                    hostToken = token
                    code = dto.formattedCode ?: formatRoomCode(createdCode)
                    role = WatchPartyRole.Host
                    media = partyMedia
                    latestSync = initialSync
                    latestSyncAtMs = System.currentTimeMillis()
                    members = dto.members
                    messages.clear()
                    reactions.clear()
                    unreadChat = false
                    active = true
                    busy = false
                    statusNote = null
                    controller.playback.embedded.showNotice("Watch Party: $code")
                }
                startHostSyncLoop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SeyirLog.w(TAG, "Watch Party room creation failed", e)
                withContext(Dispatchers.Main) {
                    val msg = e.message?.takeIf { it.isNotBlank() } ?: (e::class.simpleName ?: "Failed to create Watch Party")
                    resetState(err = msg)
                    controller.playback.embedded.showNotice("Watch Party error: $msg")
                }
            }
        }
    }

    fun joinRoom(rawCode: String) {
        if (busy || active) return
        val cleanCode = normalizeRoomCode(rawCode)
        if (cleanCode.length != 6) {
            error = I18n.current.watchPartyCodeInvalid
            return
        }
        error = null
        statusNote = I18n.current.watchPartyConnecting
        joinStreamError = null
        busy = true

        controller.scope.launch(Dispatchers.IO) {
            try {
                val base = normalizeServerUrl(controller.settings.watchPartyServerUrl)
                val req = HttpRequest.newBuilder(URI.create("$base/rooms/$cleanCode"))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build()
                val res = http.send(req, HttpResponse.BodyHandlers.ofString())
                if (res.statusCode() == 404) throw IllegalStateException("Room not found or already ended.")
                if (res.statusCode() !in 200..299) throw IllegalStateException("Server returned HTTP ${res.statusCode()}")

                val dto = JsonStore.mapper.readValue(res.body(), RoomInfoDto::class.java)
                if (!dto.exists) throw IllegalStateException("Room not found or already ended.")
                if (dto.memberCount >= dto.maxMembers) throw IllegalStateException("Watch Party is full (max ${dto.maxMembers}).")
                val roomMedia = dto.media ?: throw IllegalStateException("Host has no active movie metadata.")

                val hasProvider = controller.provider(roomMedia.provider) != null
                if (!hasProvider) {
                    val repoUrl = roomMedia.repoUrl?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Plugin \"${roomMedia.pluginInternalName}\" is missing and has no repository URL.")
                    val knownRepo = controller.settings.repositories.any { PluginSources.sameSource(it, repoUrl) }
                    if (!knownRepo) {
                        withContext(Dispatchers.Main) {
                            busy = false
                            statusNote = null
                            pendingPluginInstall = PendingPluginInstall(cleanCode, roomMedia.pluginInternalName, repoUrl, roomMedia)
                        }
                        return@launch
                    }
                    installHostPlugin(roomMedia.pluginInternalName, repoUrl)
                }

                completeParticipantJoin(base, cleanCode, roomMedia, dto.sync ?: WatchPartySync())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SeyirLog.w(TAG, "Watch Party join failed", e)
                withContext(Dispatchers.Main) {
                    busy = false
                    statusNote = null
                    error = e.message ?: "Failed to join Watch Party"
                }
            }
        }
    }

    fun confirmPendingPluginInstall() {
        val pending = pendingPluginInstall ?: return
        pendingPluginInstall = null
        busy = true
        error = null
        statusNote = "Installing ${pending.pluginName}…"

        controller.scope.launch(Dispatchers.IO) {
            try {
                installHostPlugin(pending.pluginName, pending.repoUrl)
                val base = normalizeServerUrl(controller.settings.watchPartyServerUrl)
                val req = HttpRequest.newBuilder(URI.create("$base/rooms/${pending.code}"))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build()
                val res = http.send(req, HttpResponse.BodyHandlers.ofString())
                val dto = JsonStore.mapper.readValue(res.body(), RoomInfoDto::class.java)
                if (!dto.exists) throw IllegalStateException("Room has ended.")
                completeParticipantJoin(base, pending.code, dto.media ?: pending.media, dto.sync ?: WatchPartySync())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SeyirLog.w(TAG, "Watch Party plugin install/join failed", e)
                withContext(Dispatchers.Main) {
                    busy = false
                    statusNote = null
                    error = e.message ?: "Plugin installation failed"
                }
            }
        }
    }

    fun dismissPendingPluginInstall() {
        pendingPluginInstall = null
    }

    private suspend fun installHostPlugin(internalName: String, repoUrl: String) {
        val repo = controller.plugins.fetchRepository(repoUrl)
        val entry = repo.plugins.firstOrNull { it.internalName == internalName }
            ?: repo.plugins.firstOrNull { (it.name ?: it.internalName).equals(internalName, ignoreCase = true) }
            ?: throw IllegalStateException("Plugin \"$internalName\" not found in $repoUrl")
        controller.plugins.install(entry, repo.url)
        controller.updateSettings { it.copy(repositories = (it.repositories + repo.url).distinct()) }
        controller.pluginActions.reloadProviders()
    }

    private suspend fun completeParticipantJoin(base: String, cleanCode: String, roomMedia: WatchPartyMedia, sync: WatchPartySync) {
        openSocket(base, cleanCode, token = "")
        withContext(Dispatchers.Main) {
            hostToken = null
            code = formatRoomCode(cleanCode)
            role = WatchPartyRole.Participant
            media = roomMedia
            latestSync = sync
            latestSyncAtMs = System.currentTimeMillis()
            messages.clear()
            reactions.clear()
            unreadChat = false
            followHostTracks = true
            active = true
            busy = false
            statusNote = null
            loadedMediaKey = null
        }
        startParticipantMedia(roomMedia, sync)
        startParticipantSyncLoop()
    }

    fun retryParticipantStream() {
        val roomMedia = media ?: return
        val sync = latestSync ?: WatchPartySync()
        joinStreamError = null
        startParticipantMedia(roomMedia, sync)
    }

    private fun startParticipantMedia(roomMedia: WatchPartyMedia, sync: WatchPartySync) {
        playJob?.cancel()
        loadedMediaKey = roomMedia.key()
        playJob = controller.scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { joinStreamError = null }
            val api = controller.provider(roomMedia.provider) ?: run {
                withContext(Dispatchers.Main) { joinStreamError = I18n.current.providerNotInstalled }
                return@launch
            }
            try {
                val response = kotlinx.coroutines.withTimeout(30_000L) { api.load(roomMedia.loadUrl) }
                    ?: throw IllegalStateException(I18n.current.providerEmptyResponse)
                val labels = UiEpisodeLabels(I18n.current)
                val items = response.playables(labels)
                val target = pickPlayable(items, roomMedia)
                    ?: throw IllegalStateException(I18n.current.noPlayableItems)
                val playCtx = PlayContext(
                    provider = roomMedia.provider,
                    loadUrl = roomMedia.loadUrl,
                    showName = response.name,
                    posterUrl = response.posterUrl ?: roomMedia.posterUrl,
                    item = target,
                    siblings = items,
                )
                val activeSync = latestSync ?: sync
                val startAt = activeSync.positionSec
                controller.playback.playFromParty(
                    playCtx,
                    startAt,
                    hostSubtitleLang = if (followHostTracks) activeSync.subtitleLang else null,
                    hostAudioLang = if (followHostTracks) activeSync.audioLang else null,
                ).onFailure { err ->
                    withContext(Dispatchers.Main) { joinStreamError = err.message ?: "Stream unavailable" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SeyirLog.w(TAG, "Watch Party participant load failed", e)
                withContext(Dispatchers.Main) {
                    joinStreamError = userMessage(e, I18n.current)
                }
            }
        }
    }

    private fun openSocket(baseHttp: String, cleanCode: String, token: String) {
        ws?.abort()
        val encodedName = URLEncoder.encode(effectiveNickname(), Charsets.UTF_8)
        val encodedToken = URLEncoder.encode(token, Charsets.UTF_8)
        val wsUrl = toWebSocketUrl(baseHttp) + "/rooms/$cleanCode/ws?name=$encodedName&token=$encodedToken"

        val listener = object : WebSocket.Listener {
            private val buffer = StringBuilder()

            override fun onOpen(webSocket: WebSocket) {
                ws = webSocket
                webSocket.request(1)
            }

            override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                buffer.append(data)
                if (last) {
                    val raw = buffer.toString()
                    buffer.setLength(0)
                    handleSocketMessage(raw)
                }
                webSocket.request(1)
                return null
            }

            override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
                if (ws === webSocket) handleSocketClosed(statusCode, reason)
                return null
            }

            override fun onError(webSocket: WebSocket, error: Throwable) {
                SeyirLog.w(TAG, "Watch Party WebSocket error", error)
            }
        }

        ws = http.newWebSocketBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .buildAsync(URI.create(wsUrl), listener)
            .join()
    }

    private fun handleSocketMessage(raw: String) {
        val node = runCatching { JsonStore.mapper.readTree(raw) }.getOrNull() ?: return
        val type = node.path("type").asText("")
        controller.scope.launch(Dispatchers.Main) {
            when (type) {
                "welcome", "room_state" -> {
                    val dto = runCatching { JsonStore.mapper.treeToValue(node, RoomInfoDto::class.java) }.getOrNull() ?: return@launch
                    val previous = members
                    members = dto.members
                    if (type == "room_state" && previous.isNotEmpty()) {
                        val prevIds = previous.mapTo(mutableSetOf()) { it.id }
                        val nextIds = dto.members.mapTo(mutableSetOf()) { it.id }
                        dto.members.firstOrNull { it.id !in prevIds }?.let { joined ->
                            controller.playback.embedded.showNotice(I18n.current.watchPartyMemberJoined(joined.name, dto.members.size, dto.maxMembers))
                        } ?: previous.firstOrNull { it.id !in nextIds }?.let { left ->
                            controller.playback.embedded.showNotice(I18n.current.watchPartyMemberLeft(left.name, dto.members.size, dto.maxMembers))
                        }
                    }
                    if (dto.media != null) media = dto.media
                    if (dto.sync != null) {
                        latestSync = dto.sync
                        latestSyncAtMs = System.currentTimeMillis()
                    }
                }
                "sync_state" -> {
                    if (role != WatchPartyRole.Participant) return@launch
                    val newMedia = node.get("media")?.takeIf { !it.isNull }
                        ?.let { runCatching { JsonStore.mapper.treeToValue(it, WatchPartyMedia::class.java) }.getOrNull() }
                    val newSync = node.get("sync")?.takeIf { !it.isNull }
                        ?.let { runCatching { JsonStore.mapper.treeToValue(it, WatchPartySync::class.java) }.getOrNull() }
                    if (newSync != null) {
                        latestSync = newSync
                        latestSyncAtMs = System.currentTimeMillis()
                    }
                    if (newMedia != null) {
                        media = newMedia
                        if (newMedia.key() != loadedMediaKey && newSync != null) {
                            startParticipantMedia(newMedia, newSync)
                        }
                    }
                    newSync?.let { applyParticipantSync(it) }
                }
                "chat" -> {
                    val msg = WatchPartyChatMessage(
                        id = node.path("id").asText(System.nanoTime().toString()),
                        senderName = node.path("senderName").asText("Guest"),
                        role = node.path("role").asText("participant"),
                        text = node.path("text").asText(""),
                        ts = node.path("ts").asLong(System.currentTimeMillis()),
                    )
                    if (msg.text.isNotBlank()) {
                        messages += msg
                        if (messages.size > 120) messages.removeAt(0)
                        if (!chatOpen) {
                            unreadChat = true
                            chatPeek = msg
                        }
                    }
                }
                "reaction" -> {
                    val react = WatchPartyReaction(
                        id = node.path("id").asText(System.nanoTime().toString()),
                        senderName = node.path("senderName").asText("Guest"),
                        emoji = node.path("emoji").asText(""),
                        ts = node.path("ts").asLong(System.currentTimeMillis()),
                    )
                    if (react.emoji.isNotBlank()) {
                        reactions += react
                        if (reactions.size > 12) reactions.removeAt(0)
                    }
                }
                "party_ended" -> {
                    resetState(notice = I18n.current.watchPartyHostEnded)
                }
                "error" -> {
                    val msg = node.path("message").asText("Watch Party error")
                    error = msg
                    if (node.path("code").asText("") in setOf("room_full", "party_ended")) {
                        resetState(err = msg)
                    }
                }
            }
        }
    }

    private fun handleSocketClosed(statusCode: Int, reason: String) {
        if (!active) return
        if (role == WatchPartyRole.Host && reason != "party_ended" && statusCode != 4000 && statusCode != 4004) {
            // Host keeps the party alive; reconnect silently when network blips or switching servers
            val currentCode = code?.let(::normalizeRoomCode) ?: return
            val token = hostToken ?: return
            val base = normalizeServerUrl(controller.settings.watchPartyServerUrl)
            controller.scope.launch(Dispatchers.IO) {
                delay(1500)
                if (active && role == WatchPartyRole.Host) {
                    runCatching { openSocket(base, currentCode, token) }
                }
            }
        } else if (reason == "party_ended" || statusCode == 4004) {
            controller.scope.launch(Dispatchers.Main) {
                resetState(notice = I18n.current.watchPartyHostEnded)
            }
        }
    }

    private fun startHostSyncLoop() {
        syncJob?.cancel()
        syncJob = controller.scope.launch(Dispatchers.IO) {
            var lastMediaKey: String? = null
            var lastPaused: Boolean? = null
            var lastSpeed: Double? = null
            var lastSub: String? = null
            var lastAudio: String? = null
            var lastSentPos = 0.0
            var lastSentAt = 0L

            while (isActive && active && role == WatchPartyRole.Host) {
                delay(650)
                val ctx = controller.playback.activeContext ?: continue
                val (internalName, repoUrl) = controller.plugins.originOf(ctx.provider) ?: (ctx.provider to null)
                val currentMedia = ctx.toPartyMedia(internalName, repoUrl)
                val state = controller.playback.embedded.controls?.state?.value
                val pos = state?.position ?: lastSentPos
                val paused = state?.paused ?: false
                val speed = state?.speed ?: 1.0
                val sub = subtitleKeyOf(state)
                val audio = audioKeyOf(state)
                val now = System.currentTimeMillis()
                val elapsed = if (lastPaused == true) 0.0 else ((now - lastSentAt) / 1000.0) * (lastSpeed ?: 1.0)
                val expectedPos = lastSentPos + elapsed
                val mediaChanged = currentMedia.key() != lastMediaKey
                val stateChanged = mediaChanged || paused != lastPaused ||
                    (lastSpeed?.let { abs(speed - it) > 0.01 } == true) ||
                    sub != lastSub || audio != lastAudio
                val jumped = state?.loaded == true && abs(pos - expectedPos) > 1.6
                // Sparse steady-playback heartbeat keeps Cloudflare Free Tier capacity ~1.5k+ parties/day
                val heartbeat = now - lastSentAt >= 15_000L

                if (stateChanged || jumped || heartbeat) {
                    val payload = buildMap<String, Any?> {
                        put("type", "sync_state")
                        if (mediaChanged) put("media", currentMedia)
                        put("positionSec", pos)
                        put("paused", paused)
                        put("speed", speed)
                        put("subtitleLang", sub)
                        put("audioLang", audio)
                    }
                    sendJson(payload)
                    lastMediaKey = currentMedia.key()
                    lastPaused = paused
                    lastSpeed = speed
                    lastSub = sub
                    lastAudio = audio
                    lastSentPos = pos
                    lastSentAt = now
                }
            }
        }
    }

    private fun startParticipantSyncLoop() {
        syncJob?.cancel()
        syncJob = controller.scope.launch(Dispatchers.IO) {
            while (isActive && active && role == WatchPartyRole.Participant) {
                delay(750)
                latestSync?.let { sync ->
                    withContext(Dispatchers.Main) { applyParticipantSync(sync) }
                }
            }
        }
    }

    private fun applyParticipantSync(sync: WatchPartySync) {
        if (role != WatchPartyRole.Participant) return
        val controls = controller.playback.embedded.controls ?: return
        val state = controls.state.value
        if (!state.loaded) return

        if (state.paused != sync.paused) controls.send(ControlCommand.SetPaused(sync.paused))
        if (abs(state.speed - sync.speed) > 0.01) controls.setSpeed(sync.speed)

        val now = System.currentTimeMillis()
        val elapsedSec = if (sync.paused || latestSyncAtMs == 0L) 0.0 else ((now - latestSyncAtMs).coerceAtLeast(0L) / 1000.0) * sync.speed
        val expectedHostPos = sync.positionSec + elapsedSec
        decideDriftSeek(state.position, expectedHostPos, sync.paused, now, lastParticipantSeekAtMs)?.let { target ->
            lastParticipantSeekAtMs = now
            controls.seekTo(target)
        }

        if (followHostTracks) {
            sync.audioLang?.takeIf { it.isNotBlank() }?.let { desiredAudio ->
                val targetAudio = findMatchingTrack(state.audioTracks, desiredAudio)
                if (targetAudio != null && !targetAudio.selected) {
                    controls.selectAudio(targetAudio.id)
                }
            }

            val desiredSub = sync.subtitleLang
            if (desiredSub != null) {
                val selectedSub = state.subtitleTracks.firstOrNull { it.selected }
                if (desiredSub.isEmpty()) {
                    if (selectedSub != null) controls.selectSubtitle(null)
                } else {
                    val match = findMatchingTrack(state.subtitleTracks, desiredSub)
                    if (match != null && !match.selected) controls.selectSubtitle(match.id)
                }
            }
        }
    }

    fun toggleFollowHostTracks(follow: Boolean) {
        followHostTracks = follow
        if (follow) latestSync?.let(::applyParticipantSync)
    }

    fun onParticipantManualTrackPick() {
        if (isParticipantLocked) followHostTracks = false
    }

    fun sendChat(rawText: String) {
        val clean = rawText.trim().take(300)
        if (!active || clean.isEmpty()) return
        sendJson(mapOf("type" to "chat", "text" to clean))
    }

    fun sendReaction(emoji: String) {
        val clean = emoji.trim().take(16)
        if (!active || clean.isEmpty()) return
        sendJson(mapOf("type" to "reaction", "emoji" to clean))
    }

    fun leaveParty() {
        if (!active || role != WatchPartyRole.Participant) return
        sendJson(mapOf("type" to "leave_party"))
        resetState()
    }

    fun endParty() {
        if (!active || role != WatchPartyRole.Host) return
        sendJson(mapOf("type" to "end_party"))
        resetState()
    }

    fun close() {
        if (role == WatchPartyRole.Host) endParty()
        else if (role == WatchPartyRole.Participant) leaveParty()
        else resetState()
    }

    private fun sendJson(obj: Any) {
        val socket = ws ?: return
        runCatching { socket.sendText(JsonStore.mapper.writeValueAsString(obj), true) }
    }

    private fun resetState(notice: String? = null, err: String? = null) {
        syncJob?.cancel()
        syncJob = null
        playJob?.cancel()
        playJob = null
        runCatching { ws?.sendClose(WebSocket.NORMAL_CLOSURE, "bye") }
        ws = null
        hostToken = null
        active = false
        busy = false
        code = null
        role = null
        members = emptyList()
        media = null
        latestSync = null
        loadedMediaKey = null
        chatOpen = false
        unreadChat = false
        chatPeek = null
        followHostTracks = true
        joinStreamError = null
        statusNote = notice
        if (err != null) error = err
        if (notice != null) controller.playback.embedded.showNotice(notice)
    }

    private fun PlayContext.toPartyMedia(pluginInternalName: String, repoUrl: String?): WatchPartyMedia = WatchPartyMedia(
        pluginInternalName = pluginInternalName,
        provider = provider,
        repoUrl = repoUrl,
        loadUrl = loadUrl,
        showName = showName,
        posterUrl = posterUrl,
        episodeUrl = item.data,
        episodeTitle = item.title,
        season = item.season,
        episode = item.episode,
    )

    private fun subtitleKeyOf(state: PlayerState?): String? {
        if (state == null || state.subtitleTracks.isEmpty()) return null
        val selected = state.subtitleTracks.firstOrNull { it.selected } ?: return ""
        return selected.lang?.takeIf { it.isNotBlank() } ?: selected.title.orEmpty()
    }

    private fun audioKeyOf(state: PlayerState?): String? {
        if (state == null || state.audioTracks.isEmpty()) return null
        val selected = state.audioTracks.firstOrNull { it.selected } ?: return null
        return selected.lang?.takeIf { it.isNotBlank() } ?: selected.title?.takeIf { it.isNotBlank() }
    }

    private companion object {
        const val TAG = "WatchParty"
    }
}

internal fun normalizeRoomCode(raw: String): String =
    raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

internal fun formatRoomCode(raw: String): String {
    val clean = normalizeRoomCode(raw)
    return if (clean.length == 6) "${clean.take(3)}-${clean.drop(3)}" else clean
}

internal fun normalizeServerUrl(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    val base = trimmed.ifBlank { "https://devuz-watch-party.devuz-watch-party.workers.dev" }
    return if (base.startsWith("http://") || base.startsWith("https://")) base else "https://$base"
}

internal fun toWebSocketUrl(httpUrl: String): String = when {
    httpUrl.startsWith("https://") -> "wss://" + httpUrl.removePrefix("https://")
    httpUrl.startsWith("http://") -> "ws://" + httpUrl.removePrefix("http://")
    else -> "ws://$httpUrl"
}

internal fun pickPlayable(items: List<Playable>, media: WatchPartyMedia): Playable? =
    items.firstOrNull { it.data == media.episodeUrl }
        ?: media.season?.let { s -> items.firstOrNull { it.season == s && it.episode == media.episode } }
        ?: items.firstOrNull()

internal fun decideDriftSeek(
    localPos: Double?,
    hostPos: Double,
    hostPaused: Boolean,
    nowMs: Long,
    lastSeekAtMs: Long,
): Double? {
    val pos = localPos ?: return null
    if (nowMs - lastSeekAtMs < 2500L) return null
    val tolerance = if (hostPaused) 0.6 else 2.2
    return hostPos.takeIf { abs(pos - hostPos) > tolerance }
}

internal fun findMatchingTrack(tracks: List<MediaTrack>, desired: String): MediaTrack? {
    val clean = desired.trim()
    if (clean.isEmpty()) return null
    val norm = SubtitlePlanner.normalizeLang(clean)
    return tracks.firstOrNull { t ->
        (norm != null && (SubtitlePlanner.normalizeLang(t.lang) == norm || SubtitlePlanner.normalizeLang(t.title) == norm)) ||
            t.lang.equals(clean, ignoreCase = true) ||
            t.title.equals(clean, ignoreCase = true)
    }
}
