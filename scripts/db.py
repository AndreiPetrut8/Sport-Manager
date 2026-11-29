#!/usr/bin/env python3
"""Read-only viewer for the local dev SQLite database (no sqlite3 CLI needed).

Usage:
  ./run-dev.sh db                 -> every table with its row count and rows
  ./run-dev.sh db players         -> one table
  ./run-dev.sh db "select * from players where team_id = 1"   -> custom SELECT
"""
import os
import sqlite3
import sys

DB = os.environ.get("CORE_DB_FILE") or os.path.join(os.path.dirname(__file__), "..", "core-service", "core-dev.db")
MASK = {"password_hash"}


def show(cur, label):
    cols = [d[0] for d in cur.description]
    rows = cur.fetchall()
    print(f"\n== {label} ({len(rows)} rows) ==")
    if not rows:
        return
    rows = [["***" if c in MASK and v is not None else ("" if v is None else str(v)) for c, v in zip(cols, r)] for r in rows]
    widths = [min(40, max(len(c), *(len(r[i]) for r in rows))) for i, c in enumerate(cols)]
    line = lambda vals: " | ".join(v[:40].ljust(w) for v, w in zip(vals, widths))
    print(line(cols))
    print("-+-".join("-" * w for w in widths))
    for r in rows:
        print(line(r))


def main():
    path = os.path.abspath(DB)
    if not os.path.exists(path):
        sys.exit(f"DB not found: {path}\nStart the core with ./run-dev.sh core first.")
    con = sqlite3.connect(path, timeout=5)
    con.execute("PRAGMA query_only = ON")
    arg = sys.argv[1] if len(sys.argv) > 1 else None
    if arg and arg.lower().lstrip().startswith("select"):
        show(con.execute(arg), arg)
        return
    tables = [r[0] for r in con.execute(
        "select name from sqlite_master where type='table' and name not like 'sqlite_%' order by name")]
    for t in ([arg] if arg else tables):
        if t not in tables:
            sys.exit(f"Unknown table '{t}'. Tables: {', '.join(tables)}")
        show(con.execute(f'select * from "{t}"'), t)


if __name__ == "__main__":
    main()
