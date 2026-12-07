#!/usr/bin/env python3
"""Собирает pilot2_review.xlsx: 200 новых строк с синонимами и подозрительные переводы."""
import json, os
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
def sheet(wb, title, heads, widths, rows, rtl=()):
    ws = wb.create_sheet(title); ws.append(heads)
    for i, w in enumerate(widths):
        ws.column_dimensions[chr(65 + i)].width = w
        c = ws.cell(1, i + 1); c.font, c.fill = B, HEAD
    for r in rows:
        ws.append(r); n = ws.max_row
        for c in ws[n]:
            c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True, horizontal="right" if c.column in rtl else None)
        ws.cell(n, len(heads)).fill = EDIT
    ws.freeze_panes = "A2"; ws.auto_filter.ref = ws.dimensions
wb = Workbook(); ws = wb.active; ws.title = "Как проверять"
for line in ["Вторая пробная партия: 200 новых строк. В базе и в приложении пока ничего не изменено.", "",
    "Что править: только жёлтый столбец «Исправление». Если всё верно, оставьте его пустым.",
    "Если неверен синоним, впишите в «Исправление» весь исправленный список или только нужное слово.",
    "Пример записи: zéréhpúš", "",
    "Листы:", "«Строки» — слово и синонимы: было → стало.",
    "«Переводы» — переводы, которые я считаю неверными. Они пока не исправляются, это список на потом.",
    "Если перевод в списке на самом деле верен, напишите это в «Исправление».", "",
    "Цель пробы: меньше 5% строк с ошибками. После этого можно браться за весь словарь."]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 100; ws["A1"].font = Font(name="Arial", size=13, bold=True)
rows = json.load(open(f"{HERE}/pilot2_rows.json", encoding="utf-8"))
sheet(wb, "Строки", ["id", "Арабица", "Было", "Стало", "English", "Русский", "Синонимы: арабица", "Синонимы: было", "Синонимы: стало", "Исправление"],
      [9, 24, 24, 26, 24, 24, 30, 30, 30, 26],
      [[r["id"], r["fa"], r["old"], r["new"], r["en"], r["ru"], r["syn_fa"], r["syn_old"], r["syn_new"], None] for r in rows], rtl=(2, 7))
flag = [r for r in rows if r["flag"]]
sheet(wb, "Переводы", ["id", "Слово", "English", "Русский", "Замечание", "Исправление"], [9, 26, 26, 28, 46, 26],
      [[r["id"], r["new"], r["en"], r["ru"], r["flag"], None] for r in flag])
p = f"{HERE}/pilot2_review.xlsx"; wb.save(p); print(p, len(rows), len(flag))
