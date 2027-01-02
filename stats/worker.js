// PortKraken's install counts, play reports, problem reports, notices and fixes, on a Cloudflare Worker with a D1 database. See README.md.
// No IP address is kept: Cloudflare says which country a request came from, and that is stored. A play report also gets
// a code made from the address with the stats password, another one for each game, only to count who agrees.

const MOST = 4096;
/** How many have to have reported a game before it is said to anyone else. */
const AGREE = 3;
/** A problem report may carry the end of a log. */
const MOST_BUG = 80_000;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
// Amazon's ids have dots in them, as in amzn1.adg.product.1234.
const GAME = /^((steam|gog|epic):[0-9A-Za-z_-]{1,64}|amazon:[0-9A-Za-z_.-]{1,80})$/;

const text = (v, most = 80) => (typeof v === "string" ? v.slice(0, most) : "");
const number = (v, low, high) => (Number.isFinite(v) && v >= low && v <= high ? v : null);

async function body(request, most) {
  const read = await request.text();
  if (read.length > most) return null;
  try {
    const value = JSON.parse(read);
    return value && typeof value === "object" ? value : null;
  } catch {
    return null;
  }
}

async function ping(sent, country, db) {
  if (!UUID.test(sent.install)) return false;
  await db.prepare(
    `INSERT INTO installs (install, app, device, chip, android, country, first, last)
     VALUES (?1, ?2, ?3, ?4, ?5, ?6, date('now'), date('now'))
     ON CONFLICT (install) DO UPDATE SET app = ?2, device = ?3, chip = ?4, android = ?5, country = ?6, last = date('now')`,
  ).bind(sent.install, text(sent.app, 40), text(sent.device), text(sent.chip), number(sent.android, 1, 99), country).run();
  return true;
}

/** The same for the same sender and game, and telling neither. Without a password nobody can be told apart. */
async function sender(request, game, key) {
  const address = request.headers.get("cf-connecting-ip") ?? "";
  if (!key || !address) return "";
  // A connection has a whole block of IPv6 addresses, so only the block counts.
  const [head, tail] = address.split("::");
  const parts = head.split(":");
  if (tail !== undefined) parts.push(...Array(Math.max(0, 8 - parts.length - tail.split(":").filter(Boolean).length)).fill("0"), ...tail.split(":").filter(Boolean));
  const block = address.includes(":") ? parts.slice(0, 4).map((p) => parseInt(p || "0", 16).toString(16)).join(":") : address;
  const utf8 = new TextEncoder();
  const secret = await crypto.subtle.importKey("raw", utf8.encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signed = await crypto.subtle.sign("HMAC", secret, utf8.encode(`${game}\n${block}`));
  return [...new Uint8Array(signed)].slice(0, 12).map((b) => b.toString(16).padStart(2, "0")).join("");
}

// A game that didn't work has no frame rate, and may not have run for a second.
async function report(sent, country, db, from) {
  const worked = sent.worked !== false;
  const fps = worked ? number(sent.fps, 1, 240) : 0;
  const seconds = worked ? number(sent.seconds, 1, 604800) : number(sent.seconds, 0, 604800) ?? 0;
  if (!GAME.test(sent.id) || fps === null || seconds === null) return false;
  await db.prepare(
    `INSERT INTO reports (at, app, country, device, chip, android, memory, gpu, game, title, height, lim, details, sharp, generate, fps, slow, heat, seconds, worked, sender)
     VALUES (date('now'), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).bind(
    text(sent.app, 40), country, text(sent.device), text(sent.chip), number(sent.android, 1, 99), number(sent.memory, 0, 256),
    number(sent.gpu, 0, 9999), sent.id, text(sent.title, 120), number(sent.height, 0, 4320), number(sent.limit, -1, 240),
    number(sent.details, -1, 10), sent.sharp ? 1 : 0, sent.generate ? 1 : 0, fps, number(sent.slowFps, 0, 240),
    number(sent.heat, 0, 150), seconds, worked ? 1 : 0, await from(sent.id),
  ).run();
  return true;
}

async function bug(sent, country, db) {
  const said = text(sent.text, 2000).trim();
  if (!said) return false;
  await db.prepare(
    "INSERT INTO bugs (at, app, country, device, chip, android, game, said, log) VALUES (datetime('now'), ?, ?, ?, ?, ?, ?, ?, ?)",
  ).bind(
    text(sent.app, 40), country, text(sent.device), text(sent.chip), number(sent.android, 1, 99), text(sent.game, 120), said,
    text(sent.log, 60_000),
  ).run();
  return true;
}

/** What the app sends about a port: a report, a rating, a suggestion or a bug. */
async function port(kind, sent, country, db) {
  await db.prepare("INSERT INTO ports (at, country, kind, port, fork, sent) VALUES (datetime('now'), ?, ?, ?, ?, ?)")
    .bind(country, kind, text(sent.port, 120), text(sent.fork ?? sent.repo, 120), JSON.stringify(sent).slice(0, MOST))
    .run();
  return true;
}

const json = (value, seconds, more = {}) =>
  new Response(JSON.stringify(value), { headers: { "content-type": "application/json", "cache-control": `public, max-age=${seconds}`, ...more } });

/** For what the website reads too: any page may read it, as anyone may ask for it. */
const OPEN = { "access-control-allow-origin": "*" };

/** How each game went for others with this chip, each sender counted once. */
async function chip(name, db) {
  const { results } = await db.prepare(
    `SELECT game, count(*) AS reports, sum(ran = 0) AS failed, round(avg(fps)) AS fps FROM (
       SELECT game, max(worked) AS ran, avg(CASE WHEN worked = 1 THEN fps END) AS fps
       FROM reports WHERE chip = ?1 AND sender <> '' GROUP BY game, sender
     ) GROUP BY game HAVING count(*) >= ${AGREE} LIMIT 2000`,
  ).bind(name).all();
  return { games: Object.fromEntries(results.map((r) => [r.game, { reports: r.reports, failed: r.failed, fps: r.fps ?? 0 }])) };
}

/** For each game and Adreno chip, the picture settings most senders that got it working agree on, as the app's own list is written. */
async function shared(db) {
  const { results } = await db.prepare(
    `SELECT game, gpu, max(title) AS title, height, lim, details, sharp, generate, round(avg(fps)) AS fps, count(*) AS n FROM (
       SELECT game, gpu, max(title) AS title, height, lim, details, sharp, generate, avg(fps) AS fps
       FROM reports WHERE worked = 1 AND gpu >= 100 AND sender <> ''
       GROUP BY game, gpu, height, lim, details, sharp, generate, sender
     ) GROUP BY game, gpu, height, lim, details, sharp, generate HAVING count(*) >= ${AGREE} ORDER BY n DESC, fps DESC LIMIT 20000`,
  ).all();
  const first = new Map();
  for (const r of results) if (!first.has(`${r.game} ${r.gpu}`)) first.set(`${r.game} ${r.gpu}`, r);
  return [...first.values()].map((r) => ({
    id: r.game, game: r.title ?? "", gpu: r.gpu, height: r.height ?? 0, limit: r.lim ?? 0, details: r.details ?? -1,
    sharp: r.sharp === 1, generate: r.generate === 1, fps: r.fps,
  }));
}

/** The shared settings as a picture, for the README, where nothing runs: the most reported games, one line each. */
async function picture(db) {
  const games = new Map();
  for (const s of await shared(db)) if (s.game && !games.has(s.id)) games.set(s.id, s);
  // Names come from players: only what XML can hold, cut to fit, and shown as text.
  const name = (v) => {
    const all = [...v.replace(/[^\x20-\x7e\u00a0-\ud7ff\ue000-\ufffd\u{10000}-\u{10ffff}]/gu, "")];
    return escape(all.length > 40 ? `${all.slice(0, 39).join("")}…` : all.join(""));
  };
  const lines = [...games.values()].slice(0, 6).map((s, i) => {
    const set = [`Adreno ${s.gpu}`, s.height ? `${s.height}p` : "", s.limit > 0 ? `${s.limit} fps limit` : "", s.sharp ? "sharp" : ""];
    const y = 84 + i * 34;
    return `<text x="24" y="${y}" fill="#f5f2ff" font-weight="700">${name(s.game)}</text>` +
      `<text x="390" y="${y}" fill="#b6aecb">${escape(set.filter(Boolean).join(" · "))}</text>` +
      `<text x="696" y="${y}" fill="#b7a1ff" font-weight="700" text-anchor="end">${s.fps ? `${escape(s.fps)} fps` : ""}</text>`;
  });
  if (!lines.length) lines.push('<text x="24" y="84" fill="#b6aecb">No reports yet. A game shows here once three players with the same chip report it.</text>');
  const height = 60 + Math.max(1, games.size > 6 ? 6 : games.size) * 34;
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="720" height="${height}" viewBox="0 0 720 ${height}" font-family="system-ui, sans-serif" font-size="14">` +
    `<rect width="720" height="${height}" rx="16" fill="#0b0718"/><text x="24" y="40" fill="#f5f2ff" font-size="19" font-weight="800">Settings that worked for others</text>${lines.join("")}</svg>`;
  return new Response(svg, { headers: { "content-type": "image/svg+xml; charset=utf-8", "cache-control": "public, max-age=3600" } });
}

/** The newest notice that is on, or an empty answer. */
async function notice(db) {
  const row = await db.prepare(
    "SELECT id, title, message, level, min_version, max_version FROM notices WHERE live = 1 ORDER BY rowid DESC LIMIT 1",
  ).first();
  return json(row ?? {}, 600);
}

/** The newest fixes with their signature; the app takes them only when the signature is the maintainer's. */
async function fixes(db) {
  const row = await db.prepare("SELECT body, signature FROM fixes ORDER BY rowid DESC LIMIT 1").first();
  return json(row ?? {}, 600);
}

const escape = (v) => String(v ?? "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

const PAGES = {
  "Installs": "SELECT count(*) AS installs, sum(last >= date('now', '-7 days')) AS seen_this_week, sum(first >= date('now', '-7 days')) AS new_this_week FROM installs",
  "By country": "SELECT country, count(*) AS installs FROM installs GROUP BY country ORDER BY installs DESC LIMIT 60",
  "By version": "SELECT app, count(*) AS installs FROM installs GROUP BY app ORDER BY installs DESC LIMIT 30",
  "By graphics chip": "SELECT chip, count(*) AS installs FROM installs GROUP BY chip ORDER BY installs DESC LIMIT 60",
  "By device": "SELECT device, count(*) AS installs FROM installs GROUP BY device ORDER BY installs DESC LIMIT 60",
  "Games reported": "SELECT title, chip, count(*) AS reports, sum(worked = 0) AS failed, round(avg(CASE WHEN worked = 1 THEN fps END)) AS fps FROM reports GROUP BY game, chip ORDER BY reports DESC LIMIT 100",
  "Latest reports": "SELECT at, country, chip, title, worked, height, fps, slow, seconds / 60 AS minutes FROM reports ORDER BY rowid DESC LIMIT 100",
  "Problems": "SELECT at, app, country, device, chip, game, said, log FROM bugs ORDER BY rowid DESC LIMIT 50",
  "About ports": "SELECT at, country, kind, port, fork, sent FROM ports ORDER BY rowid DESC LIMIT 100",
};

async function page(db) {
  let html = "<!doctype html><meta charset=utf-8><title>PortKraken numbers</title><style>body{font:14px sans-serif;margin:2em}td,th{border:1px solid #ccc;padding:4px 8px;text-align:left}table{border-collapse:collapse}</style>";
  for (const [title, query] of Object.entries(PAGES)) {
    const { results } = await db.prepare(query).all();
    html += `<h2>${title}</h2>`;
    if (!results.length) { html += "<p>Nothing yet.</p>"; continue; }
    const names = Object.keys(results[0]);
    html += `<table><tr>${names.map((n) => `<th>${escape(n)}</th>`).join("")}</tr>`;
    const cell = (n, v) => (n === "log" && v ? `<details><summary>log</summary><pre>${escape(v)}</pre></details>` : escape(v));
    html += results.map((row) => `<tr>${names.map((n) => `<td>${cell(n, row[n])}</td>`).join("")}</tr>`).join("") + "</table>";
  }
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store" } });
}

/** The browser asks for a name and a password; the name can be anything. */
function allowed(request, key) {
  const [kind, given] = (request.headers.get("authorization") ?? "").split(" ");
  if (!key || kind !== "Basic" || !given) return false;
  try {
    const both = atob(given);
    return both.slice(both.indexOf(":") + 1) === key;
  } catch {
    return false;
  }
}

export default {
  async fetch(request, env) {
    const { pathname, searchParams } = new URL(request.url);
    if (request.method === "POST") {
      const country = request.cf?.country ?? "";
      const about = /^\/ports\/(report|rating|suggestion|bug)$/.exec(pathname)?.[1];
      const take = pathname === "/ping" ? ping : pathname === "/report" ? report : pathname === "/bug" ? bug
        : about ? (sent, from, db) => port(about, sent, from, db) : null;
      if (!take) return new Response("Not found", { status: 404 });
      const sent = await body(request, take === bug ? MOST_BUG : MOST);
      const from = (game) => sender(request, game, env.STATS_KEY);
      const kept = sent !== null && (await take(sent, country, env.DB, from));
      return new Response(null, { status: kept ? 204 : 400 });
    }
    if (request.method === "GET" && pathname === "/chip") return json(await chip(text(searchParams.get("name")), env.DB), 600);
    if (request.method === "GET" && pathname === "/shared.json") return json(await shared(env.DB), 3600, OPEN);
    if (request.method === "GET" && pathname === "/shared.svg") return picture(env.DB);
    if (request.method === "GET" && pathname === "/notice") return notice(env.DB);
    if (request.method === "GET" && pathname === "/fixes") return fixes(env.DB);
    if (request.method === "GET" && pathname === "/") {
      if (!allowed(request, env.STATS_KEY)) {
        return new Response("Password needed", { status: 401, headers: { "www-authenticate": 'Basic realm="PortKraken numbers"' } });
      }
      return page(env.DB);
    }
    return new Response("Not found", { status: 404 });
  },
};
