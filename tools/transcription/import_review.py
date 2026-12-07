#!/usr/bin/env python3
"""Переносит правки автора из таблицы в эталон gold.tsv: id, арабица, транскрипция, заметка."""
import re, sys, os
from openpyxl import load_workbook
HERE = os.path.dirname(os.path.abspath(__file__))
wb = load_workbook(sys.argv[1], data_only=True)
rows = list(wb["Строки"].iter_rows(values_only=True))[1:]
out, kinds = [], {"ezafe": 0, "join": 0, "other": 0, "same": 0}
for i, fa, old, new, en, ru, conf, note, fix in rows:
    comment = ""
    if fix:
        s = str(fix).strip()
        if s.startswith("Русский"):
            comment, s = s, new
        elif ". Русский" in s:
            s, c = s.split(". ", 1); comment = c
        s = s.split("/")[0].strip()           # из двух вариантов берём первый
        s = s.lower().replace("’", "‘")        # заглавные поставил редактор таблицы
        # начальный ع в правках потерялся при наборе, правило автора: пишется всегда
        if fa.startswith("ع") and not s.startswith("‘"):
            s = "‘" + s
    else:
        s = new
    out.append((i, fa, s, comment))
    if not fix or s == new: kinds["same"] += 1
    elif s.replace(" ", "") == new.replace(" ", ""): kinds["join"] += 1
    elif re.sub(r"[é\s]", "", s) == re.sub(r"[é\s]", "", new): kinds["ezafe"] += 1
    else: kinds["other"] += 1; print("прочее:", new, "→", s)
with open(f"{HERE}/gold.tsv", "w", encoding="utf-8") as f:
    for r in out: f.write("\t".join(map(str, r)) + "\n")
print(kinds)
