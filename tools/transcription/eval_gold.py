#!/usr/bin/env python3
"""Сравнивает сборку с эталоном автора: только сочетания и все строки."""
import os
from compose import HERE, compose, load_lexicon, pair_tokens, split
lex = load_lexicon(); ok = tot = okm = totm = 0; bad = []
for line in open(f"{HERE}/gold.tsv", encoding="utf-8"):
    i, fa, gold, _ = line.rstrip("\n").split("\t")
    toks = pair_tokens(split(fa), lex)
    if not all(t in lex for t in toks): continue
    got = compose([lex[t] for t in toks])
    tot += 1; ok += got == gold
    if len(toks) > 1:
        totm += 1; okm += got == gold
    if got != gold: bad.append((fa, got, gold))
print(f"все строки {ok}/{tot}, сочетания {okm}/{totm}")
for b in bad: print(*b, sep=" | ")
