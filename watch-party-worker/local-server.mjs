import http from "node:http";
import crypto from "node:crypto";
import { RoomCore, StatsCore, constantTimeEqual, generateCode, normalizeCode, randomToken } from "./src/room.mjs";

const WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

function sendJson(res, status, body) {
  res.writeHead(status, { "content-type": "application/json", "access-control-allow-origin": "*" });
  res.end(JSON.stringify(body));
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => {
      try {
        resolve(chunks.length ? JSON.parse(Buffer.concat(chunks).toString("utf8")) : {});
      } catch (e) {
        reject(e);
      }
    });
    req.on("error", reject);
  });
}

function encodeFrame(opcode, payloadBuf) {
  const len = payloadBuf.length;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode;
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode;
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, payloadBuf]);
}

function attachWebSocket(req, socket, onOpen, onMessage, onClose) {
  const key = req.headers["sec-websocket-key"];
  if (!key) { socket.destroy(); return; }
  const accept = crypto.createHash("sha1").update(key + WS_GUID).digest("base64");
  socket.write(
    "HTTP/1.1 101 Switching Protocols\r\n" +
    "Upgrade: websocket\r\n" +
    "Connection: Upgrade\r\n" +
    `Sec-WebSocket-Accept: ${accept}\r\n\r\n`
  );

  let buf = Buffer.alloc(0);
  let closed = false;
  const transport = {
    send(text) {
      if (!closed && !socket.destroyed) socket.write(encodeFrame(0x1, Buffer.from(text, "utf8")));
    },
    close(code = 1000, reason = "") {
      if (closed || socket.destroyed) return;
      closed = true;
      const reasonBuf = Buffer.from(reason, "utf8").subarray(0, 120);
      const payload = Buffer.alloc(2 + reasonBuf.length);
      payload.writeUInt16BE(code, 0);
      reasonBuf.copy(payload, 2);
      try { socket.end(encodeFrame(0x8, payload)); } catch {}
    },
  };

  socket.on("data", (chunk) => {
    buf = Buffer.concat([buf, chunk]);
    while (buf.length >= 2) {
      const b0 = buf[0];
      const b1 = buf[1];
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let len = b1 & 0x7f;
      let offset = 2;
      if (len === 126) {
        if (buf.length < 4) return;
        len = buf.readUInt16BE(2);
        offset = 4;
      } else if (len === 127) {
        if (buf.length < 10) return;
        len = Number(buf.readBigUInt64BE(2));
        offset = 10;
      }
      const maskOffset = offset;
      if (masked) offset += 4;
      if (buf.length < offset + len) return;

      const payload = Buffer.from(buf.subarray(offset, offset + len));
      if (masked) {
        for (let i = 0; i < payload.length; i++) payload[i] ^= buf[maskOffset + (i % 4)];
      }
      buf = buf.subarray(offset + len);

      if (opcode === 0x8) {
        transport.close(1000, "");
        return;
      }
      if (opcode === 0x9) {
        if (!closed && !socket.destroyed) socket.write(encodeFrame(0xA, payload));
      } else if (opcode === 0x1 || opcode === 0x0) {
        onMessage(payload.toString("utf8"));
      }
    }
  });

  const handleClose = () => {
    if (!closed) closed = true;
    onClose();
  };
  socket.on("close", handleClose);
  socket.on("error", handleClose);
  onOpen(transport);
}

export function createLocalServer({ statsKey = "" } = {}) {
  /** @type {Map<string, RoomCore>} */
  const rooms = new Map();
  const stats = new StatsCore();

  const server = http.createServer(async (req, res) => {
    const url = new URL(req.url || "/", `http://${req.headers.host || "127.0.0.1"}`);
    if (req.method === "OPTIONS") { res.writeHead(204, { "access-control-allow-origin": "*" }); res.end(); return; }
    if (url.pathname === "/health") return sendJson(res, 200, { ok: true });

    if (req.method === "POST" && url.pathname === "/ping") {
      try {
        const body = await readJson(req);
        if (!stats.recordPing(body)) return sendJson(res, 400, { error: "Invalid ping" });
        res.writeHead(204, { "access-control-allow-origin": "*" });
        res.end();
        return;
      } catch {
        return sendJson(res, 400, { error: "Invalid JSON" });
      }
    }

    if (req.method === "GET" && url.pathname === "/stats") {
      if (!statsKey) return sendJson(res, 503, { error: "STATS_KEY secret is not configured" });
      const provided = url.searchParams.get("key") || String(req.headers["x-stats-key"] || "");
      if (!constantTimeEqual(provided, statsKey)) return sendJson(res, 401, { error: "Unauthorized" });
      return sendJson(res, 200, stats.summary());
    }

    if (req.method === "POST" && url.pathname === "/rooms") {
      try {
        const body = await readJson(req);
        let code = "";
        for (let i = 0; i < 12; i++) {
          const candidate = generateCode(crypto.randomBytes(6));
          if (!rooms.get(candidate)?.state?.active) { code = candidate; break; }
        }
        if (!code) return sendJson(res, 503, { error: "Could not allocate room code" });
        const hostToken = randomToken();
        const core = new RoomCore();
        const info = core.init({ ...body, code, hostToken });
        rooms.set(code, core);
        stats.recordRoomCreated(code);
        return sendJson(res, 201, { ...info, hostToken });
      } catch {
        return sendJson(res, 400, { error: "Invalid JSON" });
      }
    }

    const match = url.pathname.match(/^\/rooms\/([A-Za-z0-9-]+)$/);
    if (req.method === "GET" && match) {
      const code = normalizeCode(match[1]);
      if (code.length !== 6) return sendJson(res, 400, { error: "Invalid room code" });
      const core = rooms.get(code);
      if (!core || !core.state?.active) return sendJson(res, 404, { exists: false, error: "Room not found" });
      return sendJson(res, 200, core.publicInfo());
    }

    sendJson(res, 404, { error: "Not found" });
  });

  server.on("upgrade", (req, socket) => {
    if (String(req.headers.upgrade || "").toLowerCase() !== "websocket") {
      socket.end("HTTP/1.1 426 Upgrade Required\r\nConnection: close\r\n\r\n");
      return;
    }
    const url = new URL(req.url || "/", `http://${req.headers.host || "127.0.0.1"}`);
    const match = url.pathname.match(/^\/rooms\/([A-Za-z0-9-]+)\/ws$/);
    if (!match) { socket.destroy(); return; }
    const code = normalizeCode(match[1]);
    const core = rooms.get(code);
    const id = crypto.randomUUID();
    const name = url.searchParams.get("name") || "";
    const token = url.searchParams.get("token") || "";

    attachWebSocket(
      req,
      socket,
      (transport) => {
        if (!core) {
          transport.send(JSON.stringify({ type: "error", code: "party_ended", message: "Room not found or ended." }));
          transport.close(4004, "party_ended");
          return;
        }
        const member = core.connect(id, transport, { name, token });
        if (member) stats.recordJoin(code, member.role);
      },
      (raw) => {
        const prevActive = core?.state?.active;
        core?.handleMessage(id, raw);
        if (prevActive && core && !core.state?.active) stats.recordRoomEnded(code);
      },
      () => core?.disconnect(id),
    );
  });

  return server;
}

if (import.meta.url === `file:///${process.argv[1].replace(/\\/g, "/")}` || process.argv[1]?.endsWith("local-server.mjs")) {
  const port = Number(process.env.PORT || 8787);
  const host = process.env.HOST || "127.0.0.1";
  const server = createLocalServer();
  server.listen(port, host, () => {
    console.log(`Devuz Watch Party local server listening on http://${host}:${port}`);
  });
}
