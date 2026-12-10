"""Test-only collectibles. The caller holds an immediate SQLite transaction."""

import os
import re
import time


GIFTS = (
    ("crystal", "Изумрудное сердце", "Свет в стекле", "common", 20, 0),
    ("frost", "Снежная грань", "Свет в стекле", "common", 25, 0),
    ("jelly", "Лиловая медуза", "Глубина", "rare", 45, 500),
    ("compass", "Северный компас", "Полярная ночь", "rare", 45, 500),
    ("moon", "Тихая луна", "Полярная ночь", "rare", 50, 450),
    ("planet", "Орбита Авроры", "Полярная ночь", "legendary", 125, 120),
    ("fox", "Бумажный лис", "Гербарий", "common", 25, 0),
    ("drop", "Мятная капля", "Глубина", "common", 25, 0),
    ("star", "Золотой север", "Полярная ночь", "epic", 75, 250),
    ("pine", "Сосна во льду", "Гербарий", "rare", 45, 500),
    ("crown", "Нефритовая корона", "Свет в стекле", "legendary", 150, 80),
    ("feather", "Перо феникса", "Гербарий", "epic", 75, 240),
    ("hourglass", "Пески сумерек", "Полярная ночь", "epic", 80, 210),
    ("flower", "Сиреневый ирис", "Гербарий", "common", 25, 0),
    ("lantern", "Маяк глубин", "Глубина", "rare", 50, 400),
    ("prism", "Мятная призма", "Свет в стекле", "rare", 45, 500),
    ("shell", "Изумрудная раковина", "Глубина", "common", 25, 0),
    ("comet", "Полярная комета", "Полярная ночь", "epic", 85, 200),
    ("book", "Книга созвездий", "Свет в стекле", "epic", 90, 180),
    ("knot", "Узел бесконечности", "Глубина", "legendary", 140, 90),
)

NEW_GIFTS = (
    ("soundwave", "Soundwave", "ReMesh Gifts", "epic", 100, 600),
    ("cozy_socks", "Cozy Socks", "ReMesh Gifts", "common", 25, 0),
    ("sweet_freeze", "Sweet Freeze", "ReMesh Gifts", "common", 30, 0),
    ("candy_pop", "Candy Pop", "ReMesh Gifts", "common", 20, 0),
    ("aurora_bloom", "Aurora Bloom", "ReMesh Gifts", "rare", 50, 850),
    ("berry_delight", "Berry Delight", "ReMesh Gifts", "rare", 65, 750),
    ("emerald", "Emerald", "ReMesh Gifts", "legendary", 175, 240),
    ("urban_backpack", "Urban Backpack", "ReMesh Gifts", "epic", 120, 500),
)

NFT_SKINS = (
    ("maxwell_original", "Original", "Maxwell", "common", 230, 300),
    ("maxwell_midnight", "Midnight", "Maxwell", "rare", 280, 165),
    ("maxwell_afterhours", "After Hours", "Maxwell", "rare", 310, 140),
    ("maxwell_sonar", "Sonar", "Maxwell", "epic", 345, 110),
    ("maxwell_sakura", "Sakura Wayfarer", "Maxwell", "epic", 375, 85),
    ("maxwell_violet", "Violet Phantom", "Maxwell", "epic", 420, 60),
    ("maxwell_cosmic", "Cosmic Orbit", "Maxwell", "legendary", 470, 40),
    ("maxwell_laser", "Laser Vision", "Maxwell", "legendary", 550, 12),
    ("kotost_original", "Original", "Mister Kotost Jir", "common", 650, 220),
    ("kotost_night_mix", "Night Mix", "Mister Kotost Jir", "rare", 740, 125),
    ("kotost_trailblazer", "Trailblazer", "Mister Kotost Jir", "rare", 790, 105),
    ("kotost_cyber", "Cyber Courier", "Mister Kotost Jir", "epic", 850, 80),
    ("kotost_starfaring", "Starfarer", "Mister Kotost Jir", "epic", 920, 60),
    ("kotost_crystal", "Prism Heart", "Mister Kotost Jir", "epic", 1000, 42),
    ("kotost_royal", "Royal Plush", "Mister Kotost Jir", "legendary", 1150, 24),
    ("kotost_laser", "Laser Vision", "Mister Kotost Jir", "legendary", 1450, 8),
)

ALL_GIFTS = NEW_GIFTS + NFT_SKINS + GIFTS
NFT_KEYS = {row[0] for row in NFT_SKINS}
MAX_PRICE = 100000


def enabled():
    return os.environ.get("REMESH_TEST_COINS") == "1" and os.environ.get("REMESH_TEST_MARKET") == "1"


def ensure_ledger(db):
    db.execute("""CREATE TABLE IF NOT EXISTS test_coin_ledger (
        id INTEGER PRIMARY KEY, wallet TEXT NOT NULL, operation TEXT NOT NULL,
        source TEXT NOT NULL, amount INTEGER NOT NULL CHECK(amount>0), at INTEGER NOT NULL,
        UNIQUE(wallet,operation))""")
    db.execute("CREATE INDEX IF NOT EXISTS test_coin_wallet ON test_coin_ledger(wallet,id)")
    db.execute("""CREATE TABLE IF NOT EXISTS test_coin_spends (
        id INTEGER PRIMARY KEY, wallet TEXT NOT NULL, operation TEXT NOT NULL,
        source TEXT NOT NULL, amount INTEGER NOT NULL CHECK(amount>0), at INTEGER NOT NULL,
        UNIQUE(wallet,operation))""")


def wallet_totals(db, identity):
    origins = dict(db.execute("SELECT source,SUM(amount) FROM test_coin_ledger WHERE wallet=? GROUP BY source", (identity,)))
    spent = db.execute("SELECT COALESCE(SUM(amount),0) FROM test_coin_spends WHERE wallet=?", (identity,)).fetchone()[0]
    return sum(origins.values()) - spent, origins


def ensure_market(db):
    if db.execute("""SELECT 1 FROM sqlite_master WHERE type='table' AND name='remesh_catalog_v1'""").fetchone():
        return
    ensure_ledger(db)
    db.execute("""CREATE TABLE IF NOT EXISTS test_gift_catalog (
        sku TEXT PRIMARY KEY, title TEXT NOT NULL, collection TEXT NOT NULL,
        rarity TEXT NOT NULL, price INTEGER NOT NULL, edition INTEGER NOT NULL,
        issued INTEGER NOT NULL DEFAULT 0, active INTEGER NOT NULL DEFAULT 1)""")
    if "art" not in {row[1] for row in db.execute("PRAGMA table_info(test_gift_catalog)")}:
        db.execute("ALTER TABLE test_gift_catalog ADD COLUMN art TEXT")
    db.executemany("""INSERT INTO test_gift_catalog(sku,title,collection,rarity,price,edition,active)
        VALUES(?,?,?,?,?,?,?) ON CONFLICT(sku) DO NOTHING""",
        [(*gift, int(gift not in GIFTS)) for gift in ALL_GIFTS])
    db.execute("""CREATE TABLE IF NOT EXISTS test_gift_items (
        id INTEGER PRIMARY KEY, sku TEXT NOT NULL, serial INTEGER NOT NULL, price INTEGER NOT NULL,
        buyer TEXT NOT NULL, order_key TEXT NOT NULL, owner TEXT NOT NULL, recipient TEXT,
        visible INTEGER NOT NULL DEFAULT 0, recycled INTEGER NOT NULL DEFAULT 0,
        UNIQUE(sku,serial), UNIQUE(buyer,order_key))""")
    db.execute("CREATE INDEX IF NOT EXISTS test_gift_owner ON test_gift_items(owner,id)")
    db.execute("CREATE INDEX IF NOT EXISTS test_gift_recipient ON test_gift_items(recipient,id)")
    db.execute("""CREATE TABLE IF NOT EXISTS test_gift_requests (
        actor TEXT NOT NULL, request TEXT NOT NULL, action TEXT NOT NULL, item INTEGER NOT NULL,
        target TEXT, PRIMARY KEY(actor,request))""")
    db.execute("""CREATE TABLE IF NOT EXISTS test_gift_ownership (
        id INTEGER PRIMARY KEY, item INTEGER NOT NULL, owner TEXT NOT NULL,
        event TEXT NOT NULL, at INTEGER NOT NULL)""")
    db.execute("CREATE INDEX IF NOT EXISTS test_gift_ownership_item ON test_gift_ownership(item,id)")
    db.execute("""CREATE TABLE IF NOT EXISTS test_gift_variants (
        sku TEXT PRIMARY KEY, base TEXT NOT NULL, skin TEXT NOT NULL, UNIQUE(base,skin COLLATE NOCASE))""")
    db.execute("CREATE TABLE IF NOT EXISTS remesh_catalog_v1 (marker INTEGER)")


def budgets(db):
    db.execute("""CREATE TABLE IF NOT EXISTS test_coin_budget (
        id INTEGER PRIMARY KEY CHECK(id=1), rewards INTEGER NOT NULL, exchange INTEGER NOT NULL)""")
    return db.execute("SELECT rewards,exchange FROM test_coin_budget WHERE id=1").fetchone() or (50000, 100000)


def exchange_liability(db):
    return db.execute("SELECT COALESCE(SUM(price*3/5),0) FROM test_gift_items WHERE recycled=0").fetchone()[0]


def rewards_today(db, now):
    midnight = now - now % 86400
    return db.execute("""SELECT COALESCE(SUM(amount),0) FROM test_coin_ledger
        WHERE source IN ('daily','subscription','promo','control') AND at>=?""", (midnight,)).fetchone()[0]


def catalog(db):
    fields = ("sku", "title", "collection", "rarity", "price", "edition", "issued", "active", "art")
    rows = db.execute("""SELECT c.sku,title,collection,rarity,price,edition,issued,active,COALESCE(art,c.sku),
        v.base,v.skin FROM test_gift_catalog c LEFT JOIN test_gift_variants v ON v.sku=c.sku ORDER BY c.rowid""")
    data = [dict(zip(fields, row), active=bool(row[7]), kind="nft" if row[0] in NFT_KEYS else "gift",
                 base=row[9] or row[0], skin=row[10] or (row[1] if row[0] in NFT_KEYS else "Original")) for row in rows]
    order = {row[0]: index for index,row in enumerate(ALL_GIFTS)}
    return sorted(data, key=lambda gift: order.get(gift["sku"], len(order)))


def items(db, condition, identity):
    fields = ("item", "sku", "serial", "price", "owner", "incoming", "visible")
    rows = db.execute(f"""SELECT id,sku,serial,price,owner,recipient,visible
        FROM test_gift_items WHERE recycled=0 AND ({condition}) ORDER BY id DESC LIMIT 100""", (identity,))
    return [dict(zip(fields, row), visible=bool(row[6])) for row in rows]


def friends(db, actor, target):
    return db.execute("""SELECT 1 FROM social_links l JOIN members m ON m.id=? AND m.banned=0
        WHERE l.low_id=min(?,?) AND l.high_id=max(?,?) AND l.accepted=1
        AND NOT EXISTS (SELECT 1 FROM social_blocks WHERE (actor=? AND target=?) OR (actor=? AND target=?))""",
        (target, actor, target, actor, target, actor, target, target, actor)).fetchone() is not None


def capacity_reached(db, identity):
    count = db.execute("""SELECT COUNT(*) FROM test_gift_items
        WHERE recycled=0 AND (owner=? OR recipient=?)""", (identity, identity)).fetchone()[0]
    return count >= 100


def action(db, identity, data):
    if not enabled():
        return 404, {"error": "market_disabled"}
    ensure_market(db)
    name = data["action"]
    if name == "market_gift":
        return gift_checkout(db, identity, data)
    if name == "market_get":
        mine = items(db, "owner=?", identity)
        incoming = items(db, "recipient=?", identity)
        # Pending gifts from unavailable friends can be declined, with the sender's identity redacted.
        for gift in incoming:
            gift["can_accept"] = friends(db, identity, gift["owner"])
            if not gift["can_accept"]:
                gift.pop("owner")
        return 200, {"catalog": [gift for gift in catalog(db) if gift["active"] or gift["issued"] or gift["kind"] == "nft"],
                     "items": mine, "incoming": incoming, "balance": wallet_totals(db, identity)[0]}
    if name == "market_showcase":
        target = data.get("id")
        if not isinstance(target, str) or not re.fullmatch(r"[0-9a-f]{12}", target):
            return 400, {"error": "invalid_id"}
        if target != identity and not friends(db, identity, target):
            return 404, {"error": "link_required"}
        return 200, {"items": [dict(item=gift["item"], sku=gift["sku"], serial=gift["serial"])
                               for gift in items(db, "owner=? AND visible=1 AND recipient IS NULL", target)][:12]}
    if name == "market_history":
        item = data.get("item")
        if type(item) is not int or not 1 <= item <= 2**63 - 1:
            return 400, {"error": "invalid_item"}
        if not db.execute("SELECT 1 FROM test_gift_items WHERE id=? AND owner=? AND recycled=0",
                          (item, identity)).fetchone():
            return 404, {"error": "gift_unavailable"}
        rows = db.execute("""SELECT event,at,owner=? FROM test_gift_ownership WHERE item=?
                             ORDER BY id DESC LIMIT 100""", (identity,item))
        return 200, {"history": [{"event": event, "at": at, "self": bool(own)} for event, at, own in rows]}
    if name not in ("market_buy", "market_send", "market_accept", "market_decline", "market_pin", "market_unpin", "market_recycle"):
        return 400, {"error": "invalid_action"}
    operation = data.get("operation")
    if not isinstance(operation, str) or not re.fullmatch(r"[a-zA-Z0-9_-]{16,64}", operation):
        return 400, {"error": "invalid_operation"}
    subject = data.get("sku") if name == "market_buy" else data.get("id") if name == "market_send" else None
    item = data.get("item", 0) if name != "market_buy" else 0
    if type(item) is not int or not 0 <= item <= 2**63 - 1 or (subject is not None and not isinstance(subject, str)):
        return 400, {"error": "invalid_item"}
    prior = db.execute("SELECT action,item,target FROM test_gift_requests WHERE actor=? AND request=?",
                       (identity, operation)).fetchone()
    if prior:
        if (prior[0], 0 if name == "market_buy" else prior[1], prior[2]) != (name, item, subject):
            return 409, {"error": "operation_conflict"}
        return 200, {"item": prior[1], "duplicate": True}
    if name == "market_buy":
        expected_price = data.get("price")
        if type(expected_price) is not int or not 1 <= expected_price <= MAX_PRICE:
            return 400, {"error": "invalid_price"}
        offer = db.execute("SELECT price,edition,issued FROM test_gift_catalog WHERE sku=? AND active=1",
                           (subject,)).fetchone()
        if not offer or (offer[1] and offer[2] >= offer[1]):
            return 409, {"error": "edition_closed"}
        if offer[0] != expected_price:
            return 409, {"error": "price_changed"}
        if capacity_reached(db, identity):
            return 409, {"error": "gift_limit"}
        if wallet_totals(db, identity)[0] < offer[0]:
            return 409, {"error": "insufficient_coins"}
        if exchange_liability(db) + offer[0] * 3 // 5 > budgets(db)[1]:
            return 429, {"error": "exchange_budget"}
        db.execute("INSERT INTO test_coin_spends(wallet,operation,source,amount,at) VALUES(?,?,?,?,?)",
                   (identity, operation, "market", offer[0], int(time.time())))
        db.execute("UPDATE test_gift_catalog SET issued=issued+1 WHERE sku=?", (subject,))
        item = db.execute("""INSERT INTO test_gift_items(sku,serial,price,buyer,order_key,owner)
            VALUES(?,?,?,?,?,?)""", (subject, offer[2] + 1, offer[0], identity, operation, identity)).lastrowid
        db.execute("INSERT INTO test_gift_ownership(item,owner,event,at) VALUES(?,?,?,?)",
                   (item, identity, "issued", int(time.time())))
    else:
        row = db.execute("SELECT owner,recipient,price FROM test_gift_items WHERE id=? AND recycled=0", (item,)).fetchone()
        if not row:
            return 404, {"error": "gift_unavailable"}
        owner, recipient, cost = row
        if name in ("market_accept", "market_decline"):
            if recipient != identity or (name == "market_accept" and not friends(db, identity, owner)):
                return 404, {"error": "gift_unavailable"}
            db.execute("UPDATE test_gift_items SET owner=?,recipient=NULL WHERE id=?",
                       (identity if name == "market_accept" else owner, item))
            if name == "market_accept":
                db.execute("INSERT INTO test_gift_ownership(item,owner,event,at) VALUES(?,?,?,?)",
                           (item, identity, "received", int(time.time())))
        elif owner != identity or recipient is not None:
            return 404, {"error": "gift_unavailable"}
        elif name == "market_send":
            if not subject or not re.fullmatch(r"[0-9a-f]{12}", subject) or not friends(db, identity, subject):
                return 404, {"error": "link_required"}
            if capacity_reached(db, subject):
                return 409, {"error": "gift_limit"}
            db.execute("UPDATE test_gift_items SET recipient=?,visible=0 WHERE id=?", (subject, item))
        elif name == "market_recycle":
            db.execute("UPDATE test_gift_items SET recycled=1,visible=0 WHERE id=?", (item,))
            refund = cost * 3 // 5
            if refund:
                db.execute("INSERT INTO test_coin_ledger(wallet,operation,source,amount,at) VALUES(?,?,?,?,?)",
                           (identity, f"gift-recycle:{item}", "gift_exchange", refund, int(time.time())))
        else:
            if name == "market_pin" and db.execute("SELECT COUNT(*) FROM test_gift_items WHERE owner=? AND visible=1 AND id<>?", (identity, item)).fetchone()[0] >= 12:
                return 409, {"error": "showcase_full"}
            db.execute("UPDATE test_gift_items SET visible=? WHERE id=?", (name == "market_pin", item))
    db.execute("INSERT INTO test_gift_requests VALUES(?,?,?,?,?)", (identity, operation, name, item, subject))
    return 200, {"item": item, "duplicate": False}



def gift_checkout(db, identity, data):
    """Atomically purchase and send using the existing price, ownership and friend checks."""
    operation, target, sku = (data.get(key) for key in ("operation", "id", "sku"))
    if not isinstance(operation, str) or not re.fullmatch(r"[a-zA-Z0-9_-]{16,55}", operation):
        return 400, {"error": "invalid_operation"}
    if (not isinstance(target, str) or not re.fullmatch(r"[0-9a-f]{12}", target)
            or not isinstance(sku, str) or not re.fullmatch(r"[a-z0-9_]{1,40}", sku)):
        return 400, {"error": "invalid_item"}
    subject = f"{target}:{sku}"
    prior = db.execute("SELECT action,item,target FROM test_gift_requests WHERE actor=? AND request=?",
                       (identity, operation)).fetchone()
    if prior:
        if (prior[0], prior[2]) != ("market_gift", subject):
            return 409, {"error": "operation_conflict"}
        return 200, {"item": prior[1], "duplicate": True}
    if not friends(db, identity, target):
        return 404, {"error": "link_required"}

    db.execute("SAVEPOINT gift_checkout")
    status, response = action(db, identity, {
        "action": "market_buy", "sku": sku, "price": data.get("price"), "operation": operation + "_buy",
    })
    if status == 200:
        status, response = action(db, identity, {
            "action": "market_send", "id": target, "item": response["item"], "operation": operation + "_send",
        })
    if status != 200:
        db.execute("ROLLBACK TO gift_checkout")
    else:
        db.execute("INSERT INTO test_gift_requests VALUES(?,?,?,?,?)",
                   (identity, operation, "market_gift", response["item"], subject))
    db.execute("RELEASE gift_checkout")
    return status, response
