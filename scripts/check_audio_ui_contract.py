#!/usr/bin/env python3
"""Fails when a screen builds its own waveform or audio colors instead of using the shared ones.

LogDate once had eight waveforms, three time formats, and a palette per time of day. The shared pieces are
listed in docs/reference/architecture/audio-presentation.md:

- `SoundWaveform`, `SoundScrubber` and `LiveSoundWaveform` draw every recording.
- Audio screens take every color from `MaterialTheme.colorScheme`.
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
)

WAVEFORM = "Draw recordings with SoundWaveform, SoundScrubber or LiveSoundWaveform from client/ui."
COLOR = "Take audio colors from MaterialTheme.colorScheme."

# The shared waveforms, and files with a reason to differ.
WAVEFORM_OWNERS = {
    "client/ui/src/commonMain/kotlin/app/logdate/ui/audio/waveform/SoundWaveform.kt",
    # The watch does not depend on client/ui. It moves to beads in its own change.
    "app/wear/src/main/kotlin/app/logdate/wear/presentation/audio/components/AudioWaveform.kt",
}
COLOR_OWNERS = {
    # An always-on display has to be black with white text.
    "app/wear/src/main/kotlin/app/logdate/wear/v2/ambient/AmbientRecordingFace.kt",
}

AUDIO_FILE = re.compile(r"/audio/|[^/]*(?:Audio|Voice|Recording|Recorder)[^/]*\.kt$")
DRAWS_WAVEFORM = re.compile(r"\bfun\s+\w*(?:Waveform|Scrubber)\w*\s*\(")
DRAWS = re.compile(r"\bCanvas\s*\(|\bdraw(?:Behind|WithCache|WithContent)\b|\.background\s*\(")
FIXED_COLOR = re.compile(r"\bColor\s*\(\s*0x|\bColor\.(?:White|Black|Red|Green|Blue|Yellow|Cyan|Magenta|Gray|DarkGray|LightGray)\b")
COMMENT_OR_STRING = re.compile(r'//[^\n]*|/\*.*?\*/|"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"', re.S)


def blank(match: re.Match[str]) -> str:
    return re.sub(r"[^\n]", " ", match[0])


def body_of(source: str, start: int) -> str:
    """The function that starts at `start`, up to the next declaration at the edge of the file."""
    following = re.compile(r"^(?:@|private |internal |public |fun |class |object |val |const )", re.M).search(source, start + 1)
    return source[start : following.start() if following else len(source)]


def problems(relative: str, text: str) -> list[tuple[int, str]]:
    source = COMMENT_OR_STRING.sub(blank, text)
    if "@Composable" not in source:
        return []
    found = []
    if relative not in WAVEFORM_OWNERS:
        for match in DRAWS_WAVEFORM.finditer(source):
            if DRAWS.search(body_of(source, match.start())):
                found.append((source.count("\n", 0, match.start()) + 1, WAVEFORM))
    if relative not in COLOR_OWNERS and AUDIO_FILE.search(relative):
        found += [(source.count("\n", 0, match.start()) + 1, COLOR) for match in FIXED_COLOR.finditer(source)]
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
        for line, advice in problems(relative, path.read_text(encoding="utf-8")):
            print(f"{relative}:{line}: {advice}", file=sys.stderr)
            failures += 1
    if failures:
        print(f"{failures} places where audio does not use the shared look.", file=sys.stderr)
        return 1
    print("Every audio screen uses the shared waveform and theme colors.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
