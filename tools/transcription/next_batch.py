#!/usr/bin/env python3
"""Печатает следующие N самых частых слов без записи в lexicon.tsv: python3 next_batch.py 500"""
import collections, json, re, sqlite3, sys
from compose import HERE, load_lexicon, split
db = sqlite3.connect(f"{HERE}/work.db")
lex = load_lexicon()
freq, la_of, gloss = collections.Counter(), collections.defaultdict(collections.Counter), {}
for fa, la, en, sf in db.execute("select trim(persian_fa),la_new,english,synonyms_per_fa from words where trim(coalesce(persian_fa,''))<>''"):
    ft, lt = split(fa), split(la)
    freq.update(ft)
    if len(ft) == len(lt):
        for f, l in zip(ft, lt):
            la_of[f][l] += 1
    if len(ft) == 1 and en and ft[0] not in gloss:
        gloss[ft[0]] = en.strip().replace("\n", " ")[:24]
    for s in json.loads(sf or "[]"):
        freq.update(split(s))
n = int(sys.argv[1])
rest = [(t, c) for t, c in freq.most_common() if t not in lex]
print("всего слов", len(freq), "без записи", len(rest), "покрыто употреблений", round(100 * sum(c for t, c in freq.items() if t in lex) / sum(freq.values())), "%")
for t, c in rest[:n]:
    print(t, c, la_of[t].most_common(1)[0][0] if la_of[t] else "", gloss.get(t, ""), sep="\t")
