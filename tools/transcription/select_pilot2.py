#!/usr/bin/env python3
"""Вторая проба: 200 новых строк, с синонимами."""
import json, os, random, sqlite3
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(os.path.dirname(HERE))
db = sqlite3.connect(f"file:{ROOT}/app/src/main/assets/dictionary.db?mode=ro", uri=True)
used = set(json.load(open(f"{HERE}/pilot_selection.json", encoding="utf-8"))["sample_ids"])
rows = db.execute("select id,trim(persian_fa),trim(persian_la),english,russian,synonyms_per_fa,synonyms_per_la,"
                  "synonyms_non_persian_fa,synonyms_non_persian_la from words where trim(coalesce(persian_fa,''))<>''").fetchall()
rows = [r for r in rows if r[0] not in used]
random.seed(20261103)
s = random.sample(rows, 200)
json.dump([r[0] for r in s], open(f"{HERE}/pilot2_ids.json", "w"))
for r in s:
    syn = json.loads(r[5] or "[]"); nsyn = json.loads(r[7] or "[]")
    print(r[0], r[1], r[2] or "", (r[3] or "").strip().replace("\n"," ")[:32], (r[4] or "").strip().replace("\n"," ")[:32],
          ("SYN " + "، ".join(syn)) if syn else "", ("NSYN " + "، ".join(nsyn)) if nsyn else "", sep="\t")
