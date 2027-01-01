#!/usr/bin/env python3
"""Checks that Android can build the name of every test that runs on a device.

Kotlin compiles any name in backticks, but Android's own format holds only letters, digits, spaces and
`$`, `-`, `_`. One comma stops every phone test from building, and a pull request doesn't build them:
the merge queue does, half an hour later.

Run it with `python3 -B scripts/check_device_test_names.py` from the repository root.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
NAME = re.compile(r"\b(?:fun|class|object)\s+`([^`\n]+)`")
# Letters outside ASCII are fine, so this lists what isn't.
UNBUILDABLE = re.compile(r"[\x00-\x1f!-#%-,./:-@\[-^{-\x7f]")


def problems(path: str, source: str) -> list[str]:
    return [
        f'{path}:{source.count(chr(10), 0, name.start()) + 1}: "{name[1]}": '
        f'take out {" ".join(sorted(set(UNBUILDABLE.findall(name[1]))))}'
        for name in NAME.finditer(source)
        if UNBUILDABLE.search(name[1])
    ]


def main() -> int:
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--", "*/src/androidTest*/*.kt", "*/src/androidDeviceTest*/*.kt"],
        cwd=ROOT,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    paths = sorted(filter(None, listed.split("\0")))
    found = [problem for path in paths for problem in problems(path, (ROOT / path).read_text(encoding="utf-8"))]
    print("\n".join(found) or f"Device test names: Android can build all of them, in {len(paths)} files.")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
