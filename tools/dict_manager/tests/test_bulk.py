#!/usr/bin/env python3
"""Массовая загрузка tools/enrich/upload_bulk.py на заменителе Supabase: настоящий сервер не трогается."""
import json, os, subprocess, sys, threading

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mock_supabase
mock, srv = mock_supabase.start()
env = dict(os.environ, FRAHANG_SUPABASE_URL=f"http://127.0.0.1:{srv.server_address[1]}", FRAHANG_TEST_KEY=mock_supabase.SERVICE, PYTHONDONTWRITEBYTECODE="1")
script = os.path.join(HERE, "..", "..", "enrich", "upload_bulk.py")
before = len(mock.rows)
done = {"p": None}
def run():
    done["p"] = subprocess.run([sys.executable, script, "--go"], env=env, capture_output=True, text=True, timeout=900)
t = threading.Thread(target=run); t.start(); t.join()
print(done["p"].stdout[-400:], done["p"].stderr[-400:])
assert done["p"].returncode == 0
import sqlite3
db = sqlite3.connect(os.path.join(HERE, "..", "..", "enrich", "out", "enriched.db")); db.row_factory = sqlite3.Row
n = db.execute("select count(*) from words where id > 0").fetchone()[0]
# В заменителе могут быть строки из assets, которые автор уже удалил на сервере: их сверка не касается
merged = [int(l.split("\t")[0]) for l in open(os.path.join(HERE, "..", "..", "enrich", "out", "merged.tsv"), encoding="utf-8")]
assert not [i for i in merged if i in mock.rows]
assert n == sum(1 for r in db.execute("select id from words where id > 0") if r["id"] in mock.rows)
bad = 0
for r in db.execute("select * from words where id > 0"):
    m = mock.rows[r["id"]]
    for f in ("persian_la", "persian_fa", "persian_tg", "english", "russian", "german"):
        if (m.get(f) or None) != (r[f] or None):
            bad += 1
    for f in ("synonyms_per_fa", "synonyms_non_persian_tg", "examples_per_fa"):
        if (m.get(f) or None) != (json.loads(r[f]) if r[f] else None):
            bad += 1
print("расхождений", bad)
assert bad == 0
print("ok")
