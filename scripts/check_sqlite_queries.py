#!/usr/bin/env python3
"""Fail when a Room query's cost grows with stored data instead of with its result.

The check rebuilds each Room database from its newest exported schema, fills
every table with made-up rows, and runs every @Query twice: once on a small
database and once on one eight times larger. The rows a query is looking for
stay the same; only rows that belong to something else are added. A query with
the right index does the same work both times. A query that walks the table, or
that picks an index matching too many rows, does more work and is reported.

Queries that must read a whole table are listed in check_sqlite_queries.txt,
beside this script, with a reason. An entry that is no longer needed fails too, so the list only shrinks.
"""

from __future__ import annotations

import argparse
import json
import re
import sqlite3
import sys
from concurrent.futures import ProcessPoolExecutor
from dataclasses import dataclass, field
from pathlib import Path

SMALL = 400
LARGE = SMALL * 8
MATCHING = 5
GROWTH_LIMIT = 3.0
STEP = 20
SHAPES = ("most", "one", "none")
SKIPPED_DIRECTORIES = {"build", ".git", ".gradle", "node_modules", "worktrees"}

STRING = r'"""(?:.*?)"""|"(?:\\.|[^"\\\n])*"'
QUERY = re.compile(
    rf"@(?:androidx\.room\.)?Query\(\s*(?:value\s*=\s*)?((?:(?:{STRING})|[A-Za-z_][\w.]*|\s|\+|\.trimIndent\(\)|\.trimMargin\(\))+?),?\s*\)",
    re.S,
)
FUNCTION = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?`?(\w+)`?")
CONSTANT = re.compile(
    rf"\bconst\s+val\s+(\w+)(?:\s*:\s*\w+)?\s*=\s*((?:(?:{STRING})|[\w.]+|[ \t]|\+|\n\s*(?=[\"+]))+)",
    re.S,
)
CREATED = re.compile(
    r"CREATE (?:(VIRTUAL )?TABLE|(INDEX)) (?:IF NOT EXISTS )?[`\"]?(\w+)"
)
OWNER = re.compile(r"\b(?:interface|abstract class|class|object)\s+(\w+)")
PARAMETER = re.compile(r":(\w+)")


@dataclass
class Query:
    name: str
    sql: str
    path: Path


@dataclass
class Database:
    name: str
    schema: dict
    columns: dict[str, dict[str, str]] = field(default_factory=dict)
    empty: set[str] = field(default_factory=set)
    in_code: dict[str, str] = field(default_factory=dict)


def kotlin_files(root: Path):
    for path in sorted(root.rglob("*.kt")):
        parts = path.relative_to(root).parts
        if SKIPPED_DIRECTORIES.intersection(parts):
            continue
        if any("test" in part.lower() for part in parts[:-1]):
            continue
        yield path


def evaluate(expression: str, constants: dict[str, str]) -> str:
    """Return the SQL a Kotlin constant expression stands for."""
    pieces = []
    for match in re.finditer(
        rf"{STRING}|[A-Za-z_][\w.]*|\d+",
        re.sub(r"\.trim(?:Indent|Margin)\(\)", "", expression),
        re.S,
    ):
        token = match[0]
        if token.startswith('"""'):
            text = token[3:-3]
        elif token.startswith('"'):
            text = token[1:-1].replace('\\"', '"').replace("\\n", "\n")
        else:
            pieces.append(
                constants.get(token.rsplit(".", 1)[-1], token)
                if not token.isdigit()
                else token
            )
            continue
        pieces.append(
            re.sub(
                r"\$\{?([A-Za-z_][\w.]*)\}?",
                lambda found: constants.get(found[1].rsplit(".", 1)[-1], found[0]),
                text,
            )
        )
    return "".join(pieces)


def read_sources(root: Path) -> tuple[list[Query], dict[str, str]]:
    """Return every Room query, and the tables and indexes the app creates outside Room."""
    sources = {path: path.read_text(encoding="utf-8") for path in kotlin_files(root)}
    constants: dict[str, str] = {}
    for _ in range(3):
        for text in sources.values():
            for match in CONSTANT.finditer(text):
                constants[match[1]] = evaluate(match[2], constants)
    queries = []
    in_code = {}
    for path, text in sources.items():
        # Migrations create tables in the form they had then, not the form they have now.
        if (
            "CREATE VIRTUAL TABLE" in text
            and "migration" not in str(path.relative_to(root)).lower()
        ):
            written = [match[1] for match in CONSTANT.finditer(text)]
            strings = [constants[name] for name in written] + [
                evaluate(m[0], constants) for m in re.finditer(STRING, text, re.S)
            ]
            for statement in map(str.strip, strings):
                created = CREATED.match(statement)
                if created and "$" not in statement and statement.endswith(")"):
                    in_code.setdefault(created[3], statement)
        if "@Query" not in text or "androidx.room" not in text:
            continue
        found = list(QUERY.finditer(text))
        expected = len(re.findall(r"^\s*@Query\(", text, re.M))
        if len(found) != expected:
            raise SystemExit(
                f"{path}: read {len(found)} of {expected} @Query annotations. Extend the reader in this script."
            )
        owners = [(m.start(), m[1]) for m in OWNER.finditer(text)]
        for match in found:
            sql = " ".join(evaluate(match[1], constants).split())
            if re.match(r"INSERT\b(?!.*\bSELECT\b)", sql, re.I):
                continue  # Adding given values reads nothing that grows.
            function = FUNCTION.search(text, match.end())
            owner = next(
                (name for start, name in reversed(owners) if start < match.start()),
                path.stem,
            )
            queries.append(
                Query(f"{owner}.{function[1] if function else '?'}", sql, path)
            )
    return queries, in_code


def newest_schemas(root: Path) -> list[Database]:
    newest: dict[str, tuple[int, Path]] = {}
    for path in root.rglob("*.json"):
        if (
            SKIPPED_DIRECTORIES.intersection(path.relative_to(root).parts)
            or not path.stem.isdigit()
        ):
            continue
        if "schemas" not in path.parts or any(
            "test" in part.lower() for part in path.relative_to(root).parts
        ):
            continue
        # A database keeps its class name when its package moves, so old folders lose to new ones.
        name = path.parent.name.rsplit(".", 1)[-1]
        if int(path.stem) > newest.get(name, (-1, path))[0]:
            newest[name] = (int(path.stem), path)
    databases = []
    for name, (_, path) in sorted(newest.items()):
        content = json.loads(path.read_text(encoding="utf-8")).get("database")
        if content:
            databases.append(Database(name, content))
    return databases


def create(database: Database) -> sqlite3.Connection:
    connection = sqlite3.connect(":memory:", isolation_level=None)
    for entity in database.schema["entities"]:
        table = entity["tableName"]
        connection.execute(entity["createSql"].replace("${TABLE_NAME}", table))
        for index in entity.get("indices", []):
            connection.execute(index["createSql"].replace("${TABLE_NAME}", table))
        if "ftsVersion" not in entity:
            database.columns[table] = {
                f["columnName"]: f.get("affinity", "TEXT") for f in entity["fields"]
            }
    for view in database.schema.get("views", []):
        connection.execute(view["createSql"].replace("${VIEW_NAME}", view["viewName"]))
    # A table comes before what is built on it: an index, a search table that reads it, then that table's vocabulary.
    order = ("TABLE", "INDEX", "VIRTUAL")
    for name, statement in sorted(
        database.in_code.items(),
        key=lambda item: ("fts5vocab" in item[1], order.index(item[1].split()[1])),
    ):
        if name not in {entity["tableName"] for entity in database.schema["entities"]}:
            connection.execute(statement)
    return connection


def is_identity(column: str) -> bool:
    """Whether a column says which thing a row belongs to, rather than its kind."""
    return bool(
        re.search(
            r"(?:^|_)(?:id|uid|uuid|key|hash|urn|uri|url|did)$|(?:Id|Uid|Key|Hash|Urn|Uri|Url|Did)$|^(?:owner|epochDay|date|day)$",
            column,
        )
    )


def is_time(column: str) -> bool:
    return bool(
        re.search(
            r"(?:At|_at|Time|_time|Millis|timestamp|created|updated|modified|Date|start|end)$",
            column,
            re.I,
        )
    )


def value_for(column: str, affinity: str, row: int, other: int | None):
    """The value of a column; [other] is set when this row differs from the match here."""
    if is_time(column) and affinity in ("INTEGER", "REAL"):
        return 1_000_000 + row
    if affinity == "BLOB":
        return b"match" if other is None else f"other-{other}".encode()
    if affinity in ("INTEGER", "REAL"):
        return 1 if other is None else 10 + other
    return "match" if other is None else f"other-{other}"


def fill(
    connection: sqlite3.Connection,
    database: Database,
    rows: int,
    *,
    shared: str,
    bounded: set[str],
) -> None:
    """Fill every table with a few matching rows, then rows that belong elsewhere.

    [shared] says how much those rows have in common with the match. "none": only
    their kind, as messages of other conversations. "one": a single identity, as
    other notifications of the same owner. "most": every identity except one.
    """
    connection.execute("PRAGMA foreign_keys=OFF")
    for entity in database.schema["entities"]:
        table = entity["tableName"]
        columns = database.columns.get(table)
        if not columns:
            continue
        keys = entity["primaryKey"]["columnNames"]
        required = {f["columnName"] for f in entity["fields"] if f.get("notNull")}
        unique = [
            index["columnNames"]
            for index in entity.get("indices", [])
            if index.get("unique")
        ]
        # One column per unique constraint has to differ on every row.
        distinct = {names[-1] for names in [keys, *unique] if names}
        identities = [c for c in columns if is_identity(c) and c not in distinct]
        sql = f"INSERT OR IGNORE INTO `{table}` ({','.join(f'`{c}`' for c in columns)}) VALUES ({','.join('?' * len(columns))})"
        count = SMALL if table in bounded else rows
        batch = []
        for row in range(count + MATCHING):
            varied: set[str] = set()
            if identities and row >= MATCHING:
                turn = {identities[row % len(identities)]}
                varied = {
                    "none": set(identities),
                    "one": set(identities) - turn,
                    "most": turn,
                }[shared]
            batch.append(
                [
                    None
                    if c in database.empty and c not in required
                    else value_for(
                        c,
                        a,
                        row,
                        row if (c in distinct and row) or c in varied else None,
                    )
                    for c, a in columns.items()
                ]
            )
        connection.execute("BEGIN")
        connection.executemany(sql, batch)
        connection.execute("COMMIT")


def arguments(sql: str, database: Database, rows: int) -> dict[str, object]:
    affinities = {
        c: a for columns in database.columns.values() for c, a in columns.items()
    }
    lowered = {c.lower().replace("_", ""): c for c in affinities}
    bound: dict[str, object] = {}
    for name in set(PARAMETER.findall(sql)):
        compared = re.search(
            rf"[`\"]?(\w+)[`\"]?\s*(=|<=|>=|<|>|IN|LIKE|IS|!=|<>|MATCH)\s*\(?\s*:{name}\b",
            sql,
            re.I,
        )
        between = re.search(rf"[`\"]?(\w+)[`\"]?\s+BETWEEN\s+:{name}\b", sql, re.I)
        column = (
            compared[1]
            if compared
            else between[1]
            if between
            else lowered.get(name.lower().replace("_", ""), "")
        )
        operator = compared[2].upper() if compared else ""
        affinity = affinities.get(column, "")
        if re.search(rf"\b(?:LIMIT|OFFSET)\s+:{name}\b", sql, re.I):
            bound[name] = 20 if re.search(rf"\bLIMIT\s+:{name}\b", sql, re.I) else 0
        elif operator == "MATCH":
            bound[name] = "match"
        elif column and is_time(column) and affinity in ("INTEGER", "REAL"):
            # Point every range at the newest few rows, which is what paging does.
            bound[name] = 1_000_000 + (
                rows if operator in (">", ">=") or between else 0
            )
        elif affinity in ("INTEGER", "REAL"):
            bound[name] = 1
        else:
            bound[name] = "match"
    return bound


def cost(
    connection: sqlite3.Connection, sql: str, values: dict[str, object]
) -> tuple[int, int]:
    """Return the virtual-machine steps a statement takes and the rows it touches."""
    steps = 0

    def count() -> int:
        nonlocal steps
        steps += 1
        return 0

    connection.execute("SAVEPOINT cost")
    before = connection.total_changes
    connection.set_progress_handler(count, STEP)
    try:
        returned = sum(1 for _ in connection.execute(sql, values))
    finally:
        connection.set_progress_handler(None, 0)
    changed = connection.total_changes - before
    connection.execute("ROLLBACK TO cost")
    connection.execute("RELEASE cost")
    return steps * STEP, returned + changed


def expand(sql: str, database: Database) -> str:
    """Make a query runnable, and make the made-up rows satisfy what it looks for."""
    affinities = {
        c: a for columns in database.columns.values() for c, a in columns.items()
    }

    def matching(found: re.Match) -> str:
        affinity = affinities.get(found[1])
        if affinity is None or (is_time(found[1]) and affinity != "TEXT"):
            return found[0]
        value = "'match'" if affinity == "TEXT" else "1"
        return f"{found[1]}{found[2]}" + (
            f"({value})" if "IN" in found[2].upper() else value
        )

    literal = r"(?:'[^']*'|\d+)"
    sql = re.sub(r"\bIN\s+:(\w+)", r"IN (:\1)", sql)
    sql = re.sub(rf"\b(\w+)(\s*=\s*){literal}", matching, sql)
    return re.sub(
        rf"\b(\w+)(\s+IN\s*)\(\s*{literal}(?:\s*,\s*{literal})*\s*\)",
        matching,
        sql,
        flags=re.I,
    )


def usually_empty(queries: list[Query]) -> set[str]:
    """Columns queries mostly expect to be NULL, such as a deletion time."""
    text = "\n".join(query.sql for query in queries)
    names = set(re.findall(r"\b(\w+)\s+IS\s+NULL\b", text, re.I))
    return {
        name
        for name in names
        if len(re.findall(rf"\b{name}\s+IS\s+NULL\b", text, re.I))
        > len(re.findall(rf"\b{name}\s+IS\s+NOT\s+NULL\b", text, re.I))
    }


def measure_shape(
    queries: list[Query], databases: list[Database], bounded: set[str], shared: str
):
    """Run every query against one shape of made-up rows; the cost, or why it could not run."""
    prepared = []
    for database in databases:
        small, large = create(database), create(database)
        fill(small, database, SMALL, shared=shared, bounded=bounded)
        fill(large, database, LARGE, shared=shared, bounded=bounded)
        prepared.append((database, small, large))
    outcomes = []
    for query in queries:
        error, ran, slow = None, False, None
        for database, small, large in prepared:
            sql = expand(query.sql, database)
            try:
                small_steps, small_rows = cost(
                    small, sql, arguments(sql, database, SMALL)
                )
                values = arguments(sql, database, LARGE)
                large_steps, large_rows = cost(large, sql, values)
            except sqlite3.Error as failure:
                if error is None or "no such table" in error:
                    error = str(failure)
                continue
            ran = True
            grew = (large_steps + 200) / (small_steps + 200)
            result_grew = (large_rows + 1) / (small_rows + 1)
            if grew > GROWTH_LIMIT and grew > result_grew * 1.5:
                plan = "; ".join(
                    row[3] for row in large.execute("EXPLAIN QUERY PLAN " + sql, values)
                )
                slow = (small_steps, large_steps, plan)
                break
        outcomes.append((slow, None if ran else error))
    return outcomes


def measure(queries: list[Query], databases: list[Database], bounded: set[str]):
    """Report the queries that slow down under any shape of rows, and those that never ran."""
    for database in databases:
        database.empty = usually_empty(queries)
    with ProcessPoolExecutor(max_workers=len(SHAPES)) as pool:
        runs = [
            pool.submit(measure_shape, queries, databases, bounded, shared)
            for shared in SHAPES
        ]
        shapes = [run.result() for run in runs]
    slow, unread = [], []
    for query, *outcomes in zip(queries, *shapes):
        found = next((cost for cost, _ in outcomes if cost), None)
        if found:
            slow.append((query, *found))
        elif all(error for _, error in outcomes):
            unread.append((query, outcomes[0][1]))
    return slow, unread


def read_baseline(path: Path) -> dict[str, str]:
    entries = {}
    if path.exists():
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if not line.strip() or line.startswith("#"):
                continue
            name, _, reason = line.partition(":")
            if not reason.strip():
                raise SystemExit(
                    f"{path}:{number}: say why {name.strip()} has to read the whole table."
                )
            entries[name.strip()] = reason.strip()
    return entries


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--root", type=Path, default=Path(__file__).resolve().parent.parent
    )
    parser.add_argument(
        "--baseline", type=Path, default=Path(__file__).resolve().with_suffix(".txt")
    )
    options = parser.parse_args()
    root = options.root.resolve()
    (queries, in_code), databases = read_sources(root), newest_schemas(root)
    for database in databases:
        database.in_code = in_code
    if not queries or not databases:
        print(
            f"Found {len(queries)} Room queries and {len(databases)} exported schemas under {root}; expected both.",
            file=sys.stderr,
        )
        return 1
    listed = options.baseline.name
    baseline = read_baseline(options.baseline)
    tables = {
        entry.removeprefix("table ").strip()
        for entry in baseline
        if entry.startswith("table ")
    }
    queries_listed = {entry for entry in baseline if not entry.startswith("table ")}
    slow, unread = measure(queries, databases, tables)
    failures = 0
    known = {
        entity["tableName"]
        for database in databases
        for entity in database.schema["entities"]
    }
    for table in sorted(tables - known):
        failures += 1
        print(f"{listed}: remove table {table}; no database has it.")
    for query, error in unread:
        failures += 1
        print(
            f"{query.path.relative_to(root)}: {query.name} could not be run: {error}\n    {query.sql[:200]}"
        )
    for query, small, large, plan in slow:
        if query.name in queries_listed:
            continue
        failures += 1
        print(
            f"{query.path.relative_to(root)}: {query.name} did {small} steps with {SMALL} rows and {large} with {LARGE}.\n    {query.sql[:300]}\n    plan: {plan}"
        )
    for name in sorted(queries_listed - {query.name for query, *_ in slow}):
        failures += 1
        print(f"{listed}: remove {name}; it no longer reads the whole table.")
    if failures:
        print(
            f"\n{failures} SQLite query problems. Add an index that matches the WHERE and ORDER BY columns, or list the query in {listed} with the reason it must read everything.",
            file=sys.stderr,
        )
        return 1
    print(
        f"Checked {len(queries)} Room queries in {len(databases)} databases. {len(queries_listed)} read a whole table on purpose, and {len(tables)} tables stay small."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
