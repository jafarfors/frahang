#!/usr/bin/env python3
"""Таблица для проверки автором: случайные строки каждого вида правок. out/enrich_review.csv открывается в Numbers."""
import csv, json, os, random, sqlite3
from common import *
new = sqlite3.connect(os.path.join(OUT, "enriched.db")); new.row_factory = sqlite3.Row
old = sqlite3.connect(f"file:{LOCAL}?mode=ro", uri=True); old.row_factory = sqlite3.Row
O = {r["id"]: dict(r) for r in old.execute("select * from words")}
N = [dict(r) for r in new.execute("select * from words")]
rnd = random.Random(5)
A = lambda v: "; ".join(L(v))
out = []
def pick(kind, rs, k, fn):
    for r in rnd.sample(rs, min(k, len(rs))):
        out.append([kind, r["id"]] + fn(r) + [""])
main = [r for r in N if r["id"] in O and O[r["id"]]["persian_fa"] and nf(O[r["id"]]["persian_fa"]) != nf(r["persian_fa"]) and r["synonyms_non_persian_fa"]]
pick("арабизм: новое основное слово", main, 100, lambda r: [O[r["id"]]["persian_fa"], f'{r["persian_fa"]}  {r["persian_la"]}', A(r["synonyms_per_la"]), A(r["synonyms_non_persian_la"]), r["english"] or r["russian"] or ""])
pick("таджикский", [r for r in N if r["persian_tg"]], 150, lambda r: [r["persian_fa"] or "", r["persian_la"], r["persian_tg"], A(r["synonyms_per_tg"])[:80], r["russian"] or r["english"] or ""])
ru = [r for r in N if r["id"] in O and not O[r["id"]]["russian"] and r["russian"]]
pick("новый русский", ru, 60, lambda r: [r["persian_la"] or "", r["english"] or "", r["russian"], A(r["synonyms_ru"]), r["german"] or ""])
ex = [r for r in N if r["examples_per_fa"]]
pick("пример", ex, 60, lambda r: [r["persian_la"] or "", L(r["examples_per_fa"])[0], L(r["examples_per_la"])[0], L(r["examples_en"])[0] if L(r["examples_en"]) else "", L(r["examples_per_tg"])[0]])
sn = [r for r in N if r["id"] in O and (r["synonyms_per_fa"] or "") != (O[r["id"]]["synonyms_per_fa"] or "") and nf(O[r["id"]]["persian_fa"]) == nf(r["persian_fa"])]
pick("новый синоним", sn, 40, lambda r: [r["persian_fa"] or "", r["persian_la"] or "", A(r["synonyms_per_la"])[:120], A(r["synonyms_per_fa"])[:120], r["english"] or ""])
path = os.path.join(OUT, "enrich_review.csv")
with open(path, "w", encoding="utf-8-sig", newline="") as f:
    w = csv.writer(f)
    w.writerow(["вид", "id", "1", "2", "3", "4", "5", "правка автора"])
    w.writerows(out)
print(path, len(out))
