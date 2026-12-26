#!/usr/bin/env python3
"""Writes app/src/main/assets/pc-anticheat.json from Are We Anti-Cheat Yet.

    python3 -I tools/pc-anticheat.py games.json     (the file from their repository)

Takes the games whose anti-cheat keeps them from online play under Wine. Easy Anti-Cheat and BattlEye
count in every case: where they work on Linux, it is with a part made for PCs that isn't there on Android.
"""
import json
import sys
from pathlib import Path

LINUX_ONLY = {"Easy Anti-Cheat", "BattlEye"}

games = []
for g in json.loads(Path(sys.argv[1]).read_text(encoding="utf-8")):
    by = [a for a in g["anticheats"] if a]
    if not by or g["status"] not in ("Broken", "Denied", "Planned") and not LINUX_ONLY & set(by):
        continue
    entry = {"name": g["name"], "by": by}
    steam = str(g.get("storeIds", {}).get("steam", ""))
    if steam.isdigit():
        entry["steam"] = int(steam)
    games.append(entry)
source = "Are We Anti-Cheat Yet (https://github.com/AreWeAntiCheatYet/AreWeAntiCheatYet, MIT)"
lines = ",\n".join("    " + json.dumps(g, ensure_ascii=False) for g in sorted(games, key=lambda g: g["name"].lower()))
target = Path(__file__).resolve().parent.parent / "app/src/main/assets/pc-anticheat.json"
target.write_text(f'{{\n  "from": {json.dumps(source)},\n  "games": [\n{lines}\n  ]\n}}\n', encoding="utf-8")
print(len(games), "games")
