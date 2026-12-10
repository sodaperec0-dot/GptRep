"""Opt-in, friend-only snapshots. Never accepts credentials, schedules with times,
locations, attachments, comments, or pupil IDs. Replacing a snapshot revokes
all omitted categories. No automatic upload or public diary endpoint.
"""
import json
import os
import re
import time
from social_market import friends

SECTIONS = frozenset(('marks', 'lessons', 'clubs', 'diary'))


def enabled():
    return os.environ.get('REMESH_DIARY_SHARE') == '1'


def valid_name(value):
    return isinstance(value, str) and 1 <= len(value.strip()) <= 120 and not any(ord(c)<32 for c in value) and not re.search(r'https?://|www\.|@', value, re.I)


def valid_sections(sections):
    if not isinstance(sections, dict) or set(sections) - SECTIONS:
        return False
    for key, value in sections.items():
        if key == 'diary':
            if not isinstance(value, dict) or set(value) != {'homework', 'completed'}:
                return False
            if any(type(n) is not int or not 0 <= n <= 10000 for n in value.values()) or value['completed'] > value['homework']:
                return False
        elif not isinstance(value, list) or len(value) > 100:
            return False
        elif key == 'marks':
            if any(not isinstance(row, dict) or set(row) != {'subject','value'} or not valid_name(row['subject']) or type(row['value']) is not int or not 2 <= row['value'] <= 5 for row in value):
                return False
        elif not all(valid_name(name) for name in value):
            return False
    return True


def action(db, actor, data):
    if not enabled():
        return 404, {'error':'diary_unavailable'}
    db.execute('''CREATE TABLE IF NOT EXISTS social_diary_snapshot(
        owner TEXT PRIMARY KEY, sections TEXT NOT NULL, updated INTEGER NOT NULL)''')
    if data['action'] == 'diary_save':
        sections = data.get('sections')
        if not valid_sections(sections):
            return 400, {'error':'invalid_diary_sections'}
        if sections and not db.execute('SELECT 1 FROM social_profiles WHERE id=?', (actor,)).fetchone():
            return 409, {'error':'profile_required'}
        if sections:
            db.execute('''INSERT INTO social_diary_snapshot(owner,sections,updated) VALUES(?,?,?)
                ON CONFLICT(owner) DO UPDATE SET sections=excluded.sections, updated=excluded.updated''',
                (actor, json.dumps(sections,ensure_ascii=False), int(time.time())))
        else:
            db.execute('DELETE FROM social_diary_snapshot WHERE owner=?', (actor,))
        return 200, {'sections':sections}
    target = data.get('id', actor)
    if not isinstance(target,str) or not re.fullmatch(r'[0-9a-f]{12}',target):
        return 404, {'error':'profile_missing'}
    if target != actor and not friends(db,actor,target):
        return 404, {'error':'profile_missing'}
    row = db.execute('SELECT sections,updated FROM social_diary_snapshot WHERE owner=?',(target,)).fetchone()
    return 200, {'sections':json.loads(row[0]) if row else {}, 'updated':row[1] if row else None}
