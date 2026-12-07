#!/usr/bin/env python3
"""EnglishPersianWordDatabaseEXC: какие пары новые и какие из них битые. Пишет out/exc_new.tsv для чтения вручную."""
import collections, os, re
from common import L, OUT, Converter, base_pairs, nf, read_exc, rows, std_fa, JUNK

rs = rows()
conv = Converter(base_pairs(rs))
by_en = collections.defaultdict(list)
for r in rs:
    if r["english"]:
        by_en[r["english"].strip().lower()].append(r)
    for e in L(r["synonyms_en"]):
        by_en[e.strip().lower()].append(r)
# Все известные написания: без ل они совпадают с битыми
known = set(conv.fa2la)
known_nf = {nf(k): k for k in known}
deL = collections.defaultdict(set)
for k in known:
    if "ل" in k:
        deL[nf(k).replace("ل", "")].add(k)
pairs = collections.OrderedDict()
for en, fa in read_exc():
    pairs.setdefault(en.lower(), [])
    if fa not in pairs[en.lower()]:
        pairs[en.lower()].append(fa)
stat = collections.Counter()
out = []
for en, fas in pairs.items():
    here = set()
    for r in by_en.get(en, []):
        here.add(nf(r["persian_fa"]))
        for c in ("synonyms_per_fa", "synonyms_non_persian_fa"):
            here |= {nf(x) for x in L(r[c])}
    done = set()
    for raw in fas:
        n = nf(raw)
        if n in here or n in done:
            stat["уже есть"] += 1
            continue
        done.add(n)
        if JUNK.search(raw):
            stat["мусор"] += 1
            out.append((en, raw, std_fa(raw), "", "JUNK"))
            continue
        # Ни одного ل и есть такое же слово с ل: буква потерялась
        cand = deL.get(n) if "ل" not in n else None
        here_l = [k for k in (cand or []) if nf(k) in here]
        if here_l:
            stat["битое, правильное уже в строке"] += 1
            continue
        if n in known_nf:
            a = conv.to_la(known_nf[n])
            stat["слово известно"] += 1
            out.append((en, raw, known_nf[n], a["text"], "known"))
            continue
        if cand:
            k = sorted(cand)[0]
            stat["битое, чиню по словарю"] += 1
            out.append((en, raw, k, conv.to_la(k)["text"], "fixL"))
            continue
        fa = std_fa(raw)
        a = conv.to_la(fa)
        stat["новое " + a["kind"]] += 1
        out.append((en, raw, fa, a["text"], a["kind"]))
with open(os.path.join(OUT, "exc_new.tsv"), "w", encoding="utf-8") as f:
    for r in out:
        f.write("\t".join(r) + "\n")
print(stat, len(out))
