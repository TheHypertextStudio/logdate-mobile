#!/usr/bin/env python3

"""Allow Android device work, but erase app data only on emulators and listed test devices."""

import json
import os
import re
import shlex
import sys
from pathlib import Path


GRADLE_BASENAMES = {"gradle", "gradlew"}
SHELL_BASENAMES = {"sh", "bash", "zsh"}
CONNECTED_TEST_TASK = re.compile(r"(^|:)connected[\w-]*AndroidTest$")
UNINSTALL_TASK = re.compile(r"(^|:)uninstall[A-Z][\w-]*$")
SEPARATORS = {"\n", ";", "&&", "||", "|", "&", "(", ")"}
TEST_DEVICES_VARIABLE = "LOGDATE_TEST_DEVICE_SERIALS"
EMULATOR_SERIAL = re.compile(r"emulator-[0-9]+")
# Commands that erase installed apps or their data. Other device commands are allowed anywhere.
WIPE = re.compile(
    r"\buninstall\b|\b(pm|cmd\s+package)\s+clear\b|\brm\b[^;|&]*(logdate|/data/(data|user))",
    re.IGNORECASE,
)
WIPE_REASON = (
    "This command can erase an installed app or its data. Run it only against an emulator or a "
    f"device listed in {TEST_DEVICES_VARIABLE} (for example the sacrificial test phone), selected "
    "with adb -s <serial> or ANDROID_SERIAL. A personal phone may hold a real journal."
)
HEREDOC = re.compile(
    r"(?m)^(?P<header>[^\n]*?)<<(?P<tabs>-?)[ \t]*"
    r"(?P<delimiter>'[^'\n]+'|\"[^\"\n]+\"|[A-Za-z_][\w]*)[^\n]*\n"
)


def emit_deny(reason: str) -> int:
    print(json.dumps({
        "hookSpecificOutput": {
            "hookEventName": "PreToolUse",
            "permissionDecision": "deny",
            "permissionDecisionReason": reason,
        },
        "systemMessage": reason,
    }))
    return 0


def tokenize(command: str) -> list[str]:
    lexer = shlex.shlex(command, posix=True, punctuation_chars=";&|()<>\n")
    lexer.whitespace = " \t\r"
    lexer.whitespace_split = True
    lexer.commenters = "#"
    tokens: list[str] = []
    for token in lexer:
        if "\n" in token and set(token) <= set("\n;&|()"):
            tokens.extend(part for part in re.split(r"(\n)", token) if part)
        else:
            tokens.append(token)
    return tokens


def disposable(serial: str | None, environment: dict[str, str]) -> bool:
    if not serial:
        return False
    if EMULATOR_SERIAL.fullmatch(serial):
        return True
    listed = environment.get(TEST_DEVICES_VARIABLE, "")
    return serial in re.split(r"[\s,]+", listed.strip()) if listed.strip() else False


def adb_reason(args: list[str], environment: dict[str, str]) -> str | None:
    if not WIPE.search(" ".join(args)):
        return None
    serial = environment.get("ANDROID_SERIAL")
    if args[:1] == ["-e"]:
        return None
    if args[:1] in (["-d"], ["-t"]):
        return WIPE_REASON
    if len(args) > 1 and args[0] == "-s":
        serial = args[1]
    return None if disposable(serial, environment) else WIPE_REASON


def gradle_reason(args: list[str], environment: dict[str, str]) -> str | None:
    # Connected test tasks uninstall the app under test when they finish.
    if not any(CONNECTED_TEST_TASK.search(arg) or UNINSTALL_TASK.search(arg) for arg in args):
        return None
    return None if disposable(environment.get("ANDROID_SERIAL"), environment) else WIPE_REASON


def command_reason(tokens: list[str], cwd: Path, depth: int) -> str | None:
    if not tokens:
        return None
    environment = dict(os.environ)
    while tokens and (tokens[0] in {"command", "exec", "env"} or re.fullmatch(
        r"[A-Za-z_][A-Za-z_0-9]*=[^;]*", tokens[0]
    )):
        if "=" in tokens[0]:
            name, value = tokens[0].split("=", 1)
            environment[name] = value
        tokens = tokens[1:]
    if not tokens:
        return None
    executable = Path(tokens[0]).name
    args = tokens[1:]
    if executable == "adb":
        return adb_reason(args, environment)
    if executable == "fastboot":
        return "Fastboot commands are blocked for LogDate."
    if executable in GRADLE_BASENAMES:
        return gradle_reason(args, environment)
    if executable in SHELL_BASENAMES:
        if args and "c" in args[0].lstrip("-") and args[0].startswith("-") and len(args) > 1:
            return check_command(args[1], cwd, depth + 1)
        if args and not args[0].startswith("-"):
            return script_reason(args[0], cwd, depth)
    if executable.endswith(".sh"):
        return script_reason(tokens[0], cwd, depth)
    return None


def script_reason(name: str, cwd: Path, depth: int) -> str | None:
    path = Path(name)
    if not path.is_absolute():
        path = cwd / path
    try:
        content = path.read_text(encoding="utf-8")
    except (OSError, UnicodeError):
        return None
    return check_command(content, cwd, depth + 1)


def prepare_heredocs(command: str) -> tuple[str, list[str]]:
    shell_inputs: list[str] = []
    position = 0
    while match := HEREDOC.search(command, position):
        try:
            header = tokenize(match["header"])
        except ValueError:
            position = match.end()
            continue
        delimiter = match["delimiter"].strip("'\"")
        indentation = r"\t*" if match["tabs"] else ""
        closing = re.search(rf"(?m)^{indentation}{re.escape(delimiter)}\r?$", command[match.end():])
        if closing is None:
            raise ValueError("Unterminated heredoc")
        body_end = match.end() + closing.start()
        body = command[match.end():body_end]
        executes_input = any(Path(token).name in SHELL_BASENAMES for token in header)
        expands_input = match["delimiter"] == delimiter and re.search(r"\$\(|`", body)
        if executes_input or expands_input:
            shell_inputs.append(body)
        command = command[:match.end()] + command[match.end() + closing.end():]
        position = match.end()
    return command, shell_inputs


def check_command(command: str, cwd: Path, depth: int = 0) -> str | None:
    if depth > 8:
        return "Nested shell commands exceeded the Android policy inspection limit."
    try:
        command, shell_inputs = prepare_heredocs(command)
        for body in shell_inputs:
            reason = check_command(body, cwd, depth + 1)
            if reason:
                return reason
        tokens = tokenize(command)
    except ValueError:
        return "Cannot safely inspect malformed shell command."
    segment: list[str] = []
    redirect_target = False
    for token in tokens + [";"]:
        if redirect_target:
            redirect_target = False
            continue
        if token in SEPARATORS:
            reason = command_reason(segment, cwd, depth)
            if reason:
                return reason
            segment = []
        elif token in {">", ">>", "<", "<<"}:
            # Skip only the destination; arguments after it still reach adb.
            redirect_target = True
        else:
            segment.append(token)
    return None


def main() -> int:
    payload = json.load(sys.stdin)
    tool_input = payload.get("tool_input", {})
    command = tool_input.get("command") or tool_input.get("cmd", "")
    reason = check_command(command, Path(payload.get("cwd", str(Path.home()))))
    return emit_deny(reason) if reason else 0


if __name__ == "__main__":
    sys.exit(main())
