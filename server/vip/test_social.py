import io
import json
import os
import tempfile
import unittest
from unittest.mock import patch

import service


class SocialTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        config = patch.dict(os.environ, {
            "REMESH_VIP_DB": self.directory.name + "/social-test.sqlite3",
            "REMESH_SOCIAL_ENABLED": "1",
        })
        config.start()
        self.addCleanup(config.stop)
        self.a = self.call("register")[1]
        self.b = self.call("register")[1]

    def call(self, route="social", member=None, **body):
        encoded = json.dumps(body).encode()
        return service.handle({
            "PATH_INFO": "/v1/" + route,
            "REQUEST_METHOD": "POST",
            "CONTENT_LENGTH": str(len(encoded)),
            "wsgi.input": io.BytesIO(encoded),
            "HTTP_AUTHORIZATION": "Bearer " + member["credential"] if member else "",
        })

    def profiles(self, discoverable):
        self.assertEqual(200, self.call(member=self.a, action="profile_save", alias="Сова", discoverable=False)[0])
        self.assertEqual(200, self.call(member=self.b, action="profile_save", alias="Янтарь", discoverable=discoverable)[0])

    def test_disabled_by_default_and_requires_an_account(self):
        self.assertEqual(403, self.call(action="profile_get")[0])
        with patch.dict(os.environ, {"REMESH_SOCIAL_ENABLED": ""}):
            self.assertEqual(404, self.call(member=self.a, action="profile_get")[0])
        self.assertFalse(self.call(member=self.b, action="profile_get")[1]["discoverable"])

    def test_existing_social_profile_is_migrated_without_resetting_privacy(self):
        with service.closing(service.database()) as db, db:
            db.execute("""CREATE TABLE social_profiles (
                id TEXT PRIMARY KEY, alias TEXT NOT NULL, discoverable INTEGER NOT NULL DEFAULT 0)""")
            db.execute("INSERT INTO social_profiles VALUES(?,?,1)", (self.a["id"], "Старый профиль"))
        status, profile = self.call(member=self.a, action="profile_get")
        self.assertEqual(200, status)
        self.assertEqual(("Старый профиль", True, None, 0),
                         (profile["alias"], profile["discoverable"], profile["nickname"], profile["frame"]))

    def test_private_profile_is_indistinguishable_from_missing_id(self):
        self.profiles(False)
        private = self.call(member=self.a, action="request", id=self.b["id"])
        absent = self.call(member=self.a, action="request", id="000000000000")
        self.assertEqual(private, absent)
        self.assertEqual([], self.call(member=self.b, action="list")[1]["links"])
        self.assertEqual([], self.call(member=self.a, action="list")[1]["links"])

    def test_public_lookup_is_opt_in_and_respects_blocking(self):
        self.profiles(True)
        self.assertEqual(404,self.call(member=self.a,action="profile_lookup",term=self.b["id"])[0])
        self.call(member=self.b,action="profile_save",alias="Янтарь",nickname="amber",
                  discoverable=False,public_profile=True)
        status, profile = self.call(member=self.a,action="profile_lookup",term="AMBER")
        self.assertEqual(200,status)
        self.assertEqual(self.b["id"],profile["id"])
        self.assertFalse(profile["discoverable"])
        self.assertNotIn("balance",profile)
        self.call(member=self.b,action="block",id=self.a["id"])
        self.assertEqual(404,self.call(member=self.a,action="profile_lookup",term="amber")[0])

    def test_campaign_limit_is_shared_and_repeat_is_idempotent(self):
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='owner' WHERE id=?", (self.a["id"],))
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            campaign = dict(action="control_campaign",name="Aurora",code="EVENT_2026",amount=70,days=2,limit=1)
            self.assertEqual(403,self.call("admin",self.b,**campaign)[0])
            self.assertEqual(200,self.call("admin",self.a,**campaign)[0])
            first=self.call(member=self.b,action="wallet_promo",code="EVENT_2026")[1]
            repeat=self.call(member=self.b,action="wallet_promo",code="EVENT_2026")[1]
            self.assertEqual((70,True,False),(first["balance"],first["credited"],repeat["credited"]))
            self.assertEqual(409,self.call(member=self.a,action="wallet_promo",code="EVENT_2026")[0])
            metadata=self.call("admin",self.a,action="control_overview")[1]["campaigns"][0]
            self.assertNotIn("EVENT_2026",str(metadata))
            self.assertEqual(200,self.call("admin",self.a,action="control_campaign_disable",id=metadata["id"])[0])
            self.assertEqual(400,self.call(member=self.a,action="wallet_promo",code="EVENT_2026")[0])

    def test_overview_groups_social_state_without_exposing_other_wallets(self):
        self.profiles(True)
        status, overview = self.call(member=self.a, action="overview")
        self.assertEqual(200, status)
        self.assertEqual({"profile", "friends", "blocked", "events"}, overview.keys())
        self.assertEqual(self.a["id"], overview["profile"]["id"])
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            self.call(member=self.b, action="wallet_daily")
            self.assertEqual(0, self.call(member=self.a, action="overview")[1]["market"]["balance"])
            self.assertEqual(25, self.call(member=self.b, action="overview")[1]["market"]["balance"])

    def test_mutual_acceptance_and_block_remove_access(self):
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.assertEqual(404, self.call(member=self.a, action="accept", id=self.b["id"])[0])
        self.assertEqual("incoming", self.call(member=self.b, action="list")[1]["links"][0]["status"])
        self.assertEqual(200, self.call(member=self.b, action="accept", id=self.a["id"])[0])
        friend = self.call(member=self.a, action="list")[1]["links"][0]
        self.assertEqual((self.b["id"], "Янтарь", "friend"), (friend["id"], friend["alias"], friend["status"]))
        self.assertEqual(200, self.call(member=self.b, action="block", id=self.a["id"])[0])
        self.assertEqual({"result": "submitted"}, self.call(member=self.a, action="request", id=self.b["id"])[1])
        self.assertEqual([], self.call(member=self.b, action="list")[1]["links"])

    def test_unique_nickname_style_and_friends_only_inbox(self):
        self.profiles(True)
        self.assertEqual(200, self.call(member=self.b, action="profile_save", alias="Янтарь",
                                        nickname="Amber", discoverable=True, cover=2, frame=1)[0])
        self.assertEqual(409, self.call(member=self.a, action="profile_save", alias="Сова",
                                        nickname="AMBER", discoverable=False)[0])
        self.assertEqual(404, self.call(member=self.a, action="react", id=self.b["id"], kind="thanks")[0])
        self.assertEqual(200, self.call(member=self.a, action="request", nickname="AMBER")[0])
        self.assertEqual(200, self.call(member=self.b, action="accept", id=self.a["id"])[0])
        self.assertEqual(2, self.call(member=self.a, action="list")[1]["links"][0]["cover"])
        self.assertEqual(200, self.call(member=self.a, action="react", id=self.b["id"], kind="thanks")[0])
        self.assertEqual("thanks", self.call(member=self.b, action="inbox")[1]["reactions"][0]["kind"])
        self.assertEqual(200, self.call(member=self.b, action="report", id=self.a["id"], reason="spam")[0])
        self.call(member=self.b, action="block", id=self.a["id"])
        self.assertEqual([], self.call(member=self.b, action="inbox")[1]["reactions"])
        self.assertEqual(self.a["id"], self.call(member=self.b, action="blocked")[1]["links"][0]["id"])

    def test_test_coins_are_isolated_and_idempotent_under_retry(self):
        self.assertEqual(404, self.call(member=self.a, action="wallet_get")[0])
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_COIN_PROMO": "AURORA_TEST"}):
            from concurrent.futures import ThreadPoolExecutor
            with ThreadPoolExecutor(max_workers=4) as pool:
                results = list(pool.map(lambda _: self.call(member=self.a, action="wallet_daily")[1], range(8)))
            self.assertEqual(1, sum(wallet["credited"] for wallet in results))
            self.assertEqual(25, self.call(member=self.a, action="wallet_get")[1]["balance"])
            self.assertEqual(403, self.call(member=self.a, action="wallet_plan")[0])
            for _ in range(2):
                self.call(member=self.a, action="wallet_promo", code="AURORA_TEST")
            wallet = self.call(member=self.a, action="wallet_get")[1]
            self.assertEqual({"daily": 25, "promo": 50}, wallet["origins"])
            self.assertEqual(75, wallet["balance"])
            self.assertEqual(0, self.call(member=self.b, action="wallet_get")[1]["balance"])

    def test_plan_bonus_is_wallet_only(self):
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET plan='pro' WHERE id=?", (self.a["id"],))
            db.execute("UPDATE passes SET plan='pro',expires=4102444800 WHERE digest=?",
                       (service.digest(self.a["credential"]),))
        before = self.call("me", member=self.a)[1]
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1"}):
            first = self.call(member=self.a, action="wallet_plan")[1]
            second = self.call(member=self.a, action="wallet_plan")[1]
            self.assertEqual({"subscription": 15}, first["origins"])
            self.assertFalse(second["credited"])
        self.assertEqual(before, self.call("me", member=self.a)[1])

    def test_wallet_promo_limit_does_not_affect_another_wallet(self):
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_COIN_PROMO": "AURORA_TEST"}):
            for _ in range(8):
                self.assertEqual(400, self.call(member=self.a, action="wallet_promo", code="INCORRECT")[0])
            self.assertEqual(429, self.call(member=self.a, action="wallet_promo", code="AURORA_TEST")[0])
            status, wallet = self.call(member=self.b, action="wallet_promo", code="AURORA_TEST")
            self.assertEqual(200, status)
            self.assertEqual(50, wallet["balance"])

    def test_market_two_account_lifecycle_and_private_showcase(self):
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        outsider = self.call("register")[1]
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            catalog = self.call(member=self.a, action="market_get")[1]["catalog"]
            self.assertEqual(24, len(catalog))
            self.assertTrue(all(offer["active"] is True for offer in catalog))
            self.call(member=self.a, action="wallet_daily")
            buy = dict(action="market_buy", sku="candy_pop", price=20, operation="purchase-crystal-0001")
            status, answer = self.call(member=self.a, **buy)
            self.assertEqual(200, status)
            gift = answer["item"]
            self.assertTrue(self.call(member=self.a, **buy)[1]["duplicate"])
            self.assertEqual(5, self.call(member=self.a, action="wallet_get")[1]["balance"])
            self.assertEqual(409, self.call(member=self.a, **dict(buy, operation="purchase-crystal-0002"))[0])
            send = dict(action="market_send", item=gift, id=self.b["id"], operation="sending-crystal-0001")
            self.assertEqual(200, self.call(member=self.a, **send)[0])
            self.assertEqual(1, self.call(member=self.b, action="summary")[1]["gifts"])
            accept = dict(action="market_accept", item=gift, operation="accept-crystal-0001")
            self.assertEqual(404, self.call(member=outsider, **accept)[0])
            self.assertEqual(200, self.call(member=self.b, **accept)[0])
            history = self.call(member=self.b, action="market_history", item=gift)[1]["history"]
            self.assertEqual([("received", True), ("issued", False)], [(e["event"], e["self"]) for e in history])
            self.assertEqual(404, self.call(member=self.a, action="market_history", item=gift)[0])
            self.assertEqual(0, self.call(member=self.b, action="summary")[1]["gifts"])
            self.assertEqual(200, self.call(member=self.b, action="market_pin", item=gift, operation="pinning-crystal-0001")[0])
            self.assertIs(self.call(member=self.b, action="market_get")[1]["items"][0]["visible"], True)
            self.assertEqual(404, self.call(member=outsider, action="market_showcase", id=self.b["id"])[0])
            showcase = self.call(member=self.a, action="market_showcase", id=self.b["id"])[1]
            self.assertEqual({"items": [{"item": gift, "sku": "candy_pop", "serial": 1}]}, showcase)
            recycle = dict(action="market_recycle", item=gift, operation="recycle-crystal-0001")
            self.assertEqual(404, self.call(member=self.a, **recycle)[0])
            self.assertEqual(200, self.call(member=self.b, **recycle)[0])
            self.assertTrue(self.call(member=self.b, **recycle)[1]["duplicate"])
            self.assertEqual(404, self.call(member=self.b, **dict(recycle, operation="recycle-crystal-0002"))[0])
            wallet = self.call(member=self.b, action="wallet_get")[1]
            self.assertEqual(12, wallet["balance"])
            self.assertEqual({"gift_exchange": 12}, wallet["origins"])
            self.assertEqual([], self.call(member=self.a, action="market_showcase", id=self.b["id"])[1]["items"])
            self.assertIn(-20, [entry["amount"] for entry in self.call(member=self.a, action="wallet_get")[1]["history"]])

    def test_market_decline_after_block_returns_item_without_sharing_sender(self):
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            self.call(member=self.a, action="wallet_daily")
            gift = self.call(member=self.a, action="market_buy", sku="candy_pop", price=20,
                             operation="test-purchase-00001")[1]["item"]
            self.call(member=self.a, action="market_send", item=gift, id=self.b["id"], operation="test-send-gift-00001")
            self.call(member=self.b, action="block", id=self.a["id"])
            incoming = self.call(member=self.b, action="market_get")[1]["incoming"][0]
            self.assertFalse(incoming["can_accept"])
            self.assertNotIn("owner", incoming)
            self.assertEqual(404, self.call(member=self.b, action="market_accept", item=gift, operation="test-accept-00001")[0])
            self.assertEqual(200, self.call(member=self.b, action="market_decline", item=gift, operation="test-decline-00001")[0])
            self.assertIsNone(self.call(member=self.a, action="market_get")[1]["items"][0]["incoming"])

    def test_market_serial_and_single_purchase_use_transaction(self):
        from concurrent.futures import ThreadPoolExecutor
        self.assertEqual(404, self.call(member=self.a, action="market_get")[0])
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            self.call(member=self.a, action="wallet_daily")
            self.call(member=self.b, action="wallet_daily")
            self.assertEqual(409, self.call(member=self.a, action="market_buy", sku="candy_pop", price=1,
                                            operation="wrong-price-command")[0])
            def buy(member):
                return self.call(member=member, action="market_buy", sku="candy_pop", price=20, operation="repeated-purchase-01")
            with ThreadPoolExecutor(max_workers=3) as pool:
                results = list(pool.map(buy, [self.a, self.b, self.a] * 3))
            self.assertTrue(all(code == 200 for code, _ in results))
            self.assertEqual(2, sum(not result["duplicate"] for _, result in results))
            self.assertEqual({1, 2}, {self.call(member=member, action="market_get")[1]["items"][0]["serial"]
                                      for member in (self.a, self.b)})

    def test_control_owner_wallet_cap_and_audit(self):
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='owner' WHERE id=?", (self.a["id"],))
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            self.assertEqual(403, self.call("admin", self.b, action="control_overview")[0])
            for number in range(4):
                request = dict(action="control_credit", id=self.b["id"], amount=250, operation=f"owner-test-credit-{number}")
                self.assertEqual(200, self.call("admin", self.a, **request)[0])
                self.assertEqual(200, self.call("admin", self.a, **request)[0])
            self.assertEqual(429, self.call("admin", self.a, **dict(request, operation="owner-test-credit-excess"))[0])
            self.assertEqual(1000, self.call(member=self.b, action="wallet_get")[1]["balance"])
            events = self.call("admin", self.a, action="audit")[1]["events"]
            self.assertEqual(["control_credit"] * 4, [json.loads(e["change"])["action"] for e in events])

    def test_control_moderation_role_cannot_change_the_economy(self):
        self.profiles(True)
        moderator = self.call("register")[1]
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        self.call(member=self.a, action="report", id=self.b["id"], reason="name")
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='admin' WHERE id=?", (moderator["id"],))
            db.execute("UPDATE members SET role='owner' WHERE id=?", (self.a["id"],))
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            overview = self.call("admin", moderator, action="control_overview")[1]
            report = overview["reports"][0]
            self.assertEqual(self.b["id"], report["id"])
            self.assertNotIn("reporter", report)
            self.assertEqual(403, self.call("admin", moderator, action="control_budget", rewards=25, exchange=12)[0])
            self.assertEqual(403, self.call("admin", moderator, action="control_credit", id=self.b["id"],
                                            amount=50, operation="admin-cannot-credit")[0])
            self.assertEqual(403, self.call("admin", moderator, action="control_reset_profile", id=self.a["id"])[0])
            self.assertEqual(200, self.call("admin", moderator, action="control_reset_profile", id=self.b["id"])[0])
            self.assertFalse(self.call(member=self.b, action="profile_get")[1]["discoverable"])
            self.assertEqual(200, self.call("admin", moderator, action="control_review", report=report["report"])[0])
            self.assertEqual([], self.call("admin", moderator, action="control_overview")[1]["reports"])
            audit = self.call("admin", moderator, action="audit")[1]["events"]
            self.assertEqual(["control_review", "control_reset_profile"], [json.loads(row["change"])["action"] for row in audit])

    def test_nft_catalog_separates_editions_and_preserves_tiers(self):
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            catalog = self.call(member=self.a, action="market_get")[1]["catalog"]
            maxwell = [row for row in catalog if row["collection"] == "Maxwell"]
            kotost = [row for row in catalog if row["collection"] == "Mister Kotost Jir"]
            for collection in (maxwell, kotost):
                self.assertEqual(8, len({row["skin"] for row in collection}))
                self.assertTrue(all(row["edition"] > 0 and row["kind"] == "nft" for row in collection))
                self.assertEqual("Laser Vision", max(collection, key=lambda row: row["price"])["skin"])
                self.assertEqual("Original", min(collection, key=lambda row: row["price"])["skin"])
            self.assertLess(max(row["price"] for row in catalog if row["kind"] == "gift"), min(row["price"] for row in maxwell))
            self.assertLess(max(row["price"] for row in maxwell), min(row["price"] for row in kotost))

    def test_nft_serial_limit_transfer_and_ownership_history(self):
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='owner' WHERE id=?", (self.a["id"],))
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            for number in range(2):
                self.call("admin",self.a,action="control_credit",id=self.a["id"],amount=250,operation=f"test-nft-budget-{number}")
            self.assertEqual(400,self.call("admin",self.a,action="control_gift",id="maxwell_original",price=230,
                                         edition=0,collection="Maxwell",active=True)[0])
            self.assertEqual(200,self.call("admin",self.a,action="control_gift",id="maxwell_original",price=230,
                                         edition=1,collection="Maxwell",active=True)[0])
            order = dict(action="market_buy",sku="maxwell_original",price=230,operation="test-nft-issue-01")
            gift=self.call(member=self.a,**order)[1]["item"]
            self.assertTrue(self.call(member=self.a,**order)[1]["duplicate"])
            self.assertEqual(409,self.call(member=self.a,**dict(order,operation="test-nft-issue-02"))[0])
            self.assertEqual(200,self.call(member=self.a,action="market_send",item=gift,
                                         id=self.b["id"],operation="test-nft-send-010")[0])
            self.assertEqual(200,self.call(member=self.b,action="market_accept",item=gift,operation="test-nft-accept-01")[0])
            self.assertEqual([True,False],[e["self"] for e in self.call(member=self.b,action="market_history",item=gift)[1]["history"]])
            self.assertEqual(404,self.call(member=self.a,action="market_history",item=gift)[0])

    def test_control_catalog_and_budgets_preserve_exchange_for_existing_gifts(self):
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET role='owner' WHERE id=?", (self.a["id"],))
        with patch.dict(os.environ, {"REMESH_TEST_COINS": "1", "REMESH_TEST_MARKET": "1"}):
            self.assertEqual(200, self.call("admin", self.a, action="control_create_gift", id="test_edition",
                title="Вечер Севера", art="moon", rarity="rare", collection="Север", edition=1, price=20, active=True)[0])
            offer = self.call(member=self.b, action="market_get")[1]["catalog"][-1]
            self.assertEqual(("test_edition", "moon"), (offer["sku"], offer["art"]))
            self.assertEqual(200, self.call("admin", self.a, action="control_budget", rewards=25, exchange=12)[0])
            self.assertTrue(self.call(member=self.b, action="wallet_daily")[1]["credited"])
            self.assertFalse(self.call(member=self.b, action="wallet_daily")[1]["credited"])
            self.assertEqual(429, self.call(member=self.a, action="wallet_daily")[0])
            gift = self.call(member=self.b, action="market_buy", sku="test_edition", price=20,
                             operation="limited-edition-order")[1]["item"]
            self.assertEqual(409, self.call("admin", self.a, action="control_budget", rewards=25, exchange=11)[0])
            self.assertEqual(409, self.call(member=self.b, action="market_buy", sku="test_edition", price=20,
                                            operation="sold-out-edition-order")[0])
            self.assertEqual(200, self.call(member=self.b, action="market_recycle", item=gift,
                                            operation="recycling-test-edition")[0])
            self.assertEqual(200, self.call("admin", self.a, action="control_budget", rewards=25, exchange=0)[0])
            self.assertEqual(17, self.call(member=self.b, action="wallet_get")[1]["balance"])

    def test_banned_member_cannot_receive_social_reactions(self):
        self.profiles(True)
        self.call(member=self.a, action="request", id=self.b["id"])
        self.call(member=self.b, action="accept", id=self.a["id"])
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE members SET banned=1 WHERE id=?", (self.b["id"],))
        status, _ = self.call(member=self.a, action="react", id=self.b["id"], kind="thanks")
        self.assertEqual(404, status)

    def test_failed_lookups_also_count_towards_the_budget(self):
        self.profiles(False)
        for attempt in range(8):
            self.assertEqual(200, self.call(member=self.a, action="request", id=f"{attempt:012x}")[0])
        self.assertEqual(429, self.call(member=self.a, action="request", id=self.b["id"])[0])


if __name__ == "__main__":
    unittest.main()
