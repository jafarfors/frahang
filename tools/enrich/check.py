#!/usr/bin/env python3
"""Проверка собранного словаря: сёстры одной длины, нет пустых пар, поиск живых примеров."""
import json, random, re, sqlite3, collections
from common import *
db = sqlite3.connect(os.path.join(OUT, "enriched.db")); db.row_factory = sqlite3.Row
rs = [dict(r) for r in db.execute("select * from words")]
A = lambda r, c: json.loads(r[c]) if r[c] else []
st = collections.Counter()
for r in rs:
    for g in (("synonyms_per_la","synonyms_per_fa","synonyms_per_tg"),("synonyms_non_persian_la","synonyms_non_persian_fa","synonyms_non_persian_tg"),("examples_per_la","examples_per_fa","examples_per_tg")):
        a,b,c = [A(r,x) for x in g]
        if not (len(a)==len(b)==len(c)): st["разная длина "+g[0]] += 1
    en, fa = A(r,"examples_en"), A(r,"examples_per_fa")
    if len(en) > len(fa): st["en длиннее fa"] += 1
    if r["persian_la"] and not r["persian_fa"]: st["la без fa"] += 1
    if r["persian_fa"] and not r["persian_la"]: st["fa без la"] += 1
    if not r["persian_fa"] and not r["persian_la"]: st["без основного"] += 1
    if r["persian_tg"] and re.search("[a-zâáéíúğšžč‘]", r["persian_tg"]): st["латиница в tg"] += 1
    for x in A(r,"synonyms_per_fa")+A(r,"synonyms_non_persian_fa"):
        if re.search("[يك]", x): st["ي/ك в синонимах"] += 1
print(st)
g = lambda w: next((r for r in rs if (r["english"] or "").lower()==w), None)
def show(r):
    if not r: return print("нет")
    print(r["id"], r["persian_la"], r["persian_fa"], r["persian_tg"], "| en", r["english"], A(r,"synonyms_en"), "| ru", r["russian"], A(r,"synonyms_ru"), "| de", r["german"], A(r,"synonyms_de")[:3])
    print("   per", list(zip(A(r,"synonyms_per_la"),A(r,"synonyms_per_tg")))[:8]); print("   non", list(zip(A(r,"synonyms_non_persian_la"),A(r,"synonyms_non_persian_fa")))[:6])
    for t in zip(A(r,"examples_per_fa"),A(r,"examples_per_la"),A(r,"examples_per_tg"),A(r,"examples_en")+[""]*9): print("   ex", t)
for w in ["a little","book","say","mother","works","work"]: show(g(w))
rn = random.Random(3)
for r in rn.sample([x for x in rs if x["examples_per_fa"]],4): show(r)
for r in rn.sample([x for x in rs if x["synonyms_non_persian_fa"]],6): show(r)
