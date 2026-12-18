#!/usr/bin/env python3
"""Fails if any locale in src/ui.js lacks a data-t key used in src/screenshots.html (or has a stale one)."""
import re, sys
from pathlib import Path
src = Path(__file__).parent / "src"
keys = set(re.findall(r'data-t="(\w+)"', (src / "screenshots.html").read_text()))
blocks = re.split(r"^(\w+): \{$", (src / "ui.js").read_text(), flags=re.M)[1:]
bad = 0
for lang, body in zip(blocks[::2], blocks[1::2]):
    have = set(re.findall(r"(?:^|[\s,])(\w+): '", body))
    for k in sorted(keys - have): print(f"{lang}: missing {k}"); bad = 1
    for k in sorted(have - keys): print(f"{lang}: unused {k}"); bad = 1
print(f"{len(blocks)//2} locales x {len(keys)} keys", "FAIL" if bad else "ok")
sys.exit(bad)
