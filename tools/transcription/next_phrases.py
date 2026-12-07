#!/usr/bin/env python3
"""Печатает следующие N сочетаний без ручного разбора: чаще всего встречающиеся слова — первыми."""
import collections, os, sqlite3, sys
from compose import HERE, split
db = sqlite3.connect(f"{HERE}/work.db")
done = set()
p = f"{HERE}/phrases_done.tsv"
if os.path.exists(p):
    done = {l.split("\t")[0] for l in open(p, encoding="utf-8") if l.strip()}
freq = collections.Counter()
rows = db.execute("select trim(persian_fa),la_new,english from words where la_status='lexicon' and trim(persian_fa) like '% %'").fetchall()
for fa, _, _ in rows:
    freq.update(split(fa))
seen = {}
for fa, la, en in rows:
    if fa not in done and fa not in seen:
        seen[fa] = (la, (en or "").strip().replace("\n", " ")[:22])
VERB = ("dan", "tan")
kinds = collections.Counter("глагол" if seen[f][0].split()[-1].endswith(VERB) and len(seen[f][0].split()) > 1 else "без глагола" for f in seen)
print(dict(kinds))
seen = {f: v for f, v in seen.items() if not (v[0].split()[-1].endswith(VERB) and len(v[0].split()) > 1)}
order = sorted(seen, key=lambda f: -sum(freq[t] for t in split(f)) / len(split(f)))
print("всего сочетаний", len(seen))
for f in order[:int(sys.argv[1])]:
    print(f, seen[f][0], seen[f][1], sep="\t")
