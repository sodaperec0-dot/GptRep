"""Transfer the single ReMesh owner role on the operator's VPS."""

import argparse
import json
import os
import re
import sqlite3
import time
from contextlib import closing
from pathlib import Path


def change_roles(db, account):
    db.execute("BEGIN IMMEDIATE")
    target = db.execute("SELECT role,banned FROM members WHERE id=?", (account,)).fetchone()
    if not target or target[1]:
        raise ValueError("The target account does not exist or is banned")
    owners = db.execute("SELECT id FROM members WHERE role='owner'").fetchall()
    if len(owners) > 1:
        raise ValueError("More than one prior owner. Review the account roles first.")
    if len(owners) != 1:
        raise ValueError("Expected exactly one existing owner")
    previous = owners[0][0]
    # Repair records created by the original archive script for older Android clients.
    for action in ("archive_legacy_art", "make_owner"):
        db.execute("UPDATE audit SET action=? WHERE actor='server-operator' AND action=?",
                   (json.dumps({"action": action}), action))
    if previous == account:
        return False
    db.execute("UPDATE members SET role='admin' WHERE id=? AND role='owner'", (previous,))
    db.execute("UPDATE members SET role='owner' WHERE id=? AND banned=0", (account,))
    if db.execute("SELECT id FROM members WHERE role='owner'").fetchall() != [(account,)]:
        raise ValueError("Ownership verification failed")
    now = int(time.time())
    db.executemany("INSERT INTO audit(actor,target,action,at) VALUES(?,?,?,?)",
                   [("server-operator", previous, json.dumps({"action":"owner_to_admin"}), now),
                    ("server-operator", account, json.dumps({"action":"owner_transfer"}), now)])
    return True


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target")
    parser.add_argument("--database", type=Path, default=Path("/var/lib/remesh-vip/vip.sqlite3"))
    parser.add_argument("--backup-dir", type=Path, default=Path("/root"))
    args = parser.parse_args()
    if not re.fullmatch(r"[0-9a-f]{12}", args.target):
        parser.error("Invalid ReMesh ID")
    source = args.database.resolve(strict=True)
    backup = args.backup_dir / f"remesh-before-owner-transfer-{time.time_ns()}.sqlite3"
    with closing(sqlite3.connect(source.as_uri() + "?mode=rw", uri=True, timeout=12)) as db:
        fd = os.open(backup, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
        os.close(fd)
        with closing(sqlite3.connect(backup)) as saved:
            db.backup(saved)
            if saved.execute("PRAGMA quick_check").fetchall() != [("ok",)]:
                raise ValueError("Backup integrity check failed")
        with db:
            changed = change_roles(db, args.target)
    print(f"BACKUP_OK={backup}")
    print(f"OWNER_CONFIRMED {args.target}")
    if changed:
        print("PREVIOUS_OWNER_ROLE=admin")


if __name__ == "__main__":
    main()
