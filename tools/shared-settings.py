#!/usr/bin/env python3
"""Adds the settings a player sent in an issue to pc-shared.json.

The issue's text comes in the variable BODY and is only ever read as data: one JSON object in a ``` block, of which
nothing but the known fields with sensible values is kept. Used by .github/workflows/shared-settings.yml once the
maintainer gave the issue the label "settings-ok".
"""
import json
import os
import re
import sys

LIMITS = {0, -1, 30, 45, 60, 90, 120}


def number(value, low, high):
    if isinstance(value, bool) or not isinstance(value, int) or not low <= value <= high:
        raise ValueError("a number is out of range")
    return value


def read(body):
    found = re.search(r"```(?:json)?\s*(\{.*?\})\s*```", body or "", re.S)
    if not found or len(found.group(1)) > 2000:
        raise ValueError("no settings in it")
    raw = json.loads(found.group(1))
    if not re.fullmatch(r"(steam|gog|epic):[0-9A-Za-z_-]{1,64}", str(raw.get("id"))):
        raise ValueError("not a game of a store")
    one = {"id": raw["id"], "game": re.sub(r"[\x00-\x1f]", " ", str(raw.get("game", "")))[:120], "gpu": number(raw.get("gpu"), 100, 9999)}
    height = number(raw.get("height", 0), 0, 4320)
    if 0 < height < 360:
        raise ValueError("a number is out of range")
    limit = number(raw.get("limit", 0), -1, 120)
    if limit not in LIMITS:
        raise ValueError("not a limit")
    one.update(height=height, limit=limit, details=number(raw.get("details", -1), -1, 2), sharp=raw.get("sharp", True) is True,
               generate=raw.get("generate", False) is True, fps=number(raw.get("fps", 0), 0, 240))
    return one


def add(everything, one):
    """One for each game and chip: the newest."""
    rest = [e for e in everything if (e["id"], e["gpu"]) != (one["id"], one["gpu"])]
    return sorted(rest + [one], key=lambda e: (e["game"].lower(), e["id"], e["gpu"]))


if __name__ == "__main__":
    path = sys.argv[1]
    with open(path, encoding="utf-8") as f:
        everything = json.load(f)
    try:
        everything = add(everything, read(os.environ.get("BODY", "")))
    except ValueError as e:
        sys.exit(f"Not added: {e}")
    with open(path, "w", encoding="utf-8") as f:
        f.write("[\n" + ",\n".join("  " + json.dumps(e, ensure_ascii=False) for e in everything) + "\n]\n")
