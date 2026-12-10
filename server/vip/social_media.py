"""Explicitly enabled, pre-moderated Social media."""

import base64
import binascii
import io
import os
import re
import secrets
import time

from social_market import friends

MAX_BYTES = 384 * 1024
SLOTS = ("avatar", "banner", "profile")


def ensure_schema(db):
    db.execute("""CREATE TABLE IF NOT EXISTS social_media (
        id TEXT PRIMARY KEY, owner TEXT NOT NULL, slot TEXT NOT NULL,
        state TEXT NOT NULL CHECK(state IN ('pending','approved')), image BLOB NOT NULL,
        created INTEGER NOT NULL, UNIQUE(owner,slot,state))""")
    columns = {row[1] for row in db.execute("PRAGMA table_info(social_media)")}
    if "video" not in columns:
        db.execute("ALTER TABLE social_media ADD COLUMN video BLOB")
    if "public_video" not in columns:
        db.execute("ALTER TABLE social_media ADD COLUMN public_video INTEGER NOT NULL DEFAULT 0")
    db.execute("""CREATE TABLE IF NOT EXISTS social_media_reports (
        media TEXT NOT NULL, reporter TEXT NOT NULL, created INTEGER NOT NULL,
        PRIMARY KEY(media,reporter))""")
    db.execute("CREATE INDEX IF NOT EXISTS social_media_state ON social_media(state,created)")


def normalize(payload):
    from PIL import Image, ImageOps

    if not isinstance(payload, str) or len(payload) > ((MAX_BYTES + 2) // 3) * 4:
        raise ValueError("size")
    raw = base64.b64decode(payload, validate=True)
    if len(raw) > MAX_BYTES:
        raise ValueError("size")
    try:
        candidate = Image.open(io.BytesIO(raw), formats=["JPEG", "PNG", "WEBP"])
    except Image.DecompressionBombError as error:
        raise ValueError("dimensions") from error
    with candidate as source:
        if not 1 <= source.width <= 1600 or not 1 <= source.height <= 1600 or getattr(source, "n_frames", 1) != 1:
            raise ValueError("dimensions")
        clean = ImageOps.exif_transpose(source).convert("RGB")
        clean.thumbnail((1280, 1280), Image.Resampling.LANCZOS)
        buffer = io.BytesIO()
        clean.save(buffer, format="JPEG", quality=85)
        data = buffer.getvalue()
    if len(data) > MAX_BYTES:
        raise ValueError("size")
    return data


def video_enabled():
    return os.environ.get("REMESH_SOCIAL_VIDEO") == "1"


def public_video_access(db, identity, target):
    return video_enabled() and db.execute("""SELECT 1 FROM social_profiles p
        JOIN members m ON m.id=p.id AND m.banned=0 WHERE p.id=? AND p.public_profile=1
        AND NOT EXISTS (SELECT 1 FROM social_blocks
        WHERE (actor=? AND target=?) OR (actor=? AND target=?))""",
        (target, identity, target, target, identity)).fetchone() is not None


def action(db, actor, body, admin=False, prepared_video=None):
    ensure_schema(db)
    identity, task = actor["id"], body.get("action")
    slot = body.get("slot")
    if admin:
        return moderate(db, identity, task, body)
    if task in ("upload", "upload_video", "remove", "get", "get_video") and slot not in SLOTS:
        return 400, {"error": "invalid_media"}
    if task in ("upload", "upload_video"):
        if not db.execute("SELECT 1 FROM social_profiles WHERE id=?", (identity,)).fetchone():
            return 409, {"error": "profile_required"}
        video = None
        if task == "upload_video":
            if not video_enabled() or prepared_video is None:
                return 503, {"error": "media_unavailable"}
            video, image = prepared_video
        else:
            try:
                image = normalize(body.get("image"))
            except ImportError:
                return 503, {"error": "media_unavailable"}
            except (ValueError, OSError, binascii.Error):
                return 400, {"error": "invalid_media"}
        media_id = secrets.token_hex(16)
        db.execute("DELETE FROM social_media WHERE owner=? AND slot=? AND state='pending'", (identity, slot))
        db.execute("""INSERT INTO social_media(id,owner,slot,state,image,created,video,public_video)
            VALUES(?,?,?,'pending',?,?,?,?)""",
            (media_id, identity, slot, image, int(time.time()), video,
             int(video is not None and body.get("public") is True)))
        return 200, {"state": "pending"}
    if task == "remove":
        db.execute("DELETE FROM social_media_reports WHERE media IN (SELECT id FROM social_media WHERE owner=? AND slot=?)",
                   (identity, slot))
        db.execute("DELETE FROM social_media WHERE owner=? AND slot=?", (identity, slot))
        return 200, {"ok": True}
    target = body.get("id", identity)
    if not isinstance(target, str) or not re.fullmatch(r"[a-f0-9]{12}", target):
        return 400, {"error": "invalid_id"}
    unrestricted = target == identity or friends(db, identity, target)
    if not unrestricted and not public_video_access(db, identity, target):
        return 404, {"error": "link_required"}
    visibility = "" if unrestricted else " AND public_video=1"
    if not video_enabled():
        visibility += " AND video IS NULL"
    if task == "manifest":
        condition = "owner=?" if target == identity else "owner=? AND state='approved'"
        rows = db.execute(f"SELECT id,slot,state,video IS NOT NULL,public_video FROM social_media WHERE {condition}{visibility}", (target,))
        return 200, {"media": [dict(id=key,slot=kind,state=state,video=bool(video),public=bool(public))
                               for key,kind,state,video,public in rows]}
    if task in ("get", "get_video"):
        field = "video" if task == "get_video" else "image"
        row = db.execute(f"SELECT id,{field} FROM social_media WHERE owner=? AND slot=? AND state='approved'{visibility}",
                         (target, slot)).fetchone()
        if not row or row[1] is None:
            return 404, {"error": "media_missing"}
        return media_response(row, field)
    if task == "report":
        key = body.get("media")
        if not isinstance(key,str) or not re.fullmatch(r"[a-f0-9]{32}",key) or target == identity:
            return 400, {"error": "invalid_media"}
        if not db.execute(f"SELECT 1 FROM social_media WHERE id=? AND owner=? AND state='approved'{visibility}",(key,target)).fetchone():
            return 404, {"error": "media_missing"}
        db.execute("INSERT OR IGNORE INTO social_media_reports VALUES(?,?,?)",(key,identity,int(time.time())))
        return 200, {"ok": True}
    return 400, {"error": "invalid_action"}


def media_response(row, field="image"):
    return 200, {"id": row[0], field: base64.b64encode(row[1]).decode("ascii")}


def moderate(db, identity, task, body):
    if task == "queue":
        rows = db.execute("""SELECT m.id,m.slot,m.state,m.created,COUNT(r.reporter),m.video IS NOT NULL
            FROM social_media m LEFT JOIN social_media_reports r ON r.media=m.id
            GROUP BY m.id HAVING m.state='pending' OR COUNT(r.reporter)>0 ORDER BY m.created LIMIT 30""")
        return 200, {"media": [dict(id=key,slot=slot,state=state,created=created,reports=count,video=bool(video))
                               for key,slot,state,created,count,video in rows]}
    key = body.get("media")
    if not isinstance(key,str) or not re.fullmatch(r"[a-f0-9]{32}",key):
        return 400, {"error": "invalid_media"}
    row = db.execute("SELECT owner,slot,state FROM social_media WHERE id=?",(key,)).fetchone()
    if not row:
        return 404, {"error": "media_missing"}
    owner, slot, state = row
    if task == "inspect":
        return media_response(db.execute("SELECT id,image FROM social_media WHERE id=?",(key,)).fetchone())
    if task == "inspect_video" and video_enabled():
        video = db.execute("SELECT id,video FROM social_media WHERE id=? AND video IS NOT NULL",(key,)).fetchone()
        return media_response(video, "video") if video else (404, {"error": "media_missing"})
    if task == "approve" and state == "pending":
        db.execute("""DELETE FROM social_media_reports WHERE media IN
            (SELECT id FROM social_media WHERE owner=? AND slot=? AND state='approved')""",(owner,slot))
        db.execute("DELETE FROM social_media WHERE owner=? AND slot=? AND state='approved'",(owner,slot))
        db.execute("UPDATE social_media SET state='approved' WHERE id=?",(key,))
    elif task == "remove":
        db.execute("DELETE FROM social_media_reports WHERE media=?",(key,))
        db.execute("DELETE FROM social_media WHERE id=?",(key,))
    elif task == "dismiss_reports" and state == "approved":
        db.execute("DELETE FROM social_media_reports WHERE media=?",(key,))
    else:
        return 409, {"error": "invalid_media"}
    import json
    db.execute("INSERT INTO audit(actor,target,action,at) VALUES(?,?,?,?)",
               (identity,owner,json.dumps({"action": f"media_{task}","slot":slot,"media":key}),int(time.time())))
    return 200, {"ok": True}
