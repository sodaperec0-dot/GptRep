"""WSGI service for the ReMesh invitation beta. Secrets and quotas stay on the server."""
import argparse
import hashlib
import json
import os
import secrets
import sqlite3
import time
import urllib.request
from contextlib import closing
from datetime import timezone, datetime


def database():
    db = sqlite3.connect(os.environ.get("REMESH_VIP_DB", "vip.sqlite3"), timeout=5)
    db.execute("""CREATE TABLE IF NOT EXISTS passes (
        digest TEXT PRIMARY KEY, expires INTEGER NOT NULL, daily_limit INTEGER NOT NULL,
        used_day TEXT DEFAULT '', used INTEGER DEFAULT 0)""")
    return db


def digest(token):
    return hashlib.sha256(token.encode()).hexdigest()


def reserve(token):
    today = datetime.now(timezone.utc).date().isoformat()
    with closing(database()) as db, db:
        db.execute("BEGIN IMMEDIATE")
        row = db.execute("SELECT expires,daily_limit,used_day,used FROM passes WHERE digest=?", (digest(token),)).fetchone()
        if not row or row[0] <= time.time():
            return 403
        used = row[3] if row[2] == today else 0
        if used >= row[1]:
            return 429
        db.execute("UPDATE passes SET used_day=?,used=? WHERE digest=?", (today, used + 1, digest(token)))
    return 200


def handle(env):
    if env["REQUEST_METHOD"] != "POST" or env["PATH_INFO"] != "/v1/assist":
        return 404, {}
    authorization = env.get("HTTP_AUTHORIZATION", "")
    if not authorization.startswith("Bearer ") or len(authorization) > 120:
        return 403, {}
    try:
        length = int(env.get("CONTENT_LENGTH") or 0)
        if not 0 < length <= 32768:
            return 413, {}
        question = json.loads(env["wsgi.input"].read(length))["question"]
        if not isinstance(question, str) or not question.strip() or len(question) > 6000:
            return 400, {}
    except (ValueError, TypeError, KeyError):
        return 400, {}
    key = os.getenv("DEEPSEEK_API_KEY")
    if not key:
        return 503, {}
    status = reserve(authorization[7:])
    if status != 200:
        return status, {}
    payload = {"model": os.getenv("DEEPSEEK_MODEL", "deepseek-flash"), "max_tokens": 1800,
               "messages": [{"role": "system", "content": "Ты учебный помощник ReMesh. Отвечай по-русски. Разбирай условие и объясняй решение по шагам. Если данных мало, задай вопрос."},
                            {"role": "user", "content": question}]}
    req = urllib.request.Request("https://api.deepseek.com/chat/completions", data=json.dumps(payload).encode(),
                                 headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as response:
            answer = json.load(response)["choices"][0]["message"]["content"]
        if not isinstance(answer, str) or not answer.strip():
            return 502, {}
        return 200, {"answer": answer}
    except (OSError, ValueError, KeyError, IndexError, TypeError):
        return 502, {}


def application(environ, start_response):
    from http import HTTPStatus
    status, data = handle(environ)
    body = json.dumps(data, ensure_ascii=False).encode()
    start_response(f"{status} {HTTPStatus(status).phrase}", [("Content-Type", "application/json; charset=utf-8"),
                   ("Cache-Control", "no-store"), ("Content-Length", str(len(body)))])
    return [body]


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--invite", required=True, metavar="PUBLIC_HTTPS_ORIGIN")
    parser.add_argument("--days", type=int, default=7)
    parser.add_argument("--daily-limit", type=int, default=20)
    args = parser.parse_args()
    if not args.invite.startswith("https://") or min(args.days, args.daily_limit) < 1:
        parser.error("HTTPS, positive days and daily limit required")
    token = secrets.token_urlsafe(32)
    with closing(database()) as db, db:
        db.execute("INSERT INTO passes(digest,expires,daily_limit) VALUES(?,?,?)",
                   (digest(token), int(time.time()) + args.days * 86400, args.daily_limit))
    print(args.invite.rstrip("/") + "/#" + token)
