#!/usr/bin/env python3
"""Checks that every persisted collection in the apps states how large it can grow.

A store that keeps a list or map, re-encodes all of it, and writes it back on every change costs
memory and garbage collection in proportion to its size on every write. Left unbounded, one such
store ran the Android app out of memory and froze it in the background (PR 391). This check finds
source files that encode a collection and write it to storage, and fails until each one is listed in
config/persistence/bounded-stores.txt with the bound that keeps it small.

Run it with `python3 -B scripts/check_persistence_budgets.py` from the repository root.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
STORES = ROOT / "config/persistence/bounded-stores.txt"

ENCODES = re.compile(r"encodeToString\(|encodeToByteArray\(")
WRITES = re.compile(
    r"putString(OrThrow)?\(|updateStringsOrThrow|compareAndSetStringsOrThrow|storage\.write\(|"
    r"writeText\(|writeBytes\(|\.sink\("
)
COLLECTIONS = re.compile(
    r"\b(List|Map|Set)<|ListSerializer|MapSerializer|SetSerializer|\blistOf\(|\bmapOf\("
)
SKIP = re.compile(
    r"/build/|/src/\w*[Tt]est\w*/|/src/test/|/androidTest/|client/screenshot-scenes/"
)


def sources() -> list[str]:
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--", "app/*.kt", "client/*.kt", "shared/*.kt"],
        cwd=ROOT,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    return sorted(path for path in listed.split("\0") if path and not SKIP.search(path))


def entries(path: Path) -> dict[str, str]:
    """Reads `<path> | <bound>` lines; blank lines and # comments are ignored."""
    found: dict[str, str] = {}
    for number, line in enumerate(
        path.read_text(encoding="utf-8").splitlines(), start=1
    ):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        key, separator, reason = line.partition("|")
        if not separator or not reason.strip():
            raise SystemExit(
                f"{path.relative_to(ROOT)}:{number}: write `<path> | <bound>`"
            )
        found[key.strip()] = reason.strip()
    return found


def main() -> int:
    stores = entries(STORES)
    problems: list[str] = []
    seen_stores: set[str] = set()
    for relative in sources():
        text = (ROOT / relative).read_text(encoding="utf-8")
        if ENCODES.search(text) and WRITES.search(text) and COLLECTIONS.search(text):
            seen_stores.add(relative)
            if relative not in stores:
                problems.append(
                    f"{relative}: persists an encoded collection. Bound it (entry count and bytes), then add it to "
                    f"{STORES.relative_to(ROOT)} with that bound."
                )
    problems += [
        f"{STORES.relative_to(ROOT)}: {entry} no longer persists a collection; remove it."
        for entry in sorted(set(stores) - seen_stores)
    ]
    if problems:
        print("Persistence budget check failed:", file=sys.stderr)
        for problem in problems:
            print(f"  {problem}", file=sys.stderr)
        return 1
    print(
        f"Persistence budgets: all {len(seen_stores)} stores that persist a collection state their bound."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
