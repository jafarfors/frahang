#!/usr/bin/env python3
"""synonyms_review.xlsx: 100 случайных синонимов, прочитанных вручную, на проверку автору."""
import json, os, random, sqlite3
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
START, END = 6767, 8709  # строки партии в phrases_done.tsv
read = {l.split("\t")[0] for l in open(f"{HERE}/phrases_done.tsv", encoding="utf-8").read().splitlines()[START:END]}
typos = dict(l.rstrip("\n").split("\t")[:2] for l in open(f"{HERE}/arabic_typos.tsv", encoding="utf-8") if l.strip())
db = sqlite3.connect(f"{HERE}/work.db")
seen = {}
for i, sf, sl, sn, fa, la, en, ru in db.execute("select id,synonyms_per_fa,synonyms_per_la,syn_new,trim(persian_fa),la_new,english,russian from words where syn_new is not null order by id"):
    fs, ls, ns = json.loads(sf or "[]"), json.loads(sl or "[]"), json.loads(sn)
    for n, f in enumerate(fs):
        if f in read and f not in seen:
            seen[f] = (i, f, ls[n] if n < len(ls) else None, ns[n], fa or None, la, en, ru, typos.get(f))
random.seed(20261104)
wb = Workbook(); ws = wb.active; ws.title = "Как проверять"
for line in ["100 случайных синонимов, прочитанных вручную. В базе и в приложении пока ничего не изменено.", "",
    "Что править: только жёлтый столбец «Исправление». Если всё верно, оставьте его пустым.", "Пример записи: nânpaz", "",
    "Смотрите гласные, изафет и слитное написание.",
    "Столбец «Было» показывает старую запись: у этих синонимов в ней нет гласных.",
    "Столбец «Как должно быть» заполнен, если я считаю арабицу опечаткой. Согласные в «Стало» пока идут по опечатке.",
    "Столбцы «Слово», «English» и «Русский» относятся к строке словаря, к которой привязан синоним."]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 100; ws["A1"].font = Font(name="Arial", size=13, bold=True)
s = wb.create_sheet("Синонимы")
heads = ["id", "Арабица", "Было", "Стало", "Слово: арабица", "Слово: латиница", "English", "Русский", "Как должно быть", "Исправление"]
s.append(heads)
for i, w in enumerate([9, 26, 22, 26, 20, 20, 22, 22, 22, 26]):
    s.column_dimensions[chr(65 + i)].width = w
    c = s.cell(1, i + 1); c.font, c.fill = B, HEAD
for r in random.sample(list(seen.values()), 100):
    s.append(list(r) + [None]); n = s.max_row
    for c in s[n]:
        c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True, horizontal="right" if c.column in (2, 5, 9) else None)
    s.cell(n, len(heads)).fill = EDIT
s.freeze_panes = "A2"; s.auto_filter.ref = s.dimensions
p = f"{HERE}/synonyms_review.xlsx"; wb.save(p); print(p, "на выбор", len(seen))
