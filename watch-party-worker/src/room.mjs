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
