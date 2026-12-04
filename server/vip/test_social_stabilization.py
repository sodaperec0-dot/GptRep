import json
import os
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from contextlib import closing
from unittest.mock import patch
from wsgiref.simple_server import WSGIRequestHandler, make_server

import service


class QuietHandler(WSGIRequestHandler):
    def log_message(self, *args):
        pass


class SocialStabilizationTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        flags = patch.dict(os.environ, {
            "REMESH_VIP_DB": f"{folder.name}/accounts.sqlite3",
            "REMESH_SOCIAL_ENABLED": "1",
            "REMESH_TEST_COINS": "1",
            "REMESH_TEST_MARKET": "1",
        })
        flags.start()
        self.addCleanup(flags.stop)
        self.server = make_server("127.0.0.1", 0, service.application, handler_class=QuietHandler)
        thread = threading.Thread(target=self.server.serve_forever)
        thread.start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(thread.join)
        self.addCleanup(self.server.shutdown)
        self.a = self.call("register")
        self.b = self.call("register")

    def call(self, route="social", actor=None, status=200, **body):
        headers = {"Content-Type": "application/json"}
        if actor is not None:
            headers["Authorization"] = f"Bearer {actor['credential']}"
        url = f"http://127.0.0.1:{self.server.server_port}/v1/{route}"
        request = urllib.request.Request(url, json.dumps(body).encode(), headers)
        try:
            response = urllib.request.urlopen(request, timeout=4)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            self.assertEqual(status, response.code, body.get("action"))
            return json.load(response)

    def prepare_profiles(self):
        for member, alias in ((self.a, "Sender Test"), (self.b, "Receiver Test")):
            self.assertEqual(member["id"], self.call(actor=member, action="profile_get")["id"])
            self.call(actor=member, action="profile_save", alias=alias, public_profile=True, discoverable=True)

    def test_retry_checkout_and_open_after_login(self):
        self.prepare_profiles()
        self.assertEqual("Receiver Test", self.call(actor=self.a, action="profile_lookup", term=self.b["id"])["alias"])
        self.call(actor=self.a, action="request", id=self.b["id"])
        self.call(actor=self.b, action="accept", id=self.a["id"])
        self.assertEqual("friend", self.call(actor=self.a, action="list")["links"][0]["status"])
        self.call(actor=self.a, action="wallet_daily")
        offer = dict(action="market_gift", id=self.b["id"], sku="candy_pop", price=20, operation="test-checkout-retry-1")
        checkout = self.call(actor=self.a, **offer)
        self.assertTrue(self.call(actor=self.a, **offer)["duplicate"])
        self.assertEqual(5, self.call(actor=self.a, action="market_get")["balance"])
        self.assertEqual([checkout["item"]], [row["item"] for row in self.call(actor=self.b, action="market_get")["incoming"]])
        opening = dict(action="market_accept", item=checkout["item"], operation="test-open-retry-0001")
        self.call(actor=self.a, status=404, **opening)
        self.call(actor=self.b, **opening)
        self.assertTrue(self.call(actor=self.b, **opening)["duplicate"])
        self.assertEqual(self.b["id"], self.call("me", self.b)["id"])
        after_restart = self.call(actor=self.b, action="market_get")
        self.assertEqual([], after_restart["incoming"])
        self.assertEqual([checkout["item"]], [row["item"] for row in after_restart["items"]])

    def test_rejected_send_rolls_back_purchase_and_balance(self):
        self.prepare_profiles()
        self.call(actor=self.a, action="wallet_daily")
        self.call(actor=self.a, action="request", id=self.b["id"])
        self.call(actor=self.b, action="accept", id=self.a["id"])
        original = service.social_market.capacity_reached
        with patch.object(service.social_market, "capacity_reached",
                          side_effect=lambda db, actor: actor == self.b["id"] or original(db, actor)):
            receipt = self.call(actor=self.a, status=409, action="market_gift", id=self.b["id"],
                                sku="candy_pop", price=20, operation="test-unavailable-0001")
        self.assertEqual("gift_limit", receipt["error"])
        self.assertEqual(25, self.call(actor=self.a, action="market_get")["balance"])
        self.assertEqual([], self.call(actor=self.a, action="market_get")["items"])
        self.assertEqual([], self.call(actor=self.b, action="market_get")["incoming"])
        with closing(service.database()) as db:
            self.assertEqual(0, db.execute("select count(*) from test_gift_requests").fetchone()[0])

    def test_profile_visibility_and_membership_authentication(self):
        self.prepare_profiles()
        self.call(status=403, action="profile_get")
        self.call(actor=self.b, action="profile_save", alias="Receiver Test", discoverable=False, public_profile=False)
        self.call(actor=self.a, status=404, action="profile_lookup", term=self.b["id"])
        self.assertEqual("Receiver Test", self.call(actor=self.b, action="profile_get")["alias"])

