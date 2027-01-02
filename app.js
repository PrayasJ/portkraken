// The key at the top turns the page from black and purple to light gray and back.
const root = document.documentElement, key = document.getElementById("theme");
function show(theme) {
  root.dataset.theme = theme;
  const light = theme === "light";
  key.textContent = light ? "Black and purple" : "Light gray";
  document.querySelector('meta[name="theme-color"]').content = light ? "#D9D8DF" : "#000000";
}
key.addEventListener("click", () => {
  const theme = root.dataset.theme === "light" ? "dark" : "light";
  try { localStorage.theme = theme; } catch (e) {}
  show(theme);
});
show(root.dataset.theme);

// What the app's players agreed to share (stats/worker.js). With nothing to say yet, the section says that.
const SHARED = "https://portkraken-stats.portkraken.workers.dev/shared.json";
fetch(SHARED).then((r) => r.ok ? r.json() : []).then((all) => {
  const games = new Map();
  for (const s of all) if (s.game && !games.has(s.id)) games.set(s.id, s);
  if (!games.size) return;
  const section = document.getElementById("worked");
  for (const s of [...games.values()].slice(0, 9)) {
    const item = document.createElement("li");
    const set = [`Adreno ${s.gpu}`, s.height ? `${s.height}p` : "", s.limit > 0 ? `${s.limit} fps limit` : "", s.sharp ? "sharp" : ""];
    // Names come from players' reports: shown as text, never as markup.
    for (const [tag, text] of [["b", s.game], ["span", set.filter(Boolean).join(" · ")], ["strong", s.fps ? `${s.fps} fps` : ""]]) {
      const part = document.createElement(tag);
      part.textContent = text;
      item.append(part);
    }
    section.querySelector("ul").append(item);
  }
  section.querySelector(".empty").hidden = true;
}).catch(() => {});

const still = matchMedia("(prefers-reduced-motion: reduce)").matches;

// Things rise into place as they are scrolled to, and the numbers count up.
const seen = new IntersectionObserver((entries) => entries.forEach((e) => {
  if (!e.isIntersecting) return;
  seen.unobserve(e.target);
  e.target.classList.add("in");
  if (!still) e.target.querySelectorAll("[data-count]").forEach(count);
}), { threshold: 0.12 });
document.querySelectorAll(".reveal").forEach((el) => seen.observe(el));

function count(el) {
  const end = Number(el.dataset.count), start = performance.now();
  requestAnimationFrame(function step(now) {
    const t = Math.min(1, (now - start) / 1200);
    el.textContent = Math.round(end * (1 - (1 - t) ** 3)) + (el.dataset.more || "");
    if (t < 1) requestAnimationFrame(step);
  });
}

// The headline's words take turns.
const word = document.querySelector(".word");
const words = ["native ports", "Steam games", "GOG games", "Epic games", "Amazon games"];
let at = 0;
if (!still) setInterval(() => {
  word.classList.add("out");
  setTimeout(() => { word.textContent = words[at = (at + 1) % words.length]; word.classList.remove("out"); }, 300);
}, 2600);

// The gallery: a tab shows its screen, and they move on by themselves until one is pressed.
const tabs = [...document.querySelectorAll('[role="tab"]')], big = document.querySelector(".big img");
let turning;
function pick(tab) {
  tabs.forEach((t) => t.setAttribute("aria-selected", t === tab));
  big.classList.add("out");
  const next = new Image();
  next.onload = () => { big.src = next.src; big.alt = tab.dataset.alt; big.classList.remove("out"); };
  next.src = `img/${tab.dataset.n}.jpg`;
}
tabs.forEach((tab) => tab.addEventListener("click", () => { clearInterval(turning); pick(tab); }));
if (!still) turning = setInterval(() => pick(tabs[(tabs.findIndex((t) => t.getAttribute("aria-selected") === "true") + 1) % tabs.length]), 4000);

// Screenshots lean towards the pointer.
if (!still && matchMedia("(hover: hover)").matches) document.querySelectorAll(".tilt").forEach((el) => {
  el.addEventListener("pointermove", (e) => {
    const r = el.getBoundingClientRect();
    el.style.setProperty("--ry", `${((e.clientX - r.left) / r.width - 0.5) * 7}deg`);
    el.style.setProperty("--rx", `${(0.5 - (e.clientY - r.top) / r.height) * 7}deg`);
  });
  el.addEventListener("pointerleave", () => { el.style.removeProperty("--rx"); el.style.removeProperty("--ry"); });
});
