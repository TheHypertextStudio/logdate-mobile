"""Redaction: keep stack frames and exception classes, drop everything a person could have written."""

from __future__ import annotations

import re
from typing import List

from .model import MAX_SAMPLE_LINES

# Logcat writes "at a.B.c(B.kt:1)"; Play's reportText writes "at a.B.c (B.kt:1)".
_JAVA_FRAME = re.compile(r"^\s*at [\w$.<>/\-]+ ?\([\w$.<>:\- ]*\)\s*$")
_JAVA_EXCEPTION = re.compile(
    r"^\s*(Caused by:? |Suppressed:? |Exception )?([A-Za-z_$][\w$]*\.)+[A-Za-z_$][\w$]*(Exception|Error|Throwable)\b"
)
_NATIVE_FRAME = re.compile(r"^\s*(native: )?#\d+ +pc (0x)?[0-9a-f]+\s+\S+")
_THREAD_HEADER = re.compile(r'^"([^"]*)"( daemon)?( prio=\d+)? tid=\d+ \w+')
_MONITOR = re.compile(
    r"^\s*- (waiting on|waiting to lock|locked|parking to wait for|sleeping on) <0x[0-9a-f]+>"
)
_APPLE_FRAME = re.compile(r"^\d+\s+\S+\s+0x[0-9a-f]+\s+.+$")
_APPLE_KEEP = re.compile(
    r"^(Exception Type|Exception Codes|Termination Reason|Triggered by Thread|Thread \d+ Crashed)\b"
)


def redact_android(text: str) -> List[str]:
    """Stack frames and exception class names only; ANR dumps keep the main thread."""
    out: List[str] = []
    in_thread = None  # None = not a thread dump section yet
    for raw in text.splitlines():
        line = raw.rstrip()
        header = _THREAD_HEADER.match(line.strip())
        if header:
            in_thread = header.group(1) == "main"
            if in_thread:
                out.append('"main" thread:')
            continue
        if in_thread is False:
            continue
        exception = _JAVA_EXCEPTION.match(line)
        if exception:
            # Keep the class, drop the message: messages can carry user content.
            prefix = exception.group(1) or ""
            rest = line.strip()[len(prefix) :]
            out.append(prefix + rest.split(":", 1)[0].split()[0])
        elif (
            _JAVA_FRAME.match(line) or _NATIVE_FRAME.match(line) or _MONITOR.match(line)
        ):
            out.append(
                line.strip()
                if not line.lstrip().startswith("at ")
                else "  " + line.strip()
            )
        if len(out) >= MAX_SAMPLE_LINES:
            out.append("…")
            break
    return out


def redact_apple(text: str) -> List[str]:
    """Exception summary and frames of the crashed thread only."""
    out: List[str] = []
    crashed = False
    for raw in text.splitlines():
        line = raw.rstrip()
        if _APPLE_KEEP.match(line):
            out.append(
                line
                if not line.startswith("Termination Reason")
                else line.split(",")[0]
            )
            crashed = line.startswith("Thread") and "Crashed" in line
            continue
        if line.startswith("Thread ") and line.rstrip().endswith(":"):
            crashed = False
            continue
        if crashed and _APPLE_FRAME.match(line):
            out.append(re.sub(r"\s+", " ", line))
        if len(out) >= MAX_SAMPLE_LINES:
            out.append("…")
            break
    return out


def apple_signature(lines: List[str]) -> str:
    """Exception type plus the top frames of the crashed thread, without addresses."""
    exception = next((l for l in lines if l.startswith("Exception Type")), "")
    frames = [re.sub(r"0x[0-9a-f]+", "", l) for l in lines if _APPLE_FRAME.match(l)][:4]
    return exception + "|" + "|".join(frames)
