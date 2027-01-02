// The key at the top turns the page and its pictures from black and purple to light gray and back.
const root = document.documentElement, key = document.getElementById("theme");
function show(theme) {
  root.dataset.theme = theme;
  const light = theme === "light";
  key.textContent = light ? "Black and purple" : "Light gray";
  document.querySelector('meta[name="theme-color"]').content = light ? "#D9D8DF" : "#000000";
  for (const img of document.querySelectorAll("[data-shot]")) img.src = `img/${img.dataset.shot}${light ? "-light" : ""}.jpg`;
}
key.addEventListener("click", () => {
  const theme = root.dataset.theme === "light" ? "dark" : "light";
  try { localStorage.theme = theme; } catch (e) {}
  show(theme);
});
key.removeAttribute("aria-pressed");
show(root.dataset.theme);

// What the app's players agreed to share (stats/worker.js). The section stays away when there is nothing to say.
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
  section.hidden = false;
}).catch(() => {});
