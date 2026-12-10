"""Back up a stopped ReMesh VIP database and apply additive Social changes."""

import argparse
import os
import sqlite3
from contextlib import closing
from pathlib import Path

import service
import social_market
import social_media


def check(db):
    if db.execute("PRAGMA quick_check").fetchall() != [("ok",)]:
        raise RuntimeError("SQLite quick_check failed")


def migrate(database_path, backup_path):
    source = database_path.resolve(strict=True)
    backup = backup_path.resolve()
    if not source.is_file() or source == backup:
        raise ValueError("Specify an existing database and a different backup file")
    # Exclusive creation prevents accidentally replacing an earlier backup.
    descriptor = os.open(backup, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    os.close(descriptor)
    with closing(sqlite3.connect(source.as_uri() + "?mode=ro", uri=True)) as original:
        check(original)
        with closing(sqlite3.connect(backup)) as copy:
            original.backup(copy)
            check(copy)
    os.environ["REMESH_VIP_DB"] = str(source)
    with closing(service.database()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        service.ensure_social_schema(db)
        social_market.ensure_market(db)
        social_media.ensure_schema(db)
        check(db)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", required=True, type=Path)
    parser.add_argument("--backup", required=True, type=Path)
    args = parser.parse_args()
    migrate(args.database, args.backup)
    print("SQLite backup verified and Social schema migrated.")
