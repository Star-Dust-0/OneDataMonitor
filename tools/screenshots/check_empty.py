#!/usr/bin/env python3
"""Fails when a theme produced no screen text at all.

A screencap can succeed while the picture is blank. capture.py saves every frame next to
its uiautomator tree (evidence/ui-<frame>.txt); this reads those trees and reports, per
theme, how many labels the screen frames had. Usage: check_empty.py [evidence dir]
"""
import glob
import os
import re
import sys

OUT = sys.argv[1] if len(sys.argv) > 1 else "evidence"
empty = []
for mode in ("light", "dark"):
    files = sorted(glob.glob(os.path.join(OUT, f"ui-screen-*-{mode}*.txt")))
    total = 0
    for path in files:
        m = re.search(r"^labels=(\d+)$", open(path, errors="replace").read(), re.M)
        n = int(m.group(1)) if m else 0
        total += n
        print(f"{os.path.basename(path)}: labels={n}")
    print(mode, "screens", len(files), "labels", total)
    if files and total == 0:
        empty.append(mode)
if empty:
    print("::error::no screen text was captured in: " + ", ".join(empty))
    sys.exit(1)
print("every theme captured at least some screen text")
