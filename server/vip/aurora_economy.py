"""Opt-in Aurora test economy. Existing inventory and transaction amounts are immutable."""

import argparse
import csv
import sqlite3
import sys
from contextlib import closing
from datetime import datetime, timedelta, timezone

import social_market


MSK = timezone(timedelta(hours=3))
TIERS = ((1, 10), (3, 15), (5, 20), (10, 25), (30, 30))
RETIRED = {"cozy_socks", "sweet_freeze", "candy_pop"}
COMMON = {"aurora_bloom": 25, "berry_delight": 30}
VERSION = "aurora-economy-v2"


def migrate_catalog(db):
    """Must run in a single write transaction. Return the report only on first apply."""
    social_market.ensure_market(db)
    db.execute("CREATE TABLE IF NOT EXISTS test_economy_migrations (version TEXT PRIMARY KEY)")
    inserted = db.execute("INSERT OR IGNORE INTO test_economy_migrations VALUES (?)", (VERSION,)).rowcount
    if not inserted:
        return []
    report = []
    for sku, title, series, rarity, price, active in db.execute(
            "SELECT sku,title,collection,rarity,price,active FROM test_gift_catalog ORDER BY sku").fetchall():
        new_price, new_rarity, new_active = price, rarity, active
        if sku in RETIRED:
            new_active = 0
        elif sku in COMMON:
            new_price, new_rarity = min(price, COMMON[sku]), "common"
        elif sku in social_market.NFT_KEYS:
            new_price = price * (10 if sku.startswith("maxwell_") else 8)
        elif rarity == "legendary":
            new_price = price * 5
        if not 1 <= new_price <= social_market.MAX_PRICE:
            raise ValueError("Catalog price outside allowed range: " + sku)
        db.execute("UPDATE test_gift_catalog SET price=?, rarity=?, active=? WHERE sku=?",
                   (new_price, new_rarity, new_active, sku))
        report.append((sku, title, series, price, new_price, rarity, new_rarity,
                       active, new_active, new_price * 3 // 5))
    return report


def reward_status(db, wallet, now):
    today = datetime.fromtimestamp(now, MSK).date()
    dates = {datetime.fromtimestamp(row[0], MSK).date() for row in db.execute(
        "SELECT at FROM test_coin_ledger WHERE wallet=? AND source='daily'", (wallet,))}
    claimed = today in dates
    cursor = today if claimed else today - timedelta(days=1)
    streak = 0
    while cursor in dates:
        streak += 1
        cursor -= timedelta(days=1)
    day = streak if claimed else streak + 1
    amount = next(value for threshold, value in reversed(TIERS) if day >= threshold)
    next_tier = next(((level, award) for level, award in TIERS if level > day), None)
    reset = datetime.combine(today + timedelta(days=1), datetime.min.time(), MSK)
    return {"today": today.isoformat(), "claimed": claimed, "streak": streak, "amount": amount,
            "next_at": int(reset.timestamp()), "calendar": sorted(date.isoformat() for date in dates if
                today - timedelta(days=29) <= date <= today),
            "next_tier": dict(days=next_tier[0], amount=next_tier[1]) if next_tier else None}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database")
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    with closing(sqlite3.connect(args.database)) as db:
        db.execute("BEGIN IMMEDIATE")
        rows = migrate_catalog(db)
        if args.apply:
            db.commit()
        else:
            db.rollback()
        writer = csv.writer(sys.stdout, lineterminator="\n")
        writer.writerow(("sku", "title", "collection", "old", "new", "old_rarity", "new_rarity",
                         "old_active", "new_active", "exchange_new_instances"))
        writer.writerows(rows)


if __name__ == "__main__":
    main()
