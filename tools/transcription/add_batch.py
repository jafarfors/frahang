#!/usr/bin/env python3
"""Добавляет партию в lexicon.tsv и проверяет её: python3 add_batch.py batch.tsv"""
import re, sys
from validate import check
have = {l.split("\t")[0] for l in open("lexicon.tsv", encoding="utf-8") if l.strip()}
new, bad, dup = [], [], []
for line in open(sys.argv[1], encoding="utf-8"):
    if not line.strip():
        continue
    p = (line.rstrip("\n").split("\t") + ["H", ""])[:4]
    if p[0] in have:
        dup.append(p[0]); continue
    have.add(p[0])
    if not check(re.sub(r"\s", "", p[0]), re.sub(r"\s", "", p[1])):
        bad.append(p[:2])
    new.append("\t".join(p))
open("lexicon.tsv", "a", encoding="utf-8").write("\n".join(new) + "\n")
print("добавлено", len(new), "повторы", dup, "не прошли", bad)
