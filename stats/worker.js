// PortKraken's install counts and play reports, on a Cloudflare Worker with a D1 database. See README.md.
// No IP address is kept: Cloudflare says which country a request came from, and only that is stored.

const MOST = 4096;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const GAME = /^(steam|gog|epic):[0-9A-Za-z_-]{1,64}$/;

const text = (v, most = 80) => (typeof v === "string" ? v.slice(0, most) : "");
const number = (v, low, high) => (Number.isFinite(v) && v >= low && v <= high ? v : null);

async function body(request) {
  const read = await request.text();
  if (read.length > MOST) return null;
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

async function report(sent, country, db) {
  const fps = number(sent.fps, 1, 240);
  const seconds = number(sent.seconds, 1, 604800);
  if (!GAME.test(sent.id) || fps === null || seconds === null) return false;
  await db.prepare(
    `INSERT INTO reports (at, app, country, device, chip, android, memory, gpu, game, title, height, lim, details, sharp, generate, fps, slow, heat, seconds)
     VALUES (date('now'), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).bind(
    text(sent.app, 40), country, text(sent.device), text(sent.chip), number(sent.android, 1, 99), number(sent.memory, 0, 256),
    number(sent.gpu, 0, 9999), sent.id, text(sent.title, 120), number(sent.height, 0, 4320), number(sent.limit, -1, 240),
    number(sent.details, -1, 10), sent.sharp ? 1 : 0, sent.generate ? 1 : 0, fps, number(sent.slowFps, 0, 240),
    number(sent.heat, 0, 150), seconds,
  ).run();
  return true;
}

const escape = (v) => String(v ?? "").replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);

const PAGES = {
  "Installs": "SELECT count(*) AS installs, sum(last >= date('now', '-7 days')) AS seen_this_week, sum(first >= date('now', '-7 days')) AS new_this_week FROM installs",
  "By country": "SELECT country, count(*) AS installs FROM installs GROUP BY country ORDER BY installs DESC LIMIT 60",
  "By version": "SELECT app, count(*) AS installs FROM installs GROUP BY app ORDER BY installs DESC LIMIT 30",
  "By graphics chip": "SELECT chip, count(*) AS installs FROM installs GROUP BY chip ORDER BY installs DESC LIMIT 60",
  "By device": "SELECT device, count(*) AS installs FROM installs GROUP BY device ORDER BY installs DESC LIMIT 60",
  "Games reported": "SELECT title, chip, count(*) AS reports, round(avg(fps)) AS fps FROM reports GROUP BY game, chip ORDER BY reports DESC LIMIT 100",
  "Latest reports": "SELECT at, country, chip, title, height, fps, slow, seconds / 60 AS minutes FROM reports ORDER BY rowid DESC LIMIT 100",
};

async function page(db) {
  let html = "<!doctype html><meta charset=utf-8><title>PortKraken numbers</title><style>body{font:14px sans-serif;margin:2em}td,th{border:1px solid #ccc;padding:4px 8px;text-align:left}table{border-collapse:collapse}</style>";
  for (const [title, query] of Object.entries(PAGES)) {
    const { results } = await db.prepare(query).all();
    html += `<h2>${title}</h2>`;
    if (!results.length) { html += "<p>Nothing yet.</p>"; continue; }
    const names = Object.keys(results[0]);
    html += `<table><tr>${names.map((n) => `<th>${escape(n)}</th>`).join("")}</tr>`;
    html += results.map((row) => `<tr>${names.map((n) => `<td>${escape(row[n])}</td>`).join("")}</tr>`).join("") + "</table>";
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
    const { pathname } = new URL(request.url);
    if (request.method === "POST" && (pathname === "/ping" || pathname === "/report")) {
      const sent = await body(request);
      const country = request.cf?.country ?? "";
      const kept = sent !== null && (await (pathname === "/ping" ? ping : report)(sent, country, env.DB));
      return new Response(null, { status: kept ? 204 : 400 });
    }
    if (request.method === "GET" && pathname === "/") {
      if (!allowed(request, env.STATS_KEY)) {
        return new Response("Password needed", { status: 401, headers: { "www-authenticate": 'Basic realm="PortKraken numbers"' } });
      }
      return page(env.DB);
    }
    return new Response("Not found", { status: 404 });
  },
};
