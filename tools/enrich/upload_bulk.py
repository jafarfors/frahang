#!/usr/bin/env python3
"""Загружает собранный словарь (out/enriched.db) в Supabase. Запускает автор, ключ берётся из Связки ключей.

    python3 tools/enrich/upload_bulk.py          показать, что изменится, ничего не записывая
    python3 tools/enrich/upload_bulk.py --go     записать

Перед запуском с --go: out/before_upload.sql в SQL Editor (триггер updated_at отключён, чтобы телефоны не качали весь словарь).
После: out/after_upload.sql (триггер включён, счётчик id, проверка), затем apply_local.py.
"""
import json, os, sqlite3, sys, time, urllib.error
from common import *
import remote
from store import ALL_FIELDS, ARRAYS

BATCH = 300
enr = sqlite3.connect(os.path.join(OUT, "enriched.db")); enr.row_factory = sqlite3.Row
loc = sqlite3.connect(f"file:{LOCAL}?mode=ro", uri=True); loc.row_factory = sqlite3.Row
new = {r["id"]: dict(r) for r in enr.execute("select * from words")}
cols_old = {c[1] for c in loc.execute("pragma table_info(words)")}
old = {r["id"]: dict(r) for r in loc.execute("select * from words")}
merged = [int(l.split("\t")[0]) for l in open(os.path.join(OUT, "merged.tsv"), encoding="utf-8")]


def body(r):
    out = {"id": r["id"]}
    for f in ALL_FIELDS:
        v = r.get(f)
        out[f] = (json.loads(v) if v else None) if f in ARRAYS else (v or None)
    return out


changed = [i for i, r in new.items() if i > 0 and (i not in old or any((old[i].get(f) or None) != (r.get(f) or None) for f in ALL_FIELDS))]
gone = [i for i in merged if i > 0]
print(f"строк к записи {len(changed)}, новых {sum(1 for i in changed if i not in old)}, к удалению {len(gone)}")
pending = [i for i in new if i < 0]
if pending:
    print("ВНИМАНИЕ: в программе есть незагруженные новые строки, сначала нажмите «На сервер» и пересоберите:", pending)
if "--go" not in sys.argv:
    print("Пробный запуск, ничего не записано. Для записи: --go")
    sys.exit()
key = remote.get_key()
if not key:
    sys.exit("Нет ключа: сохраните его в программе («На сервер», галочка «запомнить»).")
rep = {"Prefer": "resolution=merge-duplicates,return=minimal"}
done = 0
for n in range(0, len(changed), BATCH):
    batch = [body(new[i]) for i in changed[n:n + BATCH]]
    for attempt in range(4):
        try:
            remote._request("POST", "dictionary?on_conflict=id", key, batch, rep, timeout=120)
            break
        except urllib.error.HTTPError as e:
            sys.exit(f"Сервер ответил {e.code}: {e.read().decode()[:400]}\nЗаписано {done}. Запуск можно повторить: уже записанное не дублируется.")
        except Exception as e:
            print("повтор:", e)
            time.sleep(3 * (attempt + 1))
    else:
        sys.exit(f"Нет связи. Записано {done}. Запуск можно повторить.")
    done += len(batch)
    print(f"\rзаписано {done}/{len(changed)}", end="", flush=True)
print()
for n in range(0, len(gone), 100):
    chunk = ",".join(map(str, gone[n:n + 100]))
    remote._request("DELETE", f"dictionary?id=in.({chunk})", key, None, {"Prefer": "return=minimal"})
print("удалено", len(gone))
print("Теперь выполните out/after_upload.sql в SQL Editor, затем python3 tools/enrich/apply_local.py")
