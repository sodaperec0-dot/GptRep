"""Operator-only catalog archive and single-owner promotion for ReMesh."""

import argparse
import json
import os
import re
import sqlite3
import time
from contextlib import closing
from pathlib import Path

LEGACY_ART = (
    "crystal", "frost", "jelly", "compass", "moon", "planet", "fox", "drop", "star", "pine",
    "crown", "feather", "hourglass", "flower", "lantern", "prism", "shell", "comet", "book", "knot",
)
AUDIT_ACTOR = "server-operator"


def backup_database(db, backup):
    fd = os.open(backup, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    os.close(fd)
    with closing(sqlite3.connect(backup)) as destination:
        db.backup(destination)
        if destination.execute("PRAGMA quick_check").fetchall() != [("ok",)]:
            raise ValueError("Backup integrity check failed")


def apply(db, target):
    db.execute("BEGIN IMMEDIATE")
    catalog_fields = {row[1] for row in db.execute("PRAGMA table_info(test_gift_catalog)")}
    if not {"sku", "art", "active"}.issubset(catalog_fields):
        raise ValueError("Unexpected catalog schema")
    placeholders = ",".join("?" for _ in LEGACY_ART)
    rows = db.execute(
        f"""SELECT sku FROM test_gift_catalog WHERE active=1 AND
            (sku IN ({placeholders}) OR art IN ({placeholders})) ORDER BY sku""", LEGACY_ART * 2
    ).fetchall()
    now = int(time.time())
    for sku, in rows:
        db.execute("UPDATE test_gift_catalog SET active=0 WHERE sku=?", (sku,))
        db.execute("INSERT INTO audit(actor,target,action,at) VALUES(?,?,?,?)",
                   (AUDIT_ACTOR, sku, json.dumps({"action": "archive_legacy_art"}), now))

    member = db.execute("SELECT role,banned FROM members WHERE id=?", (target,)).fetchone()
    if member is None:
        return len(rows), "ACCOUNT_NOT_FOUND"
    if member[1]:
        return len(rows), "ACCOUNT_BANNED"
    owners = [row[0] for row in db.execute("SELECT id FROM members WHERE role='owner'")]
    if any(owner != target for owner in owners):
        return len(rows), "OWNER_TRANSFER_REQUIRED"
    if member[0] != "owner":
        changed = db.execute("UPDATE members SET role='owner' WHERE id=? AND banned=0", (target,)).rowcount
        if changed != 1:
            raise ValueError("Could not update target account")
        db.execute("INSERT INTO audit(actor,target,action,at) VALUES(?,?,?,?)",
                   (AUDIT_ACTOR, target, json.dumps({"action": "make_owner"}), now))
    return len(rows), "OWNER_CONFIRMED"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("account", nargs="?", default="967a0d7c91bf")
    parser.add_argument("--database", type=Path, default=Path("/var/lib/remesh-vip/vip.sqlite3"))
    parser.add_argument("--backup-dir", type=Path, default=Path("/root"))
    args = parser.parse_args()
    if not re.fullmatch(r"[0-9a-f]{12}", args.account):
        parser.error("Invalid ReMesh ID")
    source = args.database.resolve(strict=True)
    backup = args.backup_dir / f"remesh-before-archive-{time.time_ns()}.sqlite3"
    with closing(sqlite3.connect(source.as_uri() + "?mode=rw", uri=True, timeout=12)) as db:
        backup_database(db, backup)
        with db:
            count, owner_status = apply(db, args.account)
    print(f"BACKUP_OK={backup}")
    print(f"ARCHIVED={count}")
    print(f"{owner_status} {args.account}")


if __name__ == "__main__":
    main()
