import { DurableObject } from "cloudflare:workers";
import { RoomCore, StatsCore, constantTimeEqual, generateCode, normalizeCode, randomToken } from "./room.mjs";

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json", "access-control-allow-origin": "*" },
  });
}

async function sendStat(env, event) {
  try {
    await env.ROOMS.get(env.ROOMS.idFromName("__stats__")).fetch("https://room/stat/event", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(event),
    });
  } catch {}
}

export class WatchPartyRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.env = env;
    this.core = new RoomCore();
    this.stats = null;
    ctx.blockConcurrencyWhile(async () => {
      const saved = await ctx.storage.get("room");
      if (saved) this.core.state = saved;
      for (const ws of ctx.getWebSockets()) {
        const meta = ws.deserializeAttachment();
        if (!meta?.id) continue;
        this.core.sockets.set(meta.id, {
          send: (raw) => ws.send(raw),
          close: (code, reason) => { try { ws.close(code, reason); } catch {} },
        });
        this.core.members.set(meta.id, { id: meta.id, name: meta.name, role: meta.role });
      }
    });
  }

  async persist() {
    if (this.core.state) await this.ctx.storage.put("room", this.core.state);
  }

  async loadStats() {
    if (!this.stats) {
      const saved = await this.ctx.storage.get("stats");
      this.stats = new StatsCore(saved);
    }
    return this.stats;
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname.startsWith("/stat/")) {
      const stats = await this.loadStats();
      if (request.method === "POST" && url.pathname === "/stat/event") {
        stats.applyEvent(await request.json().catch(() => null));
        await this.ctx.storage.put("stats", stats.state);
        return new Response(null, { status: 204 });
      }
      if (request.method === "POST" && url.pathname === "/stat/ping") {
        const ok = stats.recordPing(await request.json().catch(() => ({})));
        if (!ok) return jsonResponse({ error: "Invalid ping" }, 400);
        await this.ctx.storage.put("stats", stats.state);
        return new Response(null, { status: 204 });
      }
      if (request.method === "GET" && url.pathname === "/stat/summary") {
        return jsonResponse(stats.summary());
      }
      return jsonResponse({ error: "Not found" }, 404);
    }

    if (request.method === "POST" && url.pathname.endsWith("/init")) {
      const body = await request.json();
      const info = this.core.init(body);
      await this.persist();
      return jsonResponse({ ...info, hostToken: body.hostToken }, 201);
    }

    if (url.pathname.endsWith("/ws")) {
      if (request.headers.get("Upgrade") !== "websocket") {
        return jsonResponse({ error: "Expected WebSocket upgrade" }, 426);
      }
      const pair = new WebSocketPair();
      const [client, server] = Object.values(pair);
      const id = crypto.randomUUID();
      const name = url.searchParams.get("name") || "";
      const token = url.searchParams.get("token") || "";

      this.ctx.acceptWebSocket(server);
      const member = this.core.connect(id, {
        send: (raw) => server.send(raw),
        close: (code, reason) => { try { server.close(code, reason); } catch {} },
      }, { name, token });

      if (member) {
        server.serializeAttachment({ id, name: member.name, role: member.role });
        this.ctx.waitUntil(sendStat(this.env, { type: "join", code: this.core.state.code, role: member.role }));
      }
      return new Response(null, { status: 101, webSocket: client });
    }

    return jsonResponse(this.core.publicInfo(), this.core.state?.active ? 200 : 404);
  }

  async webSocketMessage(ws, message) {
    const meta = ws.deserializeAttachment();
    if (!meta?.id) return;
    const prevPaused = this.core.state?.sync?.paused;
    const prevMedia = this.core.state?.media;
    const prevActive = this.core.state?.active;
    const raw = typeof message === "string" ? message : new TextDecoder().decode(message);
    this.core.handleMessage(meta.id, raw);
    const s = this.core.state;
    // Persist only on lifecycle or play-state/media transitions so heartbeats, chat, and emojis stay within free SQLite limits.
    if (s && (s.active !== prevActive || s.sync?.paused !== prevPaused || s.media !== prevMedia)) {
      await this.persist();
    }
    if (prevActive && s && !s.active) {
      this.ctx.waitUntil(sendStat(this.env, { type: "room_ended", code: s.code }));
    }
  }

  async webSocketClose(ws) {
    const meta = ws.deserializeAttachment();
    if (meta?.id) this.core.disconnect(meta.id);
  }
}

export default {
  async fetch(request, env, ctx) {
    if (request.method === "OPTIONS") {
      return new Response(null, {
        headers: {
          "access-control-allow-origin": "*",
          "access-control-allow-methods": "GET,POST,OPTIONS",
          "access-control-allow-headers": "content-type,x-stats-key",
        },
      });
    }

    const url = new URL(request.url);
    if (url.pathname === "/health") return jsonResponse({ ok: true });

    if (request.method === "POST" && url.pathname === "/ping") {
      const body = await request.json().catch(() => null);
      if (!body || !String(body.installId || "").trim()) return jsonResponse({ error: "Invalid ping" }, 400);
      return env.ROOMS.get(env.ROOMS.idFromName("__stats__")).fetch("https://room/stat/ping", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify(body),
      });
    }

    if (request.method === "GET" && url.pathname === "/stats") {
      if (!env.STATS_KEY) return jsonResponse({ error: "STATS_KEY secret is not configured" }, 503);
      const provided = url.searchParams.get("key") || request.headers.get("x-stats-key") || "";
      if (!constantTimeEqual(provided, env.STATS_KEY)) return jsonResponse({ error: "Unauthorized" }, 401);
      return env.ROOMS.get(env.ROOMS.idFromName("__stats__")).fetch("https://room/stat/summary");
    }

    if (request.method === "POST" && url.pathname === "/rooms") {
      const body = await request.json().catch(() => ({}));
      const hostToken = randomToken();
      let code = "";
      let stub = null;
      for (let i = 0; i < 6; i++) {
        const candidate = generateCode(crypto.getRandomValues(new Uint8Array(6)));
        const candidateStub = env.ROOMS.get(env.ROOMS.idFromName(candidate));
        const check = await candidateStub.fetch("https://room/info");
        if (check.status === 404) {
          code = candidate;
          stub = candidateStub;
          break;
        }
      }
      if (!stub) return jsonResponse({ error: "Could not allocate room code" }, 503);
      const initRes = await stub.fetch("https://room/init", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ ...body, code, hostToken }),
      });
      if (initRes.status === 201) ctx.waitUntil(sendStat(env, { type: "room_created", code }));
      return initRes;
    }

    const match = url.pathname.match(/^\/rooms\/([A-Za-z0-9-]+)(\/ws)?$/);
    if (match) {
      const code = normalizeCode(match[1]);
      if (code.length !== 6) return jsonResponse({ error: "Invalid room code" }, 400);
      const stub = env.ROOMS.get(env.ROOMS.idFromName(code));
      const target = match[2] ? `https://room/ws${url.search}` : "https://room/info";
      return stub.fetch(target, request);
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};
