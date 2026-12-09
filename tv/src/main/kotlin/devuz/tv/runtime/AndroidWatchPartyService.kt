package devuz.tv.runtime

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import seyir.core.Playable
import seyir.shared.WatchPartyChatMessage
import seyir.shared.WatchPartyMedia
import seyir.shared.WatchPartyMember
import seyir.shared.WatchPartyProtocol
import seyir.shared.WatchPartyReaction
import seyir.shared.WatchPartyRole
import seyir.shared.WatchPartyRoomInfo
import seyir.shared.WatchPartySync
import java.net.URLEncoder
import kotlin.math.abs

data class AndroidPendingPluginInstall(
    val code: String,
    val pluginName: String,
    val repoUrl: String,
    val media: WatchPartyMedia,
)

data class PlayerSyncSnapshot(
    val loaded: Boolean,
    val positionSec: Double,
    val paused: Boolean,
    val speed: Double,
    val media: WatchPartyMedia,
)

interface WatchPartyHostCallbacks {
    fun nickname(): String
    fun serverUrl(): String
    fun knownRepositories(): List<String>
    fun hasProvider(providerName: String): Boolean
    suspend fun installPluginFromRepo(internalName: String, repoUrl: String)
    suspend fun openRoomMedia(media: WatchPartyMedia, startSec: Double)
    fun currentSnapshot(): PlayerSyncSnapshot?
    fun applyParticipantState(paused: Boolean, speed: Double, seekToSec: Double?)
}

class AndroidWatchPartyService(
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
    private val host: WatchPartyHostCallbacks,
) {
    private val mapper = jacksonObjectMapper()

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
    var chatOpen by mutableStateOf(false)
    var unreadChat by mutableStateOf(false)
    var chatPeek by mutableStateOf<WatchPartyChatMessage?>(null)
    var pendingPluginInstall by mutableStateOf<AndroidPendingPluginInstall?>(null)
        private set

    val messages = mutableStateListOf<WatchPartyChatMessage>()
    val reactions = mutableStateListOf<WatchPartyReaction>()

    val isHost: Boolean get() = active && role == WatchPartyRole.Host
    val isParticipant: Boolean get() = active && role == WatchPartyRole.Participant

    @Volatile
    private var ws: WebSocket? = null
    private var hostToken: String? = null
    private var syncJob: Job? = null
    private var loadJob: Job? = null
    private var latestSync: WatchPartySync? = null
    private var latestSyncAtMs: Long = 0L
    private var loadedMediaKey: String? = null
    private var lastParticipantSeekAtMs = 0L

    fun createRoom() {
        if (busy || active) return
        val snap = host.currentSnapshot() ?: run {
            error = "Start playing a movie or episode first."
            return
        }
        val initialSync = WatchPartySync(
            positionSec = snap.positionSec,
            paused = snap.paused,
            speed = snap.speed,
        )
        error = null
        statusNote = "Creating Watch Party..."
        joinStreamError = null
        busy = true

        scope.launch(Dispatchers.IO) {
            try {
                val base = WatchPartyProtocol.normalizeServerUrl(host.serverUrl())
                val body = mapper.writeValueAsString(mapOf("media" to snap.media, "sync" to initialSync))
                val req = Request.Builder()
                    .url("$base/rooms")
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                val dto = client.newCall(req).execute().use { res ->
                    check(res.isSuccessful) { "Server returned HTTP ${res.code}" }
                    mapper.readValue(res.body.string(), WatchPartyRoomInfo::class.java)
                }
                val createdCode = dto.code ?: error("Missing room code")
                val token = dto.hostToken ?: error("Missing host token")

                openSocket(base, createdCode, token)
                withContext(Dispatchers.Main) {
                    hostToken = token
                    code = dto.formattedCode ?: WatchPartyProtocol.formatRoomCode(createdCode)
                    role = WatchPartyRole.Host
                    media = snap.media
                    latestSync = initialSync
                    latestSyncAtMs = System.currentTimeMillis()
                    members = dto.members
                    messages.clear()
                    reactions.clear()
                    unreadChat = false
                    active = true
                    busy = false
                    statusNote = "Room $code ready"
                }
                startHostSyncLoop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "createRoom failed", e)
                withContext(Dispatchers.Main) {
                    resetState(err = e.message ?: "Failed to create Watch Party")
                }
            }
        }
    }

    fun joinRoom(rawCode: String) {
        if (busy || active) return
        val cleanCode = WatchPartyProtocol.normalizeRoomCode(rawCode)
        if (cleanCode.length != 6) {
            error = "Enter a valid 6-character room code."
            return
        }
        error = null
        statusNote = "Connecting..."
        joinStreamError = null
        busy = true

        scope.launch(Dispatchers.IO) {
            try {
                val base = WatchPartyProtocol.normalizeServerUrl(host.serverUrl())
                val dto = fetchRoom(base, cleanCode)
                if (!dto.exists) error("Room not found or already ended.")
                if (dto.memberCount >= dto.maxMembers) error("Watch Party is full (max ${dto.maxMembers}).")
                val roomMedia = dto.media ?: error("Host has no active video yet.")

                if (!host.hasProvider(roomMedia.provider)) {
                    val repoUrl = roomMedia.repoUrl?.takeIf { it.isNotBlank() }
                        ?: error("Plugin \"${roomMedia.pluginInternalName}\" is missing and has no repo URL.")
                    val knownRepo = host.knownRepositories().any { WatchPartyProtocol.sameRepoUrl(it, repoUrl) }
                    if (!knownRepo) {
                        withContext(Dispatchers.Main) {
                            busy = false
                            statusNote = null
                            pendingPluginInstall = AndroidPendingPluginInstall(cleanCode, roomMedia.pluginInternalName, repoUrl, roomMedia)
                        }
                        return@launch
                    }
                    withContext(Dispatchers.Main) { statusNote = "Installing ${roomMedia.pluginInternalName}..." }
                    host.installPluginFromRepo(roomMedia.pluginInternalName, repoUrl)
                }

                completeParticipantJoin(base, cleanCode, roomMedia, dto.sync ?: WatchPartySync())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "joinRoom failed", e)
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
        statusNote = "Installing ${pending.pluginName}..."

        scope.launch(Dispatchers.IO) {
            try {
                host.installPluginFromRepo(pending.pluginName, pending.repoUrl)
                val base = WatchPartyProtocol.normalizeServerUrl(host.serverUrl())
                val dto = fetchRoom(base, pending.code)
                if (!dto.exists) error("Room has ended.")
                completeParticipantJoin(base, pending.code, dto.media ?: pending.media, dto.sync ?: WatchPartySync())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "confirmPendingPluginInstall failed", e)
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

    fun retryParticipantStream() {
        val roomMedia = media ?: return
        val sync = latestSync ?: WatchPartySync()
        joinStreamError = null
        startParticipantMedia(roomMedia, sync)
    }

    private suspend fun fetchRoom(base: String, cleanCode: String): WatchPartyRoomInfo {
        val req = Request.Builder().url("$base/rooms/$cleanCode").get().build()
        return client.newCall(req).execute().use { res ->
            if (res.code == 404) error("Room not found or already ended.")
            check(res.isSuccessful) { "Server returned HTTP ${res.code}" }
            mapper.readValue(res.body.string(), WatchPartyRoomInfo::class.java)
        }
    }

    private suspend fun completeParticipantJoin(base: String, cleanCode: String, roomMedia: WatchPartyMedia, sync: WatchPartySync) {
        openSocket(base, cleanCode, token = "")
        withContext(Dispatchers.Main) {
            hostToken = null
            code = WatchPartyProtocol.formatRoomCode(cleanCode)
            role = WatchPartyRole.Participant
            media = roomMedia
            latestSync = sync
            latestSyncAtMs = System.currentTimeMillis()
            messages.clear()
            reactions.clear()
            unreadChat = false
            active = true
            busy = false
            statusNote = null
            loadedMediaKey = null
        }
        startParticipantMedia(roomMedia, sync)
        startParticipantSyncLoop()
    }

    private fun startParticipantMedia(roomMedia: WatchPartyMedia, sync: WatchPartySync) {
        loadJob?.cancel()
        loadedMediaKey = roomMedia.key()
        loadJob = scope.launch {
            joinStreamError = null
            runCatching {
                val activeSync = latestSync ?: sync
                val elapsed = if (activeSync.paused || latestSyncAtMs == 0L) 0.0
                else ((System.currentTimeMillis() - latestSyncAtMs).coerceAtLeast(0L) / 1000.0) * activeSync.speed
                host.openRoomMedia(roomMedia, (activeSync.positionSec + elapsed).coerceAtLeast(0.0))
            }.onFailure { err ->
                if (err is CancellationException) throw err
                joinStreamError = err.message ?: "Stream unavailable"
            }
        }
    }

    private fun openSocket(baseHttp: String, cleanCode: String, token: String) {
        ws?.cancel()
        val encodedName = URLEncoder.encode(effectiveNickname(), Charsets.UTF_8.name())
        val encodedToken = URLEncoder.encode(token, Charsets.UTF_8.name())
        val wsUrl = WatchPartyProtocol.toWebSocketUrl(baseHttp) + "/rooms/$cleanCode/ws?name=$encodedName&token=$encodedToken"
        val req = Request.Builder().url(wsUrl).build()

        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                handleSocketMessage(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (ws === webSocket) handleSocketClosed(code, reason)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "WebSocket failure: ${t.message}")
                if (ws === webSocket) handleSocketClosed(1006, t.message.orEmpty())
            }
        })
    }

    private fun handleSocketMessage(raw: String) {
        val node = runCatching { mapper.readTree(raw) }.getOrNull() ?: return
        val type = node.path("type").asText("")
        scope.launch(Dispatchers.Main) {
            when (type) {
                "welcome", "room_state" -> {
                    val dto = runCatching { mapper.treeToValue(node, WatchPartyRoomInfo::class.java) }.getOrNull() ?: return@launch
                    val previous = members
                    members = dto.members
                    if (type == "room_state" && previous.isNotEmpty()) {
                        val prevIds = previous.mapTo(mutableSetOf()) { it.id }
                        val nextIds = dto.members.mapTo(mutableSetOf()) { it.id }
                        dto.members.firstOrNull { it.id !in prevIds }?.let { joined ->
                            statusNote = "${joined.name} joined (${dto.members.size}/${dto.maxMembers})"
                        } ?: previous.firstOrNull { it.id !in nextIds }?.let { left ->
                            statusNote = "${left.name} left (${dto.members.size}/${dto.maxMembers})"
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
                        ?.let { runCatching { mapper.treeToValue(it, WatchPartyMedia::class.java) }.getOrNull() }
                    val newSync = node.get("sync")?.takeIf { !it.isNull }
                        ?.let { runCatching { mapper.treeToValue(it, WatchPartySync::class.java) }.getOrNull() }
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
                "party_ended" -> resetState(notice = "Host ended the Watch Party.")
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
            val currentCode = code?.let(WatchPartyProtocol::normalizeRoomCode) ?: return
            val token = hostToken ?: return
            val base = WatchPartyProtocol.normalizeServerUrl(host.serverUrl())
            scope.launch(Dispatchers.IO) {
                delay(1500)
                if (active && role == WatchPartyRole.Host) {
                    runCatching { openSocket(base, currentCode, token) }
                }
            }
        } else if (reason == "party_ended" || statusCode == 4004) {
            scope.launch(Dispatchers.Main) { resetState(notice = "Host ended the Watch Party.") }
        }
    }

    private fun startHostSyncLoop() {
        syncJob?.cancel()
        syncJob = scope.launch {
            var lastMediaKey: String? = null
            var lastPaused: Boolean? = null
            var lastSpeed: Double? = null
            var lastSentPos = 0.0
            var lastSentAt = 0L

            while (isActive && active && role == WatchPartyRole.Host) {
                delay(650)
                val snap = host.currentSnapshot() ?: continue
                val now = System.currentTimeMillis()
                val elapsed = if (lastPaused == true) 0.0 else ((now - lastSentAt) / 1000.0) * (lastSpeed ?: 1.0)
                val expectedPos = lastSentPos + elapsed
                val mediaChanged = snap.media.key() != lastMediaKey
                val stateChanged = mediaChanged || snap.paused != lastPaused ||
                    (lastSpeed?.let { abs(snap.speed - it) > 0.01 } == true)
                val jumped = snap.loaded && abs(snap.positionSec - expectedPos) > 1.6
                val heartbeat = now - lastSentAt >= 15_000L

                if (stateChanged || jumped || heartbeat) {
                    val payload = buildMap<String, Any?> {
                        put("type", "sync_state")
                        if (mediaChanged) put("media", snap.media)
                        put("positionSec", snap.positionSec)
                        put("paused", snap.paused)
                        put("speed", snap.speed)
                    }
                    sendJson(payload)
                    lastMediaKey = snap.media.key()
                    lastPaused = snap.paused
                    lastSpeed = snap.speed
                    lastSentPos = snap.positionSec
                    lastSentAt = now
                }
            }
        }
    }

    private fun startParticipantSyncLoop() {
        syncJob?.cancel()
        syncJob = scope.launch {
            while (isActive && active && role == WatchPartyRole.Participant) {
                delay(750)
                latestSync?.let(::applyParticipantSync)
            }
        }
    }

    private fun applyParticipantSync(sync: WatchPartySync) {
        if (role != WatchPartyRole.Participant) return
        val snap = host.currentSnapshot() ?: return
        if (!snap.loaded) return
        val now = System.currentTimeMillis()
        val elapsedSec = if (sync.paused || latestSyncAtMs == 0L) 0.0
        else ((now - latestSyncAtMs).coerceAtLeast(0L) / 1000.0) * sync.speed
        val expectedHostPos = sync.positionSec + elapsedSec
        val seekTarget = WatchPartyProtocol.decideDriftSeek(snap.positionSec, expectedHostPos, sync.paused, now, lastParticipantSeekAtMs)
        if (seekTarget != null) lastParticipantSeekAtMs = now
        host.applyParticipantState(paused = sync.paused, speed = sync.speed, seekToSec = seekTarget)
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

    fun openChatDrawer() {
        chatOpen = true
        unreadChat = false
        chatPeek = null
    }

    fun closeChatDrawer() {
        chatOpen = false
    }

    private fun effectiveNickname(): String = host.nickname().trim().ifBlank { "Android Guest" }

    private fun sendJson(obj: Any) {
        val socket = ws ?: return
        runCatching { socket.send(mapper.writeValueAsString(obj)) }
    }

    private fun resetState(notice: String? = null, err: String? = null) {
        syncJob?.cancel()
        syncJob = null
        loadJob?.cancel()
        loadJob = null
        runCatching { ws?.close(1000, "bye") }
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
        joinStreamError = null
        statusNote = notice
        if (err != null) error = err
    }

    companion object {
        private const val TAG = "AndroidWatchParty"
    }
}
