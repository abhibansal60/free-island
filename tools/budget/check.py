#!/usr/bin/env python3
"""Fitness functions for the release APK (docs/budget.md). CI fails when the APK size or its permissions differ from
what tools/budget/limits.json stores, so every change to either is an edit a reviewer sees.

Usage: tools/budget/check.py <release.apk>    Env: ANDROID_HOME (for aapt2).
"""
import json
import os
import re
import subprocess
import sys
from pathlib import Path

# The budget itself. Not in limits.json: the ratchet may move there, never past these.
MAX_APK_BYTES = 3_000_000
NEVER = "android.permission.INTERNET"  # docs/adr/0002


def parse_permissions(dump):
    """The requested permissions in `aapt2 dump permissions` output."""
    if not dump.startswith("package: "):
        raise ValueError(f"not aapt2 permission output: {dump[:80]!r}")
    return set(re.findall(r"^uses-permission[\w-]*: name='([^']+)'", dump, re.M))


def violations(size, permissions, limits):
    found = []
    limit = limits["apk_max_bytes"]
    if limit > MAX_APK_BYTES:
        found.append(f"apk_max_bytes {limit:,} is above the {MAX_APK_BYTES:,} byte budget")
    if size > limit:
        found.append(f"APK is {size:,} bytes, {size - limit:,} over the stored limit of {limit:,}")
    elif size != limit:
        # Slack left in the file would let a later change grow back into it without an edit.
        found.append(f"APK shrank to {size:,} bytes: lower apk_max_bytes to {size} to keep the gain")
    if NEVER in permissions:
        found.append(f"{NEVER} is never allowed (docs/adr/0002)")
    stored = set(limits["permissions"])
    for name in sorted(permissions - stored):
        found.append(f"new permission {name}")
    for name in sorted(stored - permissions):
        found.append(f"permission {name} is gone: remove it from the stored list, so it can't come back unnoticed")
    return found


def main(apk):
    limits = json.loads(Path(__file__).with_name("limits.json").read_text())
    tools = Path(os.environ.get("ANDROID_HOME") or Path.home() / ".local/android/sdk") / "build-tools"
    newest = max(tools.iterdir(), key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])
    dump = subprocess.run([newest / "aapt2", "dump", "permissions", apk], capture_output=True, text=True, check=True).stdout
    size = os.path.getsize(apk)
    permissions = parse_permissions(dump)
    print(f"APK {size:,} bytes, stored limit {limits['apk_max_bytes']:,}, budget {MAX_APK_BYTES:,}")
    print("Permissions: " + ", ".join(sorted(permissions)))
    found = violations(size, permissions, limits)
    for v in found:
        print(f"::error::budget: {v}")
    if found:
        print("See docs/budget.md. A deliberate change edits tools/budget/limits.json in the same PR.")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
