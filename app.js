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
