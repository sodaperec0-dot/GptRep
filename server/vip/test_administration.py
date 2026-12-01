"""Run with: python -m unittest discover -s server/vip -p test_*.py"""
import io
import json
import os
import sqlite3
import tempfile
import time
import unittest
from unittest.mock import patch
from concurrent.futures import ThreadPoolExecutor
import service


class AdministrationTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.env = patch.dict(os.environ, {"REMESH_VIP_DB": self.directory.name + "/vip.db"})
        self.env.start()
        # Simulate the production database before administration existed.
        with service.closing(sqlite3.connect(os.environ["REMESH_VIP_DB"])) as db, db:
            db.execute("CREATE TABLE passes(digest TEXT PRIMARY KEY,expires INTEGER NOT NULL,daily_limit INTEGER NOT NULL,used_day TEXT DEFAULT '',used INTEGER DEFAULT 0)")
            db.execute("INSERT INTO passes VALUES(?,?,?,'',0)", (service.digest("legacy"), int(time.time()) + 10000, 20))
        with service.closing(service.database()) as db, db:
            self.owner = self.member(db, "owner", "owner")
            self.admin = self.member(db, "admin", "admin")
            self.user = self.member(db, "user", "user")

    def tearDown(self):
        self.env.stop()
        self.directory.cleanup()

    def member(self, db, token, role):
        db.execute("INSERT INTO passes(digest,expires,daily_limit) VALUES(?,?,?)", (service.digest(token), int(time.time()) + 10000, 20))
        member_id = {"owner": "111111111111", "admin": "222222222222", "user": "333333333333"}[role]
        db.execute("INSERT INTO members(id,token_digest,role) VALUES(?,?,?)", (member_id, service.digest(token), role))
        return member_id

    def call(self, route, token=None, **body):
        encoded = json.dumps(body).encode()
        return service.handle({"REQUEST_METHOD": "POST", "PATH_INFO": "/v1/" + route,
            "CONTENT_LENGTH": str(len(encoded)), "wsgi.input": io.BytesIO(encoded),
            "HTTP_AUTHORIZATION": "Bearer " + token if token else ""})

    def test_legacy_invitation_preserved_and_id_stable(self):
        first = self.call("me", "legacy")
        self.assertEqual(first, self.call("me", "legacy"))
        self.assertEqual(first[1]["role"], "user")
        self.assertEqual(service.reserve("legacy",service.MODEL,4000)[0], 200)

    def test_wsgi_serializes_credentials_and_role(self):
        for route, token in [("register", ""), ("me", "owner")]:
            statuses = []
            body = b"{}"
            response = service.application({"REQUEST_METHOD": "POST", "PATH_INFO": "/v1/" + route,
                "CONTENT_LENGTH": "2", "wsgi.input": io.BytesIO(body),
                "HTTP_AUTHORIZATION": "Bearer " + token}, lambda status, headers: statuses.append(status))
            payload = json.loads(b"".join(response))
            self.assertEqual(statuses, ["200 OK"])
            self.assertIn("id", payload)
            self.assertIn("role", payload)
            if route == "register":
                self.assertEqual(self.call("me", payload["credential"])[0], 200)

    def test_user_cannot_read_or_grant_admin_rights(self):
        self.assertEqual(self.call("admin", "user", id=self.user, action="make_admin")[0], 403)
        self.assertEqual(self.call("admin", "user", id=self.owner, action="lookup")[0], 403)
        self.assertEqual(self.call("admin", "bad", id=self.user, action="grant")[0], 403)

    def test_owner_adds_and_removes_administrator_immediately(self):
        self.assertEqual(self.call("admin", "owner", id=self.user, action="make_admin")[1]["role"], "admin")
        self.assertEqual(self.call("admin", "user", id=self.admin, action="lookup")[0], 200)
        self.assertEqual(self.call("admin", "owner", id=self.user, action="remove_admin")[1]["role"], "user")
        self.assertEqual(self.call("admin", "user", id=self.admin, action="lookup")[0], 403)

    def test_admin_cannot_delegate_or_modify_owner(self):
        self.assertEqual(self.call("admin", "admin", id=self.user, action="make_admin")[0], 403)
        self.assertEqual(self.call("admin", "admin", id=self.admin, action="revoke")[0], 403)
        self.assertEqual(self.call("admin", "owner", id=self.owner, action="remove_admin")[0], 403)

    def test_grant_and_revoke_affect_assistant(self):
        status, data = self.call("admin", "admin", id=self.user, action="grant", plan="ultra", days=30, daily_limit=60)
        self.assertEqual(status, 200)
        self.assertEqual(data["plan"], "ultra")
        self.assertEqual(data["daily_limit"], 220000)
        self.assertEqual(service.reserve("user",service.MODEL,4000)[0], 200)
        self.assertEqual(self.call("admin", "admin", id=self.user, action="revoke")[0], 200)
        self.assertEqual(service.reserve("user",service.MODEL,4000)[0], 403)
        self.assertEqual(self.call("me", "user")[0], 200)

    def test_bad_limits_and_unknown_users(self):
        for days, limit in [(0, 20), (367, 20), (10, 0), (True, 20)]:
            self.assertEqual(self.call("admin", "owner", id=self.user, action="grant", plan="pro", days=days, daily_limit=limit)[0], 400)
        self.assertEqual(self.call("admin", "owner", id="ffffffffffff", action="lookup")[0], 404)

    def test_registered_id_is_free_and_cannot_self_elevate(self):
        status, data = self.call("register", role="owner", plan="ultra")
        self.assertEqual(status, 200)
        token = data["credential"]
        self.assertEqual(self.call("me", token)[1]["role"], "user")
        self.assertEqual(service.reserve(token,service.MODEL,4000)[0], 403)

    def test_quota_reservation_serializes_concurrent_requests(self):
        with service.closing(service.database()) as db, db:
            db.execute("UPDATE passes SET daily_limit=1 WHERE digest=?", (service.digest("user"),))
        with ThreadPoolExecutor(max_workers=4) as pool:
            codes = list(pool.map(lambda _: service.reserve("user",service.MODEL,4000)[0], range(4)))
        self.assertEqual(codes.count(200), 1)
        self.assertEqual(codes.count(429), 3)

    def test_mutations_audited_without_credentials(self):
        self.call("admin", "owner", id=self.user, action="grant", plan="pro", days=30, daily_limit=20)
        with service.closing(service.database()) as db:
            rows = db.execute("SELECT actor,target,action FROM audit").fetchall()
        self.assertEqual(len(rows), 1)
        self.assertEqual(rows[0][:2], (self.owner, self.user))

if __name__ == "__main__":
    unittest.main()
