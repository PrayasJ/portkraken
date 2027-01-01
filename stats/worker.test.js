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
    const one = { bind: (...v) => ((given = v), one), run: async () => run("run"), all: async () => ({ results: run("all") }) };
    return one;
  };
  return { prepare, db };
}

const env = () => ({ DB: d1(), STATS_KEY: "secret" });
const post = (path, sent, country = "IN") => {
  const request = new Request(`https://x${path}`, { method: "POST", body: typeof sent === "string" ? sent : JSON.stringify(sent) });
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
