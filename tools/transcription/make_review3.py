#!/usr/bin/env python3
"""stage2_review.xlsx: слова этапа 1 и случайные строки, собранные из них."""
import collections, os, random, re, sqlite3
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
COL = {"L": PatternFill("solid", fgColor="F8BBD0"), "M": PatternFill("solid", fgColor="FFE0B2")}
LABEL = {"H": "высокая", "M": "средняя", "L": "низкая"}
db = sqlite3.connect(f"{HERE}/work.db")
split = lambda s: [t for t in re.split(r"[\s‌‍]+", s or "") if t]
freq = collections.Counter()
for fa, in db.execute("select trim(persian_fa) from words where trim(coalesce(persian_fa,''))<>''"):
    freq.update(split(fa))
lex = [l.rstrip("\n").split("\t") for l in open(f"{HERE}/lexicon.tsv", encoding="utf-8") if l.strip()]
lex.sort(key=lambda p: ("LMH".index(p[2]), -freq[p[0]]))
def sheet(wb, title, heads, widths, rows, rtl=(), conf=None):
    ws = wb.create_sheet(title); ws.append(heads)
    for i, w in enumerate(widths):
        ws.column_dimensions[chr(65 + i)].width = w
        c = ws.cell(1, i + 1); c.font, c.fill = B, HEAD
    for r in rows:
        ws.append(r); n = ws.max_row
        for c in ws[n]:
            c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True, horizontal="right" if c.column in rtl else None)
        ws.cell(n, len(heads)).fill = EDIT
        if conf and r[conf - 1] != "высокая":
            ws.cell(n, conf).fill = COL["M" if r[conf - 1] == "средняя" else "L"]
    ws.freeze_panes = "A2"; ws.auto_filter.ref = ws.dimensions
wb = Workbook(); ws = wb.active; ws.title = "Как проверять"
for line in ["Этап 2: 5 000 частых слов. В базе и в приложении пока ничего не изменено.", "",
    "Что править: только жёлтый столбец «Исправление». Если всё верно, оставьте его пустым.", "Пример записи: čárâğ", "",
    "«Слова» — все слова этапа. Сверху сомнительные: омографы и заимствования. Смотреть все не обязательно.",
    "«Строки» — 150 случайных строк, собранных из этих слов автоматически. Здесь видно, как правила ставят изафет и слитное написание.", "",
    "Сочетания собираются простыми правилами. Ошибки на листе «Строки» ожидаемы: они покажут, что доделать на следующем проходе."]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 110; ws["A1"].font = Font(name="Arial", size=13, bold=True)
sheet(wb, "Слова", ["Арабица", "Транскрипция", "Уверенность", "Употреблений", "Заметка", "Исправление"], [22, 24, 12, 12, 48, 24],
      [[p[0], p[1], LABEL[p[2]], freq[p[0]], p[3] if len(p) > 3 else "", None] for p in lex], rtl=(1,), conf=3)
rows = db.execute("select id,trim(persian_fa),trim(persian_la),la_new,english,russian from words where la_status='lexicon' and trim(persian_fa) like '% %'").fetchall()
random.seed(20261105)
sheet(wb, "Строки", ["id", "Арабица", "Было", "Стало", "English", "Русский", "Исправление"], [9, 26, 26, 26, 26, 26, 26],
      [list(r) + [None] for r in random.sample(rows, min(150, len(rows)))], rtl=(2,))
p = f"{HERE}/stage2_review.xlsx"; wb.save(p); print(p, len(lex), "сочетаний со статусом lexicon", len(rows))
