#!/usr/bin/env python3
"""Чтение сочетаний с изафетом партиями.
  python3 read_batch.py next 500 [ezafe|rest|joined|verb]  — показать партию и запомнить её в current_batch.tsv
  python3 read_batch.py done fixes.tsv — записать партию в phrases_done.tsv с исправлениями из fixes.tsv
Флаги переводов в fixes: четвёртый столбец не нужен, пишите в translation_flags через третий столбец.
"""
import re, sqlite3, sys
from compose import HERE, is_verb
from validate import check
nosp = lambda s: re.sub(r"[\s‌‍]+", "", s or "")
CUR = f"{HERE}/current_batch.tsv"
if sys.argv[1] == "next":
    MODE = sys.argv[3] if len(sys.argv) > 3 else "ezafe"
    db = sqlite3.connect(f"{HERE}/work.db")
    done = {l.split("\t")[0] for l in open(f"{HERE}/phrases_done.tsv", encoding="utf-8") if l.strip()}
    rows = db.execute("select trim(persian_fa),la_new,english,russian from words where la_status='lexicon' and trim(persian_fa) like '% %' order by id").fetchall()
    uniq = {}
    for fa, la, en, ru in rows:
        if fa in done or fa in uniq:
            continue
        w = la.split()
        if MODE == "ezafe":
            ok = re.search(r"[^ ]é ", la) and not w[-1].endswith(("dan", "tan"))
        elif MODE == "rest":    # изафет с глаголом, несколько слов с глаголом, пары, прочее
            ok = len(w) > 1 and not (len(w) == 2 and is_verb(w[-1]))
        elif MODE == "joined":  # собрано слитно
            ok = len(w) == 1
        else:                   # слово + глагол
            ok = len(w) == 2 and is_verb(w[-1])
        if ok:
            uniq[fa] = (la, (en or "").strip().replace("\n", " ")[:22])
    print("осталось", len(uniq))
    batch = list(uniq.items())[:int(sys.argv[2])]
    with open(CUR, "w", encoding="utf-8") as f:
        for fa, (la, en) in batch:
            f.write(f"{fa}\t{la}\n"); print(fa, la, en, sep="\t")
else:
    fixes = {}
    for line in open(sys.argv[2], encoding="utf-8"):
        if line.strip():
            p = line.rstrip("\n").split("\t")
            fixes[p[0]] = p[1]
    cur = [l.rstrip("\n").split("\t") for l in open(CUR, encoding="utf-8") if l.strip()]
    keys = {c[0] for c in cur}
    bad = [(f, l) for f, l in fixes.items() if not check(nosp(f), nosp(l))]
    unknown = [f for f in fixes if f not in keys]
    with open(f"{HERE}/phrases_done.tsv", "a", encoding="utf-8") as f:
        for fa, la in cur:
            f.write(f"{fa}\t{fixes.get(fa, la)}\n")
    print("записано", len(cur), "исправлено", len(fixes), "не прошли", bad, "нет в партии", unknown)
