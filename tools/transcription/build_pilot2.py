#!/usr/bin/env python3
"""Сверяет вторую пробу по арабице и сохраняет translation_flags.tsv."""
import collections, json, os, re, sqlite3
from validate import check
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(os.path.dirname(HERE))
db = sqlite3.connect(f"file:{ROOT}/app/src/main/assets/dictionary.db?mode=ro", uri=True)
nosp = lambda s: re.sub(r"[\s‌‍]+", "", s or "")
ids = json.load(open(f"{HERE}/pilot2_ids.json"))
rows, fails, flags = [], [], []
seen = set()
for line in open(f"{HERE}/pilot2.tsv", encoding="utf-8"):
    p = (line.rstrip("\n").split("\t") + ["", ""])[:4]
    i, la, syn, flag = int(p[0]), p[1], p[2], p[3]
    seen.add(i)
    fa, old, en, ru, sf, sl = db.execute("select trim(persian_fa),trim(persian_la),english,russian,synonyms_per_fa,synonyms_per_la from words where id=?", (i,)).fetchone()
    sf = json.loads(sf or "[]"); sl = json.loads(sl or "[]")
    new_syn = syn.split("|") if syn else []
    if not check(nosp(fa), nosp(la)):
        fails.append(("слово", fa, la))
    if len(new_syn) != len(sf):
        fails.append(("синонимов не столько же", fa, f"{len(sf)} != {len(new_syn)}"))
    else:
        for f, l in zip(sf, new_syn):
            parts_f, parts_l = f.split(), l.split()
            word_ok = len(parts_f) == len(parts_l) and all(check(a, b) for a, b in zip(parts_f, parts_l))
            if not check(nosp(f), nosp(l)) and not word_ok:
                fails.append(("синоним", f, l))
    rows.append(dict(id=i, fa=fa, old=old or "", new=la, en=(en or "").strip(), ru=(ru or "").strip(),
                     syn_fa="، ".join(sf), syn_old=", ".join(s.strip() for s in sl), syn_new=", ".join(new_syn), flag=flag))
    if flag:
        flags.append((i, fa, (en or "").strip(), (ru or "").strip(), flag))
print("строк", len(rows), "ids совпали", seen == set(ids))
print("не прошли", len(fails))
for f in fails: print("  ", *f)
print("изменилось", sum(r["old"] != r["new"] for r in rows), "| с синонимами", sum(bool(r["syn_fa"]) for r in rows), "| помечено переводов", len(flags))
json.dump(rows, open(f"{HERE}/pilot2_rows.json", "w", encoding="utf-8"), ensure_ascii=False, indent=0)
with open(f"{HERE}/translation_flags.tsv", "w", encoding="utf-8") as f:
    for r in flags: f.write("\t".join(map(str, r)) + "\n")
