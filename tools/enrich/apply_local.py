#!/usr/bin/env python3
"""После загрузки на сервер: переносит собранный словарь в базу программы. Копия прежней базы остаётся в data/backups."""
import datetime, json, os, shutil, sqlite3
from common import *
from store import ALL_FIELDS, ARRAYS, COLUMNS, MAIN, SYNONYMS, Store, pack, BACKUPS
import spell

os.makedirs(BACKUPS, exist_ok=True)
shutil.copy(LOCAL, os.path.join(BACKUPS, "frahang-" + datetime.datetime.now().strftime("%Y%m%d-%H%M%S") + "-before-enrich.db"))
store = Store(LOCAL)              # добавит недостающие столбцы
new = sqlite3.connect(os.path.join(OUT, "enriched.db")); new.row_factory = sqlite3.Row
with store.lock, store.db:
    store.db.execute("delete from words")
    store.db.execute("delete from base")
    store.db.execute("delete from history")
    store.db.execute("delete from actions")
    for r in new.execute("select * from words"):
        store._store_row(dict(r))
print("строк в программе:", store.db.execute("select count(*) from words").fetchone()[0])
