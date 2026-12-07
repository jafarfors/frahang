#!/usr/bin/env python3
"""stage4_review.xlsx: 100 случайных слов и 100 сочетаний этапа 4 на проверку автору."""
import os, random, sqlite3, subprocess
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
WORDS_BEFORE, PHRASES = 10000, (10200, 11038)  # записей до этапа 4; строки этапа в phrases_done.tsv
db = sqlite3.connect(f"{HERE}/work.db")
lex = [l.rstrip("\n").split("\t") for l in open(f"{HERE}/lexicon.tsv", encoding="utf-8") if l.strip()][WORDS_BEFORE:]
mark = {p[0]: p[2] if len(p) > 2 else "H" for p in lex}
phrases = {l.split("\t")[0] for l in list(open(f"{HERE}/phrases_done.tsv", encoding="utf-8"))[PHRASES[0]:PHRASES[1]] if l.strip()}
all_rows = db.execute("select id,trim(persian_fa),trim(persian_la),la_new,english,russian,la_status from words").fetchall()
def first_per_fa(rows):
    seen = {}
    for r in rows:
        seen.setdefault(r[1], r[:6])
    return list(seen.values())
words = first_per_fa(r for r in all_rows if r[1] in mark and r[6] == "lexicon")
phr = first_per_fa(r for r in all_rows if r[1] in phrases and r[6] == "phrase")
random.seed(20261105)
wb = Workbook(); ws = wb.active; ws.title = "Как проверять"
for line in ["100 слов и 100 сочетаний этапа 4, выбранных случайно. В базе и в приложении пока ничего не изменено.", "",
    "Что править: только жёлтый столбец «Исправление». Если всё верно, оставьте его пустым.", "Пример записи: nânpaz", "",
    "В словах смотрите гласные. В сочетаниях смотрите ещё изафет и слитное написание.",
    "Пометка M или L значит, что я сомневался в слове. Такие слова попали в выборку наравне с остальными.",
    "Столбец «Было» показывает старую запись. Ваши правки дадут настоящую долю ошибок: сейчас её оценивал только я."]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 100; ws["A1"].font = Font(name="Arial", size=13, bold=True)
def sheet(title, rows, with_mark):
    s = wb.create_sheet(title)
    heads = ["id", "Арабица", "Было", "Стало", "English", "Русский"] + (["Пометка"] if with_mark else []) + ["Исправление"]
    widths = [9, 28, 28, 28, 26, 26] + ([10] if with_mark else []) + [26]
    s.append(heads)
    for i, w in enumerate(widths):
        s.column_dimensions[chr(65 + i)].width = w
        c = s.cell(1, i + 1); c.font, c.fill = B, HEAD
    for r in random.sample(rows, 100):
        s.append(list(r) + ([mark[r[1]]] if with_mark else []) + [None]); n = s.max_row
        for c in s[n]:
            c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True, horizontal="right" if c.column == 2 else None)
        s.cell(n, len(heads)).fill = EDIT
    s.freeze_panes = "A2"; s.auto_filter.ref = s.dimensions
sheet("Слова", words, True)
sheet("Сочетания", phr, False)
p = f"{HERE}/stage4_review.xlsx"; wb.save(p); print(p, "слов на выбор", len(words), "сочетаний на выбор", len(phr))
