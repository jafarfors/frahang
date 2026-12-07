#!/usr/bin/env python3
"""Замер точности конвертации на случайной выборке из базы. Запуск: python3 eval_convert.py [N]

Два замера:
  «есть в словарях» — слово уже известно, как обычно при работе со старыми корнями;
  «новое слово»     — слово и все его написания убраны из словарей, как будто автор вводит его впервые.
Считаются только строки, прочитанные вручную или собранные из словаря слов (work.db), старые записи не в счёт.
"""
import collections, json, os, random, sqlite3, sys
from convert import Converter, HERE, TR, base_pairs, clean_fa, nosp, check

ROOT = os.path.dirname(os.path.dirname(HERE))
N = int(sys.argv[1]) if len(sys.argv) > 1 else 1000
COLS = "id,persian_la,persian_fa,synonyms_per_la,synonyms_per_fa,synonyms_non_persian_la,synonyms_non_persian_fa,examples_per_la,examples_per_fa"
db = sqlite3.connect(os.path.join(TR, "work.db"))
status = dict(db.execute("select id, la_status from words"))
db = sqlite3.connect(os.path.join(ROOT, "app/src/main/assets/dictionary.db"))
db.row_factory = sqlite3.Row
rows = [dict(r) for r in db.execute(f"select {COLS} from words")]
old = {i for i, s in status.items() if s == "mech"}
good = [r for r in rows if r["persian_fa"] and r["persian_la"] and status.get(r["id"]) in ("gold", "phrase", "lexicon")]
random.seed(7)
words = [r for r in good if " " not in r["persian_la"]]
phrases = [r for r in good if " " in r["persian_la"]]
sample = {"слова": random.sample(words, N // 2), "сочетания": random.sample(phrases, N // 2)}
pairs = list(base_pairs(rows, old))


def same_fa(a, b):
    return nosp(clean_fa(a)) == nosp(clean_fa(b))


def table(title, conv):
    print(f"\n── {title}")
    for name, rs in sample.items():
        for direction in ("la→fa", "fa→la"):
            by = collections.defaultdict(lambda: [0, 0, 0])
            for r in rs:
                la, fa = r["persian_la"], clean_fa(r["persian_fa"])
                a = conv.to_fa(la) if direction == "la→fa" else conv.to_la(fa)
                ok = same_fa(a["text"], fa) if direction == "la→fa" else a["text"] == la
                cons = check(nosp(a["text"] if direction == "la→fa" else fa), (la if direction == "la→fa" else a["text"]).replace(" ", "")) if direction == "fa→la" else ok
                for k in (a["kind"], "всего"):
                    by[k][0] += 1; by[k][1] += ok; by[k][2] += bool(cons)
            total = by["всего"]
            line = f"{name:10} {direction}  верно {total[1]}/{total[0]} = {100 * total[1] / total[0]:.0f}%"
            if direction == "fa→la":
                line += f"  согласные верны {100 * total[2] / total[0]:.0f}%"
            print(line)
            for k in ("exact", "close", "composed", "guess"):
                if by[k][0]:
                    print(f"      {k:9} {by[k][1]}/{by[k][0]} = {100 * by[k][1] / by[k][0]:.0f}%")


table("Слово есть в словарях", Converter(pairs, old))
# Убираем проверяемые написания отовсюду: и саму строку, и другие строки с тем же словом
held_fa = {clean_fa(r["persian_fa"]) for rs in sample.values() for r in rs}
held_la = {r["persian_la"] for rs in sample.values() for r in rs}
allp = [(clean_fa(p[1]), p[0]) for p in pairs]
for f in (os.path.join(TR, "lexicon.tsv"), os.path.join(TR, "phrases_done.tsv"), os.path.join(TR, "variants.tsv")):
    for line in open(f, encoding="utf-8"):
        p = line.rstrip("\n").split("\t")
        if len(p) >= 2:
            allp.append((clean_fa(p[0]), p[1]))
exclude = {(f, l) for f, l in allp if f in held_fa or l in held_la}
table("Новое слово: его нет в словарях", Converter([p for p in pairs], old, exclude=exclude))
