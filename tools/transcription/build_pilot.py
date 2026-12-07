#!/usr/bin/env python3
"""Сверяет lexicon.tsv по арабице и собирает новую транскрипцию строк пробной партии."""
import collections, csv, json, os, re, sqlite3
from validate import check
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
split = lambda s: [t for t in re.split(r"[\s‌‍]+", s or "") if t]
lex = {}
for line in open(f"{HERE}/lexicon.tsv", encoding="utf-8"):
    if line.strip():
        fa, la, conf, *note = line.rstrip("\n").split("\t")
        assert fa not in lex, fa
        lex[fa] = (la, conf, note[0] if note else "")
over = {}
for line in open(f"{HERE}/row_overrides.tsv", encoding="utf-8"):
    if line.strip():
        i, la, note = line.rstrip("\n").split("\t")
        over[int(i)] = (la, note)
sel = json.load(open(f"{HERE}/pilot_selection.json", encoding="utf-8"))
missing = [t for t in sel["tokens"] if t not in lex]
fails = [(f, v[0]) for f, v in lex.items() if not check(f, v[0])]
print("в словаре", len(lex), "| нет записи", len(missing), missing[:20])
print("не прошли проверку", len(fails))
for f, l in fails:
    print("  ", f, l)
print("уверенность", collections.Counter(v[1] for v in lex.values()))
db = sqlite3.connect(f"file:{ROOT}/app/src/main/assets/dictionary.db?mode=ro", uri=True)
out = []
for i in sel["sample_ids"]:
    fa, la, en, ru = db.execute("select trim(persian_fa),trim(persian_la),english,russian from words where id=?", (i,)).fetchone()
    toks = split(fa)
    if i in over:
        new, conf, note = over[i][0], "M", over[i][1]
    else:
        new = " ".join(lex[t][0] for t in toks)
        conf = min((lex[t][1] for t in toks), key="LMH".index)
        note = "; ".join(lex[t][2] for t in toks if lex[t][2])
    out.append(dict(id=i, fa=fa, old=la or "", new=new, en=(en or "").strip(), ru=(ru or "").strip(), conf=conf, note=note))
json.dump(out, open(f"{HERE}/pilot_rows.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
print("строк", len(out), "изменилось", sum(r["old"] != r["new"] for r in out), collections.Counter(r["conf"] for r in out))
