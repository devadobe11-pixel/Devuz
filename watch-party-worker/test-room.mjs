import test from "node:test";
import assert from "node:assert/strict";
import { createLocalServer } from "./local-server.mjs";

function connectWs(baseUrl, code, name, token = "") {
  const wsUrl = baseUrl.replace("http://", "ws://") +
    `/rooms/${code}/ws?name=${encodeURIComponent(name)}&token=${encodeURIComponent(token)}`;
  const ws = new WebSocket(wsUrl);
  const queue = [];
  const waiters = [];

  ws.addEventListener("message", (ev) => {
    const msg = JSON.parse(String(ev.data));
    const next = waiters.shift();
    if (next) next(msg);
    else queue.push(msg);
  });

  function nextMessage(predicate = () => true, timeoutMs = 2000) {
    const existingIdx = queue.findIndex(predicate);
    if (existingIdx >= 0) return Promise.resolve(queue.splice(existingIdx, 1)[0]);
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error("Timed out waiting for WebSocket message")), timeoutMs);
      const poll = (msg) => {
        if (predicate(msg)) {
          clearTimeout(timer);
          resolve(msg);
        } else {
          queue.push(msg);
          waiters.push(poll);
        }
      };
      waiters.push(poll);
    });
  }

  function send(obj) {
    ws.send(JSON.stringify(obj));
  }

  return new Promise((resolve, reject) => {
    ws.addEventListener("open", () => resolve({ ws, nextMessage, send }), { once: true });
    ws.addEventListener("error", (err) => reject(err), { once: true });
  });
}

test("Watch Party room enforces 4-person cap, host-only sync, server switch survival, chat & explicit end", async () => {
  const server = createLocalServer({ statsKey: "secret-key-123" });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const addr = server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;

  try {
    const createRes = await fetch(`${baseUrl}/rooms`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({
        media: { pluginInternalName: "TestPlugin", provider: "TestProvider", loadUrl: "https://example.com/m/1", showName: "Demo Movie" },
        sync: { positionSec: 120, paused: false, speed: 1.0, subtitleLang: "en", audioLang: "ja" },
      }),
    });
    assert.equal(createRes.status, 201);
    const created = await createRes.json();
    assert.equal(created.code.length, 6);
    assert.ok(created.hostToken);

    const host = await connectWs(baseUrl, created.code, "HostUser", created.hostToken);
    const hostWelcome = await host.nextMessage((m) => m.type === "welcome");
    assert.equal(hostWelcome.role, "host");
    assert.equal(hostWelcome.memberCount, 1);

    const p1 = await connectWs(baseUrl, created.code, "Friend1");
    const p1Welcome = await p1.nextMessage((m) => m.type === "welcome");
    assert.equal(p1Welcome.role, "participant");
    assert.equal(p1Welcome.memberCount, 2);

    const p2 = await connectWs(baseUrl, created.code, "Friend2");
    await p2.nextMessage((m) => m.type === "welcome");
    const p3 = await connectWs(baseUrl, created.code, "Friend3");
    const p3Welcome = await p3.nextMessage((m) => m.type === "welcome");
    assert.equal(p3Welcome.memberCount, 4);

    // 5th person must be rejected cleanly with room_full
    const p4 = await connectWs(baseUrl, created.code, "Friend4");
    const errMsg = await p4.nextMessage((m) => m.type === "error");
    assert.equal(errMsg.code, "room_full");

    // Participant cannot control playback sync
    p1.send({ type: "sync_state", positionSec: 999, paused: true });
    // Host syncs playback -> participant receives it
    host.send({ type: "sync_state", positionSec: 250, paused: true, subtitleLang: "tr", audioLang: "hi" });
    const synced = await p1.nextMessage((m) => m.type === "sync_state");
    assert.equal(synced.sync.positionSec, 250);
    assert.equal(synced.sync.paused, true);
    assert.equal(synced.sync.subtitleLang, "tr");
    assert.equal(synced.sync.audioLang, "hi");

    // Chat and emoji reaction work for participants and host
    p1.send({ type: "chat", text: "nice scene!" });
    const chatOnHost = await host.nextMessage((m) => m.type === "chat");
    assert.equal(chatOnHost.text, "nice scene!");
    assert.equal(chatOnHost.senderName, "Friend1");

    p2.send({ type: "reaction", emoji: "🔥" });
    const reactOnHost = await host.nextMessage((m) => m.type === "reaction");
    assert.equal(reactOnHost.emoji, "🔥");

    // Participant can leave without ending the party
    const p1Closed = new Promise((r) => p1.ws.addEventListener("close", r, { once: true }));
    p1.send({ type: "leave_party" });
    await p1Closed;
    const afterLeave = await host.nextMessage((m) => m.type === "room_state" && m.memberCount === 3);
    assert.equal(afterLeave.memberCount, 3);

    // Host temporary socket disconnect (e.g. switching server) does NOT end party
    const hostClosed = new Promise((r) => host.ws.addEventListener("close", r, { once: true }));
    host.ws.close();
    await hostClosed;
    const checkAlive = await fetch(`${baseUrl}/rooms/${created.code}`);
    assert.equal(checkAlive.status, 200);

    // Host reconnects and explicitly ends party -> everyone receives party_ended
    const host2 = await connectWs(baseUrl, created.code, "HostUser", created.hostToken);
    await host2.nextMessage((m) => m.type === "welcome");
    host2.send({ type: "end_party" });
    const endedOnP2 = await p2.nextMessage((m) => m.type === "party_ended");
    assert.equal(endedOnP2.reason, "host_ended");

    const checkEnded = await fetch(`${baseUrl}/rooms/${created.code}`);
    assert.equal(checkEnded.status, 404);

    // Anonymous ping + secret-protected /stats summary
    assert.equal((await fetch(`${baseUrl}/stats`)).status, 401);
    assert.equal((await fetch(`${baseUrl}/ping`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ installId: "user-1", version: "1.0.9", os: "windows" }),
    })).status, 204);
    await fetch(`${baseUrl}/ping`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ installId: "user-1", version: "1.0.9", os: "windows" }),
    });
    const statsRes = await fetch(`${baseUrl}/stats?key=secret-key-123`);
    assert.equal(statsRes.status, 200);
    const stats = await statsRes.json();
    assert.equal(stats.watchParty.roomsCreatedTotal, 1);
    assert.equal(stats.watchParty.participantJoinsTotal, 3);
    assert.equal(stats.watchParty.activeRoomsCount, 0);
    assert.equal(stats.app.totalUniqueInstalls, 1);
    assert.equal(stats.app.dauToday, 1);
    assert.equal(stats.app.byVersion["1.0.9"], 1);

    p3.ws.close();
    p4.ws.close();
    host2.ws.close();
  } finally {
    server.close();
  }
});
