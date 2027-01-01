#!/usr/bin/env python3
"""Writes app/src/main/assets/pc-settings-proton.json from Valve's Proton.

    python3 -I tools/proton-settings.py PROTON_SCRIPT COMMIT

PROTON_SCRIPT is the file `proton` from https://github.com/ValveSoftware/Proton. It is read, never run.
Only its lists of games that the engine can act on are taken: the ways of handing out memory, the older
way for threads to wait, and the number of cores. Lists about AMD and NVIDIA graphics don't apply here.
"""
import ast
import json
import re
import sys
from pathlib import Path

ENV = {"heapdelayfree": "WINE_HEAP_DELAY_FREE", "heapzeromemory": "WINE_HEAP_ZERO_MEMORY", "heaptopdown": "WINE_HEAP_TOP_DOWN"}
OLD_WAITING = {"nofsync", "noesync"}


def main():
    text = Path(sys.argv[1]).read_text(encoding="utf-8")
    tree = ast.parse(text)
    lines = text.splitlines()
    games = {}

    def game(node):
        appid = node.value
        name = re.search(r"#\s*(.*?)\s*$", lines[node.lineno - 1])
        return games.setdefault(appid, {"ids": [f"steam:{appid}"], "game": name.group(1) if name else ""})

    for top in tree.body:
        if isinstance(top, ast.FunctionDef) and top.name == "default_compat_config":
            for node in ast.walk(top):
                if not (isinstance(node, ast.If) and isinstance(node.test, ast.Compare) and isinstance(node.test.comparators[0], ast.List)):
                    continue
                # Only what is added whatever the computer is.
                flags = {s.value.args[0].value for s in node.body
                         if isinstance(s, ast.Expr) and isinstance(s.value, ast.Call) and getattr(s.value.func, "attr", "") == "add"}
                for appid in node.test.comparators[0].elts:
                    for flag in flags:
                        if flag in ENV:
                            game(appid).setdefault("env", {})[ENV[flag]] = "1"
                        elif flag in OLD_WAITING:
                            game(appid)["sync"] = "wineserver"
        if isinstance(top, ast.Assign) and getattr(top.targets[0], "id", "") == "default_cpu_limit":
            for appid, cores in zip(top.value.keys, top.value.values):
                if cores.value.isdigit():
                    game(appid)["cores"] = int(cores.value)

    rows = ",\n".join("    " + json.dumps(g, ensure_ascii=False) for g in sorted(games.values(), key=lambda g: g["game"].lower()))
    source = f"Proton {sys.argv[2][:7]} (https://github.com/ValveSoftware/Proton, BSD-3-Clause)"
    target = Path(__file__).resolve().parent.parent / "app/src/main/assets/pc-settings-proton.json"
    target.write_text(f'{{\n  "from": {json.dumps(source)},\n  "games": [\n{rows}\n  ]\n}}\n', encoding="utf-8")
    print(f"{len(games)} games")


main()
