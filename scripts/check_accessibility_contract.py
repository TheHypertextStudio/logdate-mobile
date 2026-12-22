#!/usr/bin/env python3
"""Fails when a control on screen can't be understood by someone using a screen reader.

The rules cover what review keeps missing, and each names the shared piece that already does it right:

- A tappable surface says that it is a button: `Modifier.clickableButton`, or `clickable` with a `role`.
- A checkbox belongs to its label: `LabeledCheckbox`, or a row that toggles it.
- A slider has a name and says real units: `Modifier.sliderValue`, or `PlaybackSlider` for recordings.
"""

from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

PATHSPECS = (
    ":(glob)app/**/*.kt",
    ":(glob)client/**/*.kt",
    ":(glob,exclude)**/build/**",
    ":(glob,exclude)**/src/*Test/**",
    ":(glob,exclude)**/src/test/**",
    # Home screen widgets use Glance, whose clickable has no role to set.
    ":(glob,exclude)client/feature/android-widgets/**",
)

CLICKABLE = "Use Modifier.clickableButton, or give clickable a role, so a screen reader says it is a button."
CHECKBOX = "Use LabeledCheckbox, or onCheckedChange = null in a toggleable row, so the box and its label are one control."
SLIDER = "Name the slider and say its value in real units with Modifier.sliderValue, or use PlaybackSlider."

RULES = (
    (re.compile(r"\.(?:combinedClickable|clickable)\s*(?=[({])"), re.compile(r"\brole\s*="), CLICKABLE),
    (re.compile(r"(?<![\w.])Checkbox\s*(?=\()"), re.compile(r"onCheckedChange\s*=\s*null"), CHECKBOX),
    (re.compile(r"(?<![\w.])Slider\s*(?=\()"), re.compile(r"sliderValue|playbackPosition|contentDescription"), SLIDER),
)

# The shared pieces themselves.
OWNERS = {
    CLICKABLE: {"AccessibilityModifiers.kt"},
    SLIDER: {"PlaybackSlider.kt"},
}

COMMENT_OR_STRING = re.compile(r'//[^\n]*|/\*.*?\*/|"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"', re.S)


def blank(match: re.Match[str]) -> str:
    return re.sub(r"[^\n]", " ", match[0])


def call_text(source: str, start: int) -> str:
    """The arguments of the call that opens at `start`, including nested calls."""
    pairs = {"(": ")", "{": "}"}
    if source[start] == "{":
        return ""
    depth = 0
    for index in range(start, len(source)):
        if source[index] in pairs:
            depth += 1
        elif source[index] in pairs.values():
            depth -= 1
            if depth == 0:
                return source[start : index + 1]
    return source[start:]


def problems(name: str, text: str) -> list[tuple[int, str]]:
    source = COMMENT_OR_STRING.sub(blank, text)
    found = []
    for call, required, advice in RULES:
        if name in OWNERS.get(advice, ()):
            continue
        for match in call.finditer(source):
            if source[: match.start()].endswith("fun "):
                continue
            if required.search(call_text(source, match.end())):
                continue
            found.append((source.count("\n", 0, match.start()) + 1, advice))
    return sorted(found)


def main() -> int:
    root = Path(__file__).resolve().parent.parent
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", *PATHSPECS],
        cwd=root,
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    failures = 0
    for relative in filter(None, listed.split("\0")):
        path = root / relative
        if not path.exists():
            continue
        for line, advice in problems(path.name, path.read_text(encoding="utf-8")):
            print(f"{relative}:{line}: {advice}", file=sys.stderr)
            failures += 1
    if failures:
        print(f"{failures} controls a screen reader can't explain.", file=sys.stderr)
        return 1
    print("Every tappable surface, checkbox and slider explains itself to a screen reader.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
