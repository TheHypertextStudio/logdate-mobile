#!/usr/bin/env python3
"""Checks that app text never uses a phrase LogDate does not use.

LogDate keeps memories, entries, journals and a timeline. There is no such thing as "a log" in it,
so text like "Search your log" names something people cannot find. Add a phrase here, with what to
say instead, when one is ruled out.

Run it with `python3 -B scripts/check_app_wording.py` from the repository root.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

BANNED = [
    (
        re.compile(r"\b(?:a|the|your|my|our|this|personal|memory)\s+logs?\b", re.IGNORECASE),
        'say "memories", "timeline", "journal" or "entries"; LogDate has no "log"',
    ),
    (
        re.compile(r"\bvoice\s+(?:note|memo)s?\b", re.IGNORECASE),
        'say "audio note"; a recording can hold music, rain or a whole room',
    ),
]
# The watch still says "voice note". It changes together with its waveform.
VOICE_NOTE_FILES = "app/wear/"
TEXT = re.compile(r"<(string|item)\b[^>]*>(.*?)</\1>", re.DOTALL)


def problems(path: str, source: str) -> list[str]:
    found = []
    for text in TEXT.finditer(source):
        for phrase, advice in BANNED:
            if "audio note" in advice and path.startswith(VOICE_NOTE_FILES):
                continue
            match = phrase.search(" ".join(text[2].split()))
            if match:
                line = source.count("\n", 0, text.start(2)) + 1
                found.append(f'{path}:{line}: "{match[0]}": {advice}')
    return found


def main() -> int:
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--", "*/values*/*.xml"],
        cwd=ROOT,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    found = [
        problem
        for path in sorted(filter(None, listed.split("\0")))
        for problem in problems(path, (ROOT / path).read_text(encoding="utf-8"))
    ]
    print("\n".join(found) or "App wording: no banned phrases.")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
