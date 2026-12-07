#!/usr/bin/env python3
"""Собирает pilot_review.xlsx для проверки автором словаря."""
import json, os, re, sqlite3, unicodedata
from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
F, B = Font(name="Arial", size=11), Font(name="Arial", size=11, bold=True, color="FFFFFF")
HEAD, EDIT = PatternFill("solid", fgColor="004049"), PatternFill("solid", fgColor="FFF9C4")
COL = {"L": PatternFill("solid", fgColor="F8BBD0"), "M": PatternFill("solid", fgColor="FFE0B2")}
LABEL = {"H": "высокая", "M": "средняя", "L": "низкая"}

def sheet(wb, title, heads, widths, rows, edit_col, conf_col=None, rtl_col=None):
    ws = wb.create_sheet(title)
    ws.append(heads)
    for i, w in enumerate(widths):
        ws.column_dimensions[chr(65 + i)].width = w
        c = ws.cell(1, i + 1); c.font, c.fill = B, HEAD
    for r in rows:
        ws.append(r)
        n = ws.max_row
        for c in ws[n]:
            c.font = F; c.alignment = Alignment(vertical="top", wrap_text=True)
        ws.cell(n, edit_col).fill = EDIT
        if rtl_col: ws.cell(n, rtl_col).alignment = Alignment(horizontal="right", vertical="top", wrap_text=True)
        if conf_col and r[conf_col - 1] in ("средняя", "низкая"):
            ws.cell(n, conf_col).fill = COL["M" if r[conf_col - 1] == "средняя" else "L"]
    ws.freeze_panes = "A2"
    ws.auto_filter.ref = ws.dimensions
    return ws

wb = Workbook()
ws = wb.active; ws.title = "Как проверять"
for line in [
    "Пробная партия транскрипции. В базе и в приложении пока ничего не изменено.",
    "",
    "Что править: только жёлтый столбец «Исправление». Если транскрипция верна, оставьте его пустым.",
    "Пример: в строке «پاتولوژی → pâtuluží», если нужно другое написание, впишите его в «Исправление».",
    "",
    "Листы:",
    "«Строки» — 200 случайных строк словаря: было → стало. Сверху самые сомнительные.",
    "«Слова» — 531 слово: 300 самых частых и все слова из этих строк. Правка здесь исправит слово во всём словаре.",
    "«Обрывки» — 60 примеров разбора склеенных строк без арабского написания.",
    "",
    "Уверенность: розовый — низкая, оранжевый — средняя. Начинайте с них.",
    "Проверка по арабице прошла для всех слов: согласные совпадают. Гласные проверяете вы.",
]:
    ws.append([line]); ws.cell(ws.max_row, 1).font = F
ws.column_dimensions["A"].width = 110
ws["A1"].font = Font(name="Arial", size=13, bold=True)

rows = json.load(open(f"{HERE}/pilot_rows.json", encoding="utf-8"))
rows.sort(key=lambda r: ("LMH".index(r["conf"]), r["old"] == r["new"]))
sheet(wb, "Строки", ["id", "Арабица", "Было", "Стало", "English", "Русский", "Уверенность", "Заметка", "Исправление"],
      [9, 24, 24, 24, 26, 22, 12, 34, 24],
      [[r["id"], r["fa"], r["old"], r["new"], r["en"], r["ru"], LABEL[r["conf"]], r["note"], None] for r in rows],
      9, 7, 2)

lex = [l.rstrip("\n").split("\t") for l in open(f"{HERE}/lexicon.tsv", encoding="utf-8") if l.strip()]
lex.sort(key=lambda p: "LMH".index(p[2]))
sheet(wb, "Слова", ["Арабица", "Транскрипция", "Уверенность", "Заметка", "Исправление"], [22, 24, 12, 48, 24],
      [[p[0], p[1], LABEL[p[2]], p[3] if len(p) > 3 else "", None] for p in lex], 5, 3, 1)

# ── Обрывки: C/S/Z при распознавании заменили č/š/ž ──
db = sqlite3.connect(f"file:{ROOT}/app/src/main/assets/dictionary.db?mode=ro", uri=True)
def key(s):
    s = s.lower()
    for a, b in {"š": "s", "č": "c", "ž": "z", "ğ": "g", "'": "", "’": "", "‘": "", "x": "x"}.items():
        s = s.replace(a, b)
    return "".join(c for c in unicodedata.normalize("NFD", s) if unicodedata.category(c) != "Mn")
known = set()
for la in db.execute("select trim(persian_la) from words where trim(coalesce(persian_fa,''))<>''"):
    if la[0]: known.add(key(la[0]))
restore = lambda t: t.replace("C", "č").replace("S", "š").replace("Z", "ž").lower().replace("ũ", "ú").replace("ü", "ú")
frag = [r for r in db.execute("select id,persian_la from words where trim(coalesce(persian_fa,''))='' and persian_la is not null")]
import random
random.seed(5); out = []
for i, la in random.sample(frag, 60):
    toks = [t for t in la.split() if not re.fullmatch(r"[\d:.,\[\]\-]+", t)]
    new = [restore(t) for t in toks]
    out.append([i, la, " | ".join(new), "есть в словаре" if all(key(t) in known for t in new) else "новое слово", None])
sheet(wb, "Обрывки", ["id", "Сейчас", "Разбор на слова", "Статус", "Исправление"], [9, 34, 34, 28, 24], out, 5)

path = f"{HERE}/pilot_review.xlsx"
wb.save(path); print(path)
