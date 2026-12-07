#!/usr/bin/env python3
"""Выбирает слова пробной партии: 300 самых частых + все слова из 200 случайных строк."""
import collections, json, os, random, re, sqlite3
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
db = sqlite3.connect(f"file:{ROOT}/app/src/main/assets/dictionary.db?mode=ro", uri=True)
rows = db.execute("select id,trim(persian_fa),trim(persian_la),english,russian from words "
                  "where trim(coalesce(persian_fa,''))<>''").fetchall()
split = lambda s: [t for t in re.split(r"[\s‌‍]+", s or "") if t]
freq, seen_la, gloss = collections.Counter(), collections.defaultdict(collections.Counter), {}
for _, fa, la, en, ru in rows:
    ft, lt = split(fa), split(la)
    freq.update(ft)
    if len(ft) == len(lt):
        for f, l in zip(ft, lt):
            seen_la[f][l] += 1
    if len(ft) == 1 and ft[0] not in gloss and (en or ru):
        gloss[ft[0]] = (en or ru).strip().replace("\n", " ")[:40]
random.seed(20261102)
sample = random.sample(rows, 200)
top = [t for t, _ in freq.most_common(300)]
tokens = list(dict.fromkeys(top + [t for r in sample for t in split(r[1])]))
json.dump({"sample_ids": [r[0] for r in sample], "tokens": tokens},
          open(os.path.join(ROOT, "tools/transcription/pilot_selection.json"), "w"), ensure_ascii=False, indent=0)
print(len(tokens))
for t in tokens:
    print(t, freq[t], "/".join(l for l, _ in seen_la[t].most_common(2)), gloss.get(t, ""), sep="\t")
print("\nROWS")
for r in sample:
    if len(split(r[1])) > 1:
        print(r[0], r[1], r[2], (r[3] or "")[:30], sep="\t")
