#!/usr/bin/env bash
# Publishes site/ and the screenshots to the gh-pages branch, as one commit on top of it.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'git worktree remove --force "$work/pages" 2>/dev/null || true; rm -rf "$work"' EXIT
git fetch -q origin gh-pages
git worktree add -q --detach "$work/pages" origin/gh-pages
git -C "$work/pages" rm -rq .
cp -R site/. "$work/pages/"
mkdir -p "$work/pages/img"
cp docs/screenshots/*.jpg "$work/pages/img/"
cp app/src/main/assets/extra-ports.json "$work/pages/ports.json"
touch "$work/pages/.nojekyll"
git -C "$work/pages" add -A
git -C "$work/pages" commit -qF - <<MSG
${1:-Update the website}
MSG
git -C "$work/pages" push origin HEAD:gh-pages
