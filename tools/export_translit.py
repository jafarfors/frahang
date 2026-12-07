#!/usr/bin/env python3
"""Данные для конвертации в приложении (форма «Добавить слово»): app/src/main/assets/translit/.

  lexicon.tsv  арабица → латиница, из tools/transcription/lexicon.tsv (без записей с пометкой «опечатка»)
  loans.tsv    арабизм → иранские слова, из tools/enrich/arabic_loanwords.tsv

Запуск: python3 tools/export_translit.py. Запускать после правок в этих двух списках, перед сборкой приложения.
"""
import os, re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "translit")


def clean_fa(fa):
    fa = re.sub("[ً-ْٰ]", "", fa or "").replace("ي", "ی").replace("ى", "ی").replace("ك", "ک")
    return re.sub(r"\s+", " ", re.sub("[‌‍]", " ", fa)).strip()


def key(fa):
    return re.sub(r"\s+", "", clean_fa(re.sub("ٔ", "", fa or "")))


def main():
    os.makedirs(OUT, exist_ok=True)
    seen, rows = set(), []
    for line in open(os.path.join(ROOT, "tools", "transcription", "lexicon.tsv"), encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        if len(f) < 2 or not f[0] or not f[1] or (len(f) > 3 and "опечатка" in f[3]):
            continue
        fa = clean_fa(f[0])
        if fa and fa not in seen:
            seen.add(fa)
            rows.append(f"{fa}\t{f[1].strip()}")
    with open(os.path.join(OUT, "lexicon.tsv"), "w", encoding="utf-8") as out:
        out.write("\n".join(rows) + "\n")

    loans = {}
    for line in open(os.path.join(ROOT, "tools", "enrich", "arabic_loanwords.tsv"), encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        if len(f) >= 2 and key(f[0]):
            loans.setdefault(key(f[0]), "|".join([x for x in f[1].split("|") if x][:6]))
    with open(os.path.join(OUT, "loans.tsv"), "w", encoding="utf-8") as out:
        out.write("\n".join(f"{k}\t{v}" for k, v in loans.items()) + "\n")
    print("слов:", len(rows), "арабизмов:", len(loans))


if __name__ == "__main__":
    main()
