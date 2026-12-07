#!/usr/bin/env python3
"""Убирает из словаря примеры из translation_data: у набора нет разрешения на приложение. Стихи Шахнаме остаются.

    python3 tools/enrich/remove_examples.py        показать, что изменится, ничего не записывая
    python3 tools/enrich/remove_examples.py --go   записать на сервер, затем в базу программы

Перед --go: out/remove_before.sql в SQL Editor (триггер updated_at отключён, чтобы телефоны не качали эти строки).
После: out/remove_after.sql (триггер включён, проверка). Программа на это время закрыта. Запуск можно повторить.
"""
import hashlib, json, os, sqlite3, sys, time, urllib.error
from common import *
import remote

COLS = ["examples_per_fa", "examples_per_la", "examples_per_tg", "examples_en"]
drop = {fa for items in json.load(open(os.path.join(OUT, "examples.json"), encoding="utf-8")).values() for _, _, fa in items}


def clean(r):
    """Значения четырёх столбцов без этих предложений. Перевод идёт рядом с предложением по номеру."""
    fa, la, tg, en = (L(r[c]) for c in COLS)
    keep = [i for i, x in enumerate(fa) if x not in drop]
    pick = lambda a: [a[i] for i in keep if i < len(a)]
    out = {"examples_per_fa": pick(fa), "examples_per_la": pick(la), "examples_per_tg": pick(tg), "examples_en": pick(en)}
    while out["examples_en"] and not out["examples_en"][-1]:      # пустые заполнители у стихов не нужны
        out["examples_en"].pop()
    return {k: (v or None) for k, v in out.items()}


def dump(v):
    return json.dumps(v, ensure_ascii=False) if v else None


db = sqlite3.connect(LOCAL); db.row_factory = sqlite3.Row
rows_ = [dict(r) for r in db.execute("select id, " + ", ".join(COLS) + " from words where examples_per_fa is not null")]
todo = {}
removed = 0
for r in rows_:
    c = clean(r)
    if len(c["examples_per_fa"] or []) != len(L(r["examples_per_fa"])):
        removed += len(L(r["examples_per_fa"])) - len(c["examples_per_fa"] or [])
        todo[r["id"]] = c
final = [(r["id"], todo.get(r["id"], {"examples_per_fa": L(r["examples_per_fa"])})["examples_per_fa"]) for r in rows_]
final = [(i, v) for i, v in sorted(final) if v]
md5 = hashlib.md5("\n".join(f"{i}|{'~'.join(v)}" for i, v in final).encode()).hexdigest()
print(f"строк с примерами {len(rows_)}, из них меняется {len(todo)}; предложений убирается {removed}; строк с примерами останется {len(final)}")
with open(os.path.join(OUT, "remove_before.sql"), "w", encoding="utf-8") as f:
    f.write("-- Резервная копия примеров и отключение триггера, словарь не меняется.\n"
            "create table if not exists public.dictionary_backup_examples as\n"
            "  select id, examples_per_fa, examples_per_la, examples_per_tg, examples_en from public.dictionary where examples_per_fa is not null;\n"
            "alter table public.dictionary_backup_examples enable row level security;\n"
            "alter table public.dictionary disable trigger dictionary_touch_updated_at;\n"
            "select count(*) as backup_rows from public.dictionary_backup_examples;\n")
with open(os.path.join(OUT, "remove_after.sql"), "w", encoding="utf-8") as f:
    f.write("-- Триггер снова включён, проверка.\n"
            "alter table public.dictionary enable trigger dictionary_touch_updated_at;\n"
            f"select count(*) as rows, count(*) = {len(final)} as rows_ok,\n"
            "  md5(string_agg(id::text || '|' || array_to_string(examples_per_fa, '~'), E'\\n' order by id)) = "
            f"'{md5}' as sum_ok\nfrom public.dictionary where examples_per_fa is not null;\n")
if "--go" not in sys.argv:
    print("Пробный запуск, ничего не записано. Для записи: --go")
    sys.exit()
key = remote.get_key()
if not key:
    sys.exit("Нет ключа: сохраните его в программе («На сервер», галочка «запомнить»).")
ids = sorted(todo)
done = 0
for n in range(0, len(ids), 500):
    batch = [{"id": i, **todo[i]} for i in ids[n:n + 500]]
    for attempt in range(4):
        try:
            remote._request("POST", "dictionary?on_conflict=id", key, batch, {"Prefer": "resolution=merge-duplicates,return=minimal"}, timeout=120)
            break
        except urllib.error.HTTPError as e:
            sys.exit(f"Сервер ответил {e.code}: {e.read().decode()[:400]}\nЗаписано {done}. Запуск можно повторить.")
        except Exception as e:
            print("повтор:", e)
            time.sleep(3 * (attempt + 1))
    else:
        sys.exit(f"Нет связи. Записано {done}. Запуск можно повторить.")
    done += len(batch)
    print(f"\rзаписано {done}/{len(ids)}", end="", flush=True)
print()


def scrub(data):
    """Те же предложения из копий строк в base и в истории отмены, иначе отмена вернёт их обратно."""
    if not data:
        return data
    d = json.loads(data)
    if d.get("examples_per_fa"):
        d.update({k: dump(v) for k, v in clean(d).items()})
    return json.dumps(d, ensure_ascii=False)


with db:
    for i, c in todo.items():
        db.execute(f"update words set {', '.join(k + '=?' for k in COLS)} where id=?", [dump(c[k]) for k in COLS] + [i])
    for b in db.execute("select id, json from base").fetchall():
        db.execute("update base set json=? where id=?", (scrub(b["json"]), b["id"]))
    for h in db.execute("select rowid, before, after from history").fetchall():
        db.execute("update history set before=?, after=? where rowid=?", (scrub(h["before"]), scrub(h["after"]), h["rowid"]))
print("База программы обновлена. Теперь out/remove_after.sql в SQL Editor, затем tools/export_dictionary.py и «Старт» в Android Studio.")
