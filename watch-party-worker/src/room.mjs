export const MAX_MEMBERS = 4;
const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

export function normalizeCode(raw) {
  return String(raw || "").toUpperCase().replace(/[^A-Z0-9]/g, "");
}

export function formatCode(code) {
  const clean = normalizeCode(code);
  return clean.length === 6 ? `${clean.slice(0, 3)}-${clean.slice(3)}` : clean;
}

export function generateCode(randomBytes) {
  let out = "";
  for (let i = 0; i < 6; i++) out += CODE_ALPHABET[randomBytes[i] % CODE_ALPHABET.length];
  return out;
}

export function randomToken() {
  return crypto.randomUUID().replace(/-/g, "");
}

/**
 * Shared Watch Party room state machine used by both Cloudflare Durable Objects
 * and the zero-dependency local Node server.
 */
export class RoomCore {
  constructor(initialState = null) {
    this.state = initialState;
    /** @type {Map<string, { send: (json: string) => void, close: (code: number, reason: string) => void }>} */
    this.sockets = new Map();
    /** @type {Map<string, { id: string, name: string, role: "host" | "participant" }>} */
    this.members = new Map();
  }

  init({ code, hostToken, media, sync }) {
    this.state = {
      code: normalizeCode(code),
      active: true,
      hostToken,
      media: media || null,
      sync: {
        positionSec: Number(sync?.positionSec || 0),
        paused: Boolean(sync?.paused),
        speed: Number(sync?.speed || 1),
        subtitleLang: sync?.subtitleLang ?? null,
        audioLang: sync?.audioLang ?? null,
        updatedAtMs: Date.now(),
      },
      revision: 1,
      createdAtMs: Date.now(),
    };
    return this.publicInfo();
  }

  publicInfo() {
    if (!this.state || !this.state.active) return { exists: false };
    return {
      exists: true,
      code: this.state.code,
      formattedCode: formatCode(this.state.code),
      memberCount: this.members.size,
      maxMembers: MAX_MEMBERS,
      media: this.state.media,
      sync: this.liveSync(),
      members: Array.from(this.members.values()),
    };
  }

  liveSync() {
    if (!this.state) return null;
    const s = this.state.sync;
    const elapsedSec = s.paused ? 0 : Math.max(0, (Date.now() - s.updatedAtMs) / 1000) * (s.speed || 1);
    return {
      positionSec: Math.max(0, Number(s.positionSec || 0) + elapsedSec),
      paused: Boolean(s.paused),
      speed: Number(s.speed || 1),
      subtitleLang: s.subtitleLang ?? null,
      audioLang: s.audioLang ?? null,
      revision: this.state.revision,
    };
  }

  connect(socketId, transport, { name, token }) {
    this.sockets.set(socketId, transport);
    if (!this.state || !this.state.active) {
      transport.send(JSON.stringify({ type: "error", code: "party_ended", message: "Watch Party is not active." }));
      transport.close(4004, "party_ended");
      this.sockets.delete(socketId);
      return null;
    }

    const isHost = Boolean(token && token === this.state.hostToken);
    // Replace stale host socket cleanly if host reconnected after server switch / network hiccup
    if (isHost) {
      for (const [id, m] of this.members.entries()) {
        if (m.role === "host" && id !== socketId) {
          this.sockets.get(id)?.close(4001, "replaced");
          this.sockets.delete(id);
          this.members.delete(id);
        }
      }
    }

    if (!isHost && this.members.size >= MAX_MEMBERS) {
      transport.send(JSON.stringify({ type: "error", code: "room_full", message: "Watch Party is full (max 4)." }));
      transport.close(4003, "room_full");
      this.sockets.delete(socketId);
      return null;
    }

    const cleanName = String(name || "").trim().slice(0, 32) || (isHost ? "Host" : "Guest");
    const member = { id: socketId, name: cleanName, role: isHost ? "host" : "participant" };
    this.members.set(socketId, member);

    transport.send(JSON.stringify({
      type: "welcome",
      selfId: socketId,
      role: member.role,
      ...this.publicInfo(),
    }));
    this.broadcastRoomState(socketId);
    return member;
  }

  handleMessage(socketId, raw) {
    let msg;
    try {
      msg = typeof raw === "string" ? JSON.parse(raw) : null;
    } catch {
      return;
    }
    if (!msg || !this.state || !this.state.active) return;
    const sender = this.members.get(socketId);
    if (!sender) return;

    switch (msg.type) {
      case "ping":
        this.sockets.get(socketId)?.send(JSON.stringify({ type: "pong", ts: Date.now() }));
        break;

      case "sync_state": {
        if (sender.role !== "host") return;
        const mediaChanged = Boolean(msg.media && JSON.stringify(msg.media) !== JSON.stringify(this.state.media));
        if (msg.media) this.state.media = msg.media;
        this.state.sync = {
          positionSec: Number(msg.positionSec ?? this.state.sync.positionSec ?? 0),
          paused: Boolean(msg.paused ?? this.state.sync.paused),
          speed: Number(msg.speed ?? this.state.sync.speed ?? 1),
          subtitleLang: msg.subtitleLang !== undefined ? msg.subtitleLang : this.state.sync.subtitleLang,
          audioLang: msg.audioLang !== undefined ? msg.audioLang : this.state.sync.audioLang,
          updatedAtMs: Date.now(),
        };
        this.state.revision += 1;
        const payload = JSON.stringify({
          type: "sync_state",
          media: this.state.media,
          mediaChanged,
          sync: {
            positionSec: this.state.sync.positionSec,
            paused: this.state.sync.paused,
            speed: this.state.sync.speed,
            subtitleLang: this.state.sync.subtitleLang,
            audioLang: this.state.sync.audioLang,
            revision: this.state.revision,
          },
        });
        this.broadcastRaw(payload, socketId);
        if (mediaChanged) this.broadcastRoomState();
        break;
      }

      case "chat": {
        const text = String(msg.text || "").trim().slice(0, 300);
        if (!text) return;
        this.broadcast({
          type: "chat",
          id: crypto.randomUUID(),
          senderId: sender.id,
          senderName: sender.name,
          role: sender.role,
          text,
          ts: Date.now(),
        });
        break;
      }

      case "reaction": {
        const emoji = String(msg.emoji || "").trim().slice(0, 16);
        if (!emoji) return;
        this.broadcast({
          type: "reaction",
          id: crypto.randomUUID(),
          senderId: sender.id,
          senderName: sender.name,
          emoji,
          ts: Date.now(),
        });
        break;
      }

      case "leave_party": {
        if (sender.role === "host") return;
        const transport = this.sockets.get(socketId);
        this.disconnect(socketId);
        transport?.close(4000, "left_party");
        break;
      }

      case "end_party": {
        if (sender.role !== "host") return;
        this.state.active = false;
        const payload = JSON.stringify({ type: "party_ended", reason: "host_ended" });
        for (const [id, transport] of this.sockets.entries()) {
          transport.send(payload);
          transport.close(4000, "party_ended");
        }
        this.sockets.clear();
        this.members.clear();
        break;
      }
    }
  }

  disconnect(socketId) {
    this.sockets.delete(socketId);
    if (this.members.delete(socketId) && this.state?.active) {
      this.broadcastRoomState();
    }
  }

  broadcastRoomState(excludeId = null) {
    const info = this.publicInfo();
    if (!info.exists) return;
    this.broadcastRaw(JSON.stringify({ type: "room_state", ...info }), excludeId);
  }

  broadcast(obj, excludeId = null) {
    this.broadcastRaw(JSON.stringify(obj), excludeId);
  }

  broadcastRaw(raw, excludeId = null) {
    for (const [id, transport] of this.sockets.entries()) {
      if (id === excludeId) continue;
      try {
        transport.send(raw);
      } catch {
        this.sockets.delete(id);
        this.members.delete(id);
      }
    }
  }
}

const ACTIVE_ROOM_TTL_MS = 6 * 3600 * 1000;
const DAY_MS = 24 * 3600 * 1000;
// shortcut: single JSON stats document prunes idle >90d installs past 5000 entries; move to DO SQLite when >5k active installs
const MAX_INSTALL_ENTRIES = 5000;

export function dayKey(ms = Date.now()) {
  return new Date(ms).toISOString().slice(0, 10);
}

export function constantTimeEqual(a, b) {
  const x = new TextEncoder().encode(String(a || ""));
  const y = new TextEncoder().encode(String(b || ""));
  const len = Math.max(x.length, y.length, 1);
  let diff = x.length ^ y.length;
  for (let i = 0; i < len; i++) diff |= (x[i] ?? 0) ^ (y[i] ?? 0);
  return diff === 0;
}

/** Shared Watch Party + anonymous app install counters for Cloudflare DO and local Node server. */
export class StatsCore {
  constructor(initialState = null) {
    this.state = {
      roomsCreatedTotal: initialState?.roomsCreatedTotal || 0,
      participantJoinsTotal: initialState?.participantJoinsTotal || 0,
      prunedInstallsCount: initialState?.prunedInstallsCount || 0,
      activeRooms: initialState?.activeRooms && typeof initialState.activeRooms === "object" ? { ...initialState.activeRooms } : {},
      daily: initialState?.daily && typeof initialState.daily === "object" ? { ...initialState.daily } : {},
      dailyInstalls: initialState?.dailyInstalls && typeof initialState.dailyInstalls === "object" ? { ...initialState.dailyInstalls } : {},
      installs: initialState?.installs && typeof initialState.installs === "object" ? { ...initialState.installs } : {},
    };
  }

  ensureDay(day) {
    if (!this.state.daily[day]) this.state.daily[day] = { roomsCreated: 0, participantJoins: 0 };
    return this.state.daily[day];
  }

  prune(nowMs = Date.now()) {
    for (const [code, seenAt] of Object.entries(this.state.activeRooms)) {
      if (nowMs - Number(seenAt || 0) > ACTIVE_ROOM_TTL_MS) delete this.state.activeRooms[code];
    }
    const cutoff30d = dayKey(nowMs - 30 * DAY_MS);
    for (const day of Object.keys(this.state.daily)) {
      if (day < cutoff30d) delete this.state.daily[day];
    }
    for (const day of Object.keys(this.state.dailyInstalls)) {
      if (day < cutoff30d) delete this.state.dailyInstalls[day];
    }
    const keys = Object.keys(this.state.installs);
    if (keys.length > MAX_INSTALL_ENTRIES) {
      const cutoff90d = dayKey(nowMs - 90 * DAY_MS);
      for (const id of keys) {
        if ((this.state.installs[id]?.d || "") < cutoff90d) {
          delete this.state.installs[id];
          this.state.prunedInstallsCount += 1;
        }
      }
    }
  }

  recordRoomCreated(code, nowMs = Date.now()) {
    this.prune(nowMs);
    this.state.roomsCreatedTotal += 1;
    if (code) this.state.activeRooms[normalizeCode(code)] = nowMs;
    this.ensureDay(dayKey(nowMs)).roomsCreated += 1;
  }

  recordJoin(code, role, nowMs = Date.now()) {
    this.prune(nowMs);
    if (code) this.state.activeRooms[normalizeCode(code)] = nowMs;
    if (role === "participant") {
      this.state.participantJoinsTotal += 1;
      this.ensureDay(dayKey(nowMs)).participantJoins += 1;
    }
  }

  recordRoomEnded(code) {
    if (code) delete this.state.activeRooms[normalizeCode(code)];
  }

  recordPing({ installId, version, os }, nowMs = Date.now()) {
    const id = String(installId || "").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 64);
    if (!id) return false;
    this.prune(nowMs);
    const day = dayKey(nowMs);
    const ver = String(version || "unknown").trim().slice(0, 24) || "unknown";
    const platform = String(os || "unknown").trim().slice(0, 16) || "unknown";
    this.state.installs[id] = { d: day, v: ver, o: platform };
    const list = this.state.dailyInstalls[day] || (this.state.dailyInstalls[day] = []);
    if (!list.includes(id)) list.push(id);
    return true;
  }

  applyEvent(event, nowMs = Date.now()) {
    switch (event?.type) {
      case "room_created": this.recordRoomCreated(event.code, nowMs); break;
      case "join": this.recordJoin(event.code, event.role, nowMs); break;
      case "room_ended": this.recordRoomEnded(event.code); break;
    }
  }

  summary(nowMs = Date.now()) {
    this.prune(nowMs);
    const today = dayKey(nowMs);
    const cutoff7d = dayKey(nowMs - 6 * DAY_MS);
    const byVersion = {};
    const byOs = {};
    let activeLast7Days = 0;
    const allInstalls = Object.values(this.state.installs);
    for (const info of allInstalls) {
      if (info.d >= cutoff7d) activeLast7Days += 1;
      byVersion[info.v] = (byVersion[info.v] || 0) + 1;
      byOs[info.o] = (byOs[info.o] || 0) + 1;
    }
    const allDays = new Set([...Object.keys(this.state.daily), ...Object.keys(this.state.dailyInstalls)]);
    const daily = {};
    for (const day of Array.from(allDays).sort().reverse()) {
      const r = this.state.daily[day] || {};
      daily[day] = {
        roomsCreated: r.roomsCreated || 0,
        participantJoins: r.participantJoins || 0,
        dau: (this.state.dailyInstalls[day] || []).length,
      };
    }
    return {
      updatedAt: new Date(nowMs).toISOString(),
      watchParty: {
        roomsCreatedTotal: this.state.roomsCreatedTotal,
        roomsCreatedToday: this.state.daily[today]?.roomsCreated || 0,
        participantJoinsTotal: this.state.participantJoinsTotal,
        participantJoinsToday: this.state.daily[today]?.participantJoins || 0,
        activeRoomsCount: Object.keys(this.state.activeRooms).length,
      },
      app: {
        totalUniqueInstalls: this.state.prunedInstallsCount + allInstalls.length,
        dauToday: (this.state.dailyInstalls[today] || []).length,
        activeLast7Days,
        byVersion,
        byOs,
      },
      daily,
    };
  }
}
