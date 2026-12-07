#!/usr/bin/env python3
"""Иранские замены из списка арабизмов, которым нужно чтение вручную: незнакомые и взятые из непроверенных строк."""
import os, sqlite3, collections
from common import *
rs = rows()
conn = sqlite3.connect(os.path.join(ROOT, "tools/transcription/work.db"))
old = {r[0] for r in conn.execute("select id from words where la_status='mech'")}
conv = Converter(base_pairs(rs, old))
loans = {}
for l in open(os.path.join(HERE, "arabic_loanwords.tsv"), encoding="utf-8"):
    a, b, _ = l.rstrip("\n").split("\t")
    loans[nf(a)] = [x for x in b.split("|") if x]
used = collections.Counter()
for r in rs:
    if nf(r["persian_fa"]) in loans:
        for w in loans[nf(r["persian_fa"])]:
            used[w] += 1
out = []
for w in used:
    a = conv.to_la(w)
    trust = max(conv.fa2la.get(clean_fa(w), {}).values(), default=0)
    if a["kind"] == "exact" and trust >= 3:
        continue
    out.append((w, a["text"], a["kind"][0]))
open(os.path.join(OUT, "reps_todo.txt"), "w", encoding="utf-8").write("".join("\t".join(x) + "\n" for x in out))
print(len(used), len(out), collections.Counter(x[2] for x in out))
