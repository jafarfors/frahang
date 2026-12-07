#!/usr/bin/env python3
"""Проверяет весь lexicon.tsv: согласные по арабице, буквы алфавита, конец -ه."""
import re
from validate import check
ALPHABET = re.compile(r"^[abdefghjklmnpqrstuvxyzaâáéiíuúğšžč‘ -]+$")
n = 0
for line in open("lexicon.tsv", encoding="utf-8"):
    if not line.strip():
        continue
    fa, la = line.rstrip("\n").split("\t")[:2]
    n += 1
    if not check(re.sub(r"\s", "", fa), re.sub(r"\s", "", la)):
        print("согласные:", fa, la)
    if not ALPHABET.match(la):
        print("буквы:", fa, la, sorted(set(la) - set("abdefghjklmnpqrstuvxyzâáéiíuúğšžč‘ -")))
    if fa.endswith("ه") and len(fa) > 2 and la.endswith("a"):
        print("конец -ه:", fa, la)
print("записей", n)
