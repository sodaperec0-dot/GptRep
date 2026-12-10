import os
import sqlite3
import unittest
from contextlib import closing
from datetime import datetime, timedelta
from unittest.mock import patch

import aurora_economy as economy
import service
import social_market


class AuroraEconomyTests(unittest.TestCase):
    def test_migration_once_preserves_owned_items_and_retired_gifts(self):
        with closing(sqlite3.connect(":memory:")) as db, db:
            social_market.ensure_market(db)
            db.execute("""INSERT INTO test_gift_items(sku,serial,price,buyer,order_key,owner)
                       VALUES ('candy_pop',1,20,'buyer','original','friend')""")
            first = {row[0]: row for row in economy.migrate_catalog(db)}
            self.assertEqual((230, 2300), first["maxwell_original"][3:5])
            self.assertEqual((550, 5500), first["maxwell_laser"][3:5])
            self.assertEqual((1450, 11600), first["kotost_laser"][3:5])
            self.assertEqual((175, 875), first["emerald"][3:5])
            self.assertEqual((45, 45), first["jelly"][3:5])
            self.assertEqual((50, 25, "rare", "common"), first["aurora_bloom"][3:7])
            self.assertEqual(0, first["candy_pop"][8])
            self.assertEqual([], economy.migrate_catalog(db))
            self.assertEqual(("friend", 20, 0), db.execute("SELECT owner,price,recycled FROM test_gift_items").fetchone())

    def test_thresholds_and_moscow_rollover(self):
        with closing(sqlite3.connect(":memory:")) as db, db:
            social_market.ensure_ledger(db)
            start = datetime(2026, 11, 4, 23, 59, tzinfo=economy.MSK)
            for offset in range(35):
                now = start + timedelta(days=offset)
                status = economy.reward_status(db, "tester", int(now.timestamp()))
                self.assertEqual(offset, status["streak"])
                expected = 10 if offset < 2 else 15 if offset < 4 else 20 if offset < 9 else 25 if offset < 29 else 30
                self.assertEqual(expected, status["amount"])
                self.assertEqual(60, status["next_at"] - int(now.timestamp()))
                db.execute("INSERT INTO test_coin_ledger(wallet,operation,source,amount,at) VALUES(?,?,'daily',?,?)",
                           ("tester", f"test:{offset}", expected, int(now.timestamp())))
            gap = economy.reward_status(db, "tester", int((start + timedelta(days=36)).timestamp()))
            self.assertEqual((0, 10, False), (gap["streak"], gap["amount"], gap["claimed"]))

    def test_wallet_claim_is_idempotent_in_moscow_time(self):
        with closing(sqlite3.connect(":memory:")) as db, db, patch.dict(os.environ, {
            "REMESH_TEST_COINS": "1", "REMESH_AURORA_ECONOMY": "1",
        }), patch.object(service.time, "time") as fake:
            midnight = datetime(2026, 12, 5, 0, 0, tzinfo=economy.MSK).timestamp()
            fake.return_value = midnight - 1
            action = {"action": "wallet_daily"}
            actor = {"id": "test-wallet"}
            first = service.test_wallet_action(db, actor, action)[1]
            replay = service.test_wallet_action(db, actor, action)[1]
            fake.return_value = midnight
            new_day = service.test_wallet_action(db, actor, action)[1]
            self.assertEqual((10, True, 1), (first["balance"], first["credited"], first["daily"]["streak"]))
            self.assertEqual((10, False), (replay["balance"], replay["credited"]))
            self.assertEqual((20, True, 2), (new_day["balance"], new_day["credited"], new_day["daily"]["streak"]))


if __name__ == "__main__":
    unittest.main()
