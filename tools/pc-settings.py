#!/usr/bin/env python3
"""Writes app/src/main/assets/pc-settings.json from umu-protonfixes.

    git clone --depth 1 --recurse-submodules https://github.com/Open-Wine-Components/umu-protonfixes DIR
    python3 -I tools/pc-settings.py DIR

Its fixes are Python programs. They are read, never run: only steps that always happen and have plain
values are taken, and only those PortKraken can do. Steps that install something are left out,
and what they would install is noted.
"""
import ast
import configparser
import csv
import json
import os
import re
import subprocess
import sys
from pathlib import Path

STORES = {"gamefixes-steam": "steam", "gamefixes-gog": "gog", "gamefixes-egs": "epic"}
ORDERS = {"NATIVE": "n", "BUILTIN": "b", "NATIVE_BUILTIN": "n,b", "BUILTIN_NATIVE": "b,n", "DISABLED": ""}
# What only Proton, umu, or a desktop's sound system reads.
FOREIGN = re.compile(r"^(PROTON_|UMU_|PULSE_|SDL_|LD_|STEAM_|GST_|WINEDLLOVERRIDES|WINEESYNC|WINEFSYNC|RADV_|__GL|mesa_|MESA_|LC_|LANG$|DXVK_|VKD3D_|WAYLANDDRV|OPENSSL_|AMD_|radeonsi|vk_x11|DOTNET_BUNDLE)")
# What the player would miss, by winetricks' name for it. Fonts and settings are not in here.
PARTS = [(r"dotnet|powershell", "Microsoft's own .NET"), (r"vcrun|mfc|ucrtbase", "Visual C++"), (r"physx", "PhysX"), (r"webview2|ie8", "WebView2"),
         (r"d3d|dx|directplay|directmusic|dm\w+$|dsound|dswave|xact|xaudio|mdx|gmdls", "DirectX"), (r"xliveless", "Games for Windows Live"),
         (r"ubisoftconnect", "Ubisoft Connect"), (r"eossdk", "Epic Online Services")]
# What the app gets from Microsoft itself. One package holds every Visual C++ since 2015.
READY = set(json.loads((Path(__file__).resolve().parent.parent / "app/src/main/assets/pc-parts.json").read_text())["parts"])
SAME = {f"vcrun{year}": "vcrun14" for year in (2015, 2017, 2019, 2022, 2026)}
# What the scripts leave out, found on a tablet: Proton brings its own .NET.
ALSO = {"steam:1361510": ["mono"]}
# Ways around an anti-cheat.
CHEAT = re.compile(r"eac|battleye|_be\b", re.I)
# The WINE_ variables the engine reads.
ENGINE = {"WINE_CPU_TOPOLOGY", "WINE_LARGE_ADDRESS_AWARE", "WINE_SIMULATE_WRITECOPY", "WINE_SIMULATE_ASYNC_READ",
          "WINE_KERNEL_STACK_SIZE", "WINE_HIDE_NVIDIA_GPU", "WINE_HIDE_AMD_GPU", "WINE_HIDE_INTEL_GPU", "WINE_LOGICAL_CPUS_AS_CORES",
          "WINE_RAM_REPORTING_BIAS", "WINE_DISABLE_HARDWARE_SCHEDULING", "WINE_CENTER_DISPLAY_MODES"}
EXE = re.compile(r"^[\w .()&'+/-]+\.exe$", re.I)


def text(node):
    if isinstance(node, ast.Constant) and isinstance(node.value, (str, int)) and not isinstance(node.value, bool):
        return str(node.value)
    return None


def steps(body, functions, depth=0):
    """The calls that always happen, in order, following the module's own functions."""
    for line in body:
        if isinstance(line, ast.Return):
            return
        if isinstance(line, ast.If) and any(isinstance(x, ast.Return) for x in ast.walk(line)):
            return  # What follows depends on something.
        if not (isinstance(line, ast.Expr) and isinstance(line.value, ast.Call)):
            continue
        call = line.value
        if isinstance(call.func, ast.Name) and call.func.id in functions and not call.args and depth < 3:
            yield from steps(functions[call.func.id].body, functions, depth + 1)
        elif isinstance(call.func, ast.Attribute) and isinstance(call.func.value, ast.Name) and call.func.value.id == "util":
            yield call.func.attr, call.args


def read(path):
    tree = ast.parse(path.read_text(encoding="utf-8"))
    functions = {f.name: f for f in tree.body if isinstance(f, ast.FunctionDef)}
    out = {"args": [], "env": {}, "dlls": {}, "registry": {}, "ini": []}
    installs = False
    parts = []
    install = []
    if "main" not in functions:
        return None
    for name, nodes in steps(functions["main"].body, functions):
        values = [text(n) for n in nodes]
        if name == "protontricks":
            installs = True
            verb = SAME.get(values[0], values[0])
            if verb and re.match(r"dotnet|xna", verb):
                # The open one comes first; XNA is part of it.
                install.append("mono")
                if verb.startswith("xna"):
                    continue
            if verb in READY:
                install.append(verb)
            else:
                parts += [p for rule, p in PARTS if verb and re.match(rule, verb)][:1]
        elif name == "winedll_override" and values[0] and isinstance(nodes[1], ast.Attribute):
            out["dlls"][values[0].lstrip("*").lower().removesuffix(".dll")] = ORDERS[nodes[1].attr]
        elif None in values or not values and name not in ("disable_fsync",):
            continue
        elif name == "append_argument":
            out["args"].append(values[0])
        elif name == "set_environment":
            if not FOREIGN.match(values[0]) and (not values[0].startswith("WINE") or values[0] in ENGINE):
                out["env"][values[0]] = values[1]
        elif name == "replace_command" and len(values) == 2:
            old, new = values[0].replace("\\.", "."), values[1]
            if EXE.match(old) and EXE.match(new):
                out.setdefault("program", {})[old] = new
        elif name == "disable_fsync":
            out["sync"] = "wineserver"
        elif name == "set_cpu_topology_limit" and int(values[0]) < 8:
            out["cores"] = int(values[0])
        elif name == "regedit_add" and len(values) == 4 and values[2] in ("REG_SZ", "REG_DWORD") and "winebus" not in values[0]:
            value = values[3] if values[2] == "REG_SZ" else "dword:%08x" % int(values[3], 0)
            out["registry"].setdefault(values[0], {})[values[1]] = value
        elif name == "set_ini_options" and len(values) in (2, 3):
            ini = configparser.ConfigParser(strict=False, interpolation=None)
            ini.optionxform = str
            ini.read_string(re.sub(r"(?m)^[ \t]+", "", values[0]))
            for section in ini.sections():
                out["ini"].append({"path": "${install}/" + values[1], "section": section, "values": dict(ini[section])})
    if installs:
        # Without what would have been installed, "only the game's own" could leave it with none.
        out["dlls"] = {k: v for k, v in out["dlls"].items() if v != "n"}
    out["args"] = " ".join(out["args"])
    out["parts"] = list(dict.fromkeys(parts))
    out["install"] = list(dict.fromkeys(install))
    if CHEAT.search(out["args"]) or CHEAT.search(" ".join(out.get("program", {}).values())):
        return None
    return {k: v for k, v in out.items() if v}


def title(path):
    first = (ast.get_docstring(ast.parse(path.read_text(encoding="utf-8"))) or "").split("\n")[0]
    return re.sub(r"^(game ?fix(?:es)?|fix(es)?|protonfix)( for)?:?\s*", "", first.strip().strip('"'), flags=re.I).strip()


def main():
    root = Path(sys.argv[1]).resolve()
    # GOG's and Epic's fixes are named by umu's own number for a game; this table has the stores'.
    numbers = {}
    with open(root / "umu-database.csv", encoding="utf-8", newline="") as table:
        for row in csv.reader(table):
            store = {"gog": "gog", "egs": "epic"}.get(row[1].strip()) if len(row) > 3 else None
            if store and row[2].strip().lower() not in ("", "none"):
                numbers.setdefault((store, row[3].strip()), []).append(row[2].strip())
    games = {}
    for folder, store in STORES.items():
        for path in sorted((root / folder).glob("*.py")):
            real = path.resolve()
            if path.stem in ("__init__", "default") or not real.is_relative_to(root):
                continue
            fix = read(real)
            if fix:
                games.setdefault(real, {"ids": [], "game": title(real), **fix})["ids"].extend(
                    [f"steam:{path.stem}"] if store == "steam" else [f"{store}:{n}" for n in numbers.get((store, path.stem), [])])
    games = {k: {**g, "ids": list(dict.fromkeys(g["ids"]))} for k, g in games.items() if g["ids"]}
    for g in games.values():
        more = [p for i in g["ids"] for p in ALSO.get(i, [])]
        if more:
            g["install"] = list(dict.fromkeys(g.get("install", []) + more))
    commit = subprocess.run(["git", "-C", str(root), "rev-parse", "--short", "HEAD"], capture_output=True, text=True).stdout.strip()
    lines = ",\n".join("    " + json.dumps(g, ensure_ascii=False) for g in sorted(games.values(), key=lambda g: g["game"].lower()))
    source = f"umu-protonfixes {commit} (https://github.com/Open-Wine-Components/umu-protonfixes, BSD-2-Clause)"
    target = Path(__file__).resolve().parent.parent / "app/src/main/assets/pc-settings.json"
    target.write_text(f'{{\n  "from": {json.dumps(source)},\n  "games": [\n{lines}\n  ]\n}}\n', encoding="utf-8")
    print(f"{len(games)} games, {sum(len(g['ids']) for g in games.values())} store entries")


main()
