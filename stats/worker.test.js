import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import worker from "./worker.js";

// As much of D1 as the worker uses, on Node's own SQLite.
function d1() {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("./schema.sql", import.meta.url), "utf8"));
  const prepare = (sql) => {
    let given = [];
    const run = (how) => {
      const statement = db.prepare(sql);
      // D1 numbers ?1, ?2 take the values in order, each as often as it is named.
      if (/\?\d/.test(sql)) return statement[how](Object.fromEntries(given.map((v, i) => [`?${i + 1}`, v])));
      return statement[how](...given);
    };
    const one = {
      bind: (...v) => ((given = v), one), run: async () => run("run"), all: async () => ({ results: run("all") }),
      first: async () => run("get") ?? null,
    };
    return one;
  };
  return { prepare, db };
}

const env = () => ({ DB: d1(), STATS_KEY: "secret" });
const post = (path, sent, country = "IN", address = "203.0.113.1") => {
  const request = new Request(`https://x${path}`, {
    method: "POST", body: typeof sent === "string" ? sent : JSON.stringify(sent), headers: { "cf-connecting-ip": address },
  });
  Object.defineProperty(request, "cf", { value: { country } });
  return request;
};
const install = "123e4567-e89b-12d3-a456-426614174000";

test("an install is counted once, and moves with its version", async () => {
  const e = env();
  for (const app of ["1.8.1", "1.9.0"]) {
    assert.equal((await worker.fetch(post("/ping", { install, app, device: "a b", chip: "Adreno (TM) 735", android: 36 }), e)).status, 204);
  }
  assert.deepEqual({ ...e.DB.db.prepare("SELECT count(*) n, app, country FROM installs").get() }, { n: 1, app: "1.9.0", country: "IN" });
});

test("reports are checked before they are kept", async () => {
  const e = env();
  const good = { id: "steam:220", title: "A <game>", fps: 58, seconds: 900, gpu: 735, sharp: true };
  assert.equal((await worker.fetch(post("/report", good), e)).status, 204);
  for (const bad of [{ ...good, id: "x" }, { ...good, fps: 9000 }, "nonsense", "x".repeat(5000)]) {
    assert.equal((await worker.fetch(post("/report", bad), e)).status, 400);
  }
  assert.equal(e.DB.db.prepare("SELECT count(*) n FROM reports").get().n, 1);
});

test("the numbers need the password, and show text as text", async () => {
  const e = env();
  await worker.fetch(post("/report", { id: "gog:1", title: "A <game>", fps: 30, seconds: 700 }), e);
  assert.equal((await worker.fetch(new Request("https://x/"), e)).status, 401);
  const page = await worker.fetch(new Request("https://x/", { headers: { authorization: `Basic ${btoa("me:secret")}` } }), e);
  assert.equal(page.status, 200);
  const html = await page.text();
  assert.ok(html.includes("A &lt;game&gt;") && !html.includes("A <game>"));
});

const get = async (path, e) => (await worker.fetch(new Request(`https://x${path}`), e)).json();

const ran = { id: "steam:220", title: "Game", chip: "Adreno (TM) 735", gpu: 735, fps: 50, seconds: 900, height: 720, limit: 60, sharp: true };
const chipOf = (e) => get(`/chip?name=${encodeURIComponent(ran.chip)}`, e);
const say = async (e, sent, address) => assert.equal((await worker.fetch(post("/report", sent, "IN", address), e)).status, 204);

test("others with the chip learn what ran and what didn't, and which settings", async () => {
  const e = env();
  await say(e, ran, "203.0.113.1");
  await say(e, { ...ran, fps: 60 }, "203.0.113.2");
  await say(e, { ...ran, fps: 55 }, "203.0.113.3");
  await say(e, { ...ran, height: 1080, fps: 30 }, "203.0.113.4");
  await say(e, { id: ran.id, chip: ran.chip, gpu: 735, worked: false }, "203.0.113.5");
  assert.deepEqual((await chipOf(e)).games[ran.id], { reports: 5, failed: 1, fps: 49 });
  const shared = await get("/shared.json", e);
  assert.equal(shared.length, 1);
  assert.equal(shared[0].height, 720);
  assert.equal(shared[0].fps, 55);
});

test("nothing is said until enough have, however often one of them does", async () => {
  const e = env();
  for (let i = 0; i < 5; i++) await say(e, ran, "203.0.113.1");
  await say(e, ran, "203.0.113.2");
  // One connection's many IPv6 addresses are one sender.
  for (const last of ["1", "2", "3"]) await say(e, { ...ran, id: "gog:1" }, `2001:db8:1:2::${last}`);
  assert.deepEqual((await chipOf(e)).games, {});
  assert.deepEqual(await get("/shared.json", e), []);
  await say(e, ran, "203.0.113.3");
  assert.equal((await chipOf(e)).games[ran.id].reports, 3);
  assert.equal((await get("/shared.json", e)).length, 1);
  // Nothing kept tells the address, or that two games had the same sender.
  const kept = e.DB.db.prepare("SELECT game, sender FROM reports").all();
  assert.ok(kept.every((r) => /^[0-9a-f]{24}$/.test(r.sender)));
  assert.equal(new Set(kept.map((r) => r.sender)).size, 4);
});

test("the website may read the shared settings", async () => {
  const answer = await worker.fetch(new Request("https://stats.example/shared.json"), env());
  assert.equal(answer.headers.get("access-control-allow-origin"), "*");
});

test("the shared settings are drawn as a picture, names as text", async () => {
  const e = env();
  const draw = async () => {
    const answer = await worker.fetch(new Request("https://stats.example/shared.svg"), e);
    assert.match(answer.headers.get("content-type"), /^image\/svg\+xml/);
    return answer.text();
  };
  assert.match(await draw(), /No reports yet/);
  for (const sender of ["a", "b", "c"]) {
    e.DB.db.prepare("INSERT INTO reports (at, game, title, gpu, height, lim, details, sharp, generate, fps, worked, sender) VALUES (date('now'), 'steam:1', ?, 740, 900, 30, -1, 0, 0, 42, 1, ?)")
      .run("<script>x\u0001", sender);
  }
  const drawn = await draw();
  assert.match(drawn, /&lt;script&gt;x</);
  assert.match(drawn, /42 fps/);
  assert.doesNotMatch(drawn, /<script|\u0001/);
});

test("reports about Amazon games are taken", async () => {
  const e = env();
  const send = (id) => worker.fetch(new Request("https://stats.example/report", { method: "POST", body: JSON.stringify({ id, fps: 40, seconds: 90 }) }), e);
  assert.equal((await send("amazon:amzn1.adg.product.0a1b-2c3d")).status, 204);
  assert.equal((await send("amazon:a b")).status, 400);
  assert.equal((await send("steam:1.2")).status, 400);
});

test("problems and port copies are kept; notices and fixes are handed out", async () => {
  const e = env();
  assert.equal((await worker.fetch(post("/bug", { text: "it stops", log: "x".repeat(30000) }), e)).status, 204);
  assert.equal((await worker.fetch(post("/bug", { text: "  " }), e)).status, 400);
  assert.equal((await worker.fetch(post("/ports/rating", { port: "a", fork: "b/c", stars: 5 }), e)).status, 204);
  assert.equal((await worker.fetch(post("/ports/other", { port: "a" }), e)).status, 404);
  assert.deepEqual(await get("/notice", e), {});
  e.DB.db.exec("INSERT INTO notices (id, message) VALUES ('1', 'hello'); INSERT INTO fixes VALUES ('{}', 'sig')");
  assert.equal((await get("/notice", e)).message, "hello");
  assert.deepEqual(await get("/fixes", e), { body: "{}", signature: "sig" });
});
