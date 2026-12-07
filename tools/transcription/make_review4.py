#!/usr/bin/env python3
"""phrases_review.xlsx: 200 случайных прочитанных сочетаний на проверку автору."""
import os, random, sqlite3
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
db = sqlite3.connect(f"{HERE}/work.db")
rows = db.execute("select id,trim(persian_fa),trim(persian_la),la_new,english,russian from words where la_status='phrase'").fetchall()
random.seed(20261106)
wb = Workbook(); ws = wb.active; ws.title = "Как проверять"
for line in ["200 случайных сочетаний, прочитанных вручную. В базе и в приложении пока ничего не изменено.", "",
    "Что править: только жёлтый столбец «Исправление». Если всё верно, оставьте его пустым.", "Пример записи: nânpaz", "",
    "Смотрите изафет и слитное написание. Ваши правки дадут настоящую долю ошибок: сейчас её оценивал только я."]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 100; ws["A1"].font = Font(name="Arial", size=13, bold=True)
s = wb.create_sheet("Сочетания"); heads = ["id", "Арабица", "Было", "Стало", "English", "Русский", "Исправление"]; s.append(heads)
for i, w in enumerate([9, 28, 28, 28, 26, 26, 26]):
    s.column_dimensions[chr(65 + i)].width = w
    c = s.cell(1, i + 1); c.font, c.fill = B, HEAD
for r in random.sample(rows, 200):
    s.append(list(r) + [None]); n = s.max_row
    for c in s[n]:
        c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True, horizontal="right" if c.column == 2 else None)
    s.cell(n, 7).fill = EDIT
s.freeze_panes = "A2"; s.auto_filter.ref = s.dimensions
p = f"{HERE}/phrases_review.xlsx"; wb.save(p); print(p)
