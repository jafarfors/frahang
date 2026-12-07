#!/usr/bin/env python3
"""Список арабизмов из ArabicLoanWords.docx → arabic_loanwords.tsv: арабизм, иранские слова через |, исходная запись."""
import html, os, re, sys, zipfile
from common import HERE, clean_fa, std_fa

DOC = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser("~/Downloads/ArabicLoanWords.docx")
x = zipfile.ZipFile(DOC).read("word/document.xml").decode("utf-8")
lines = [html.unescape("".join(re.findall(r"<w:t(?: [^>]*)?>(.*?)</w:t>", p, flags=re.S))).strip() for p in re.findall(r"<w:p[ >].*?</w:p>", x, flags=re.S)]
lines = lines[next(i for i, l in enumerate(lines) if l == "فهرست"):]
DESCR = re.compile("^(از نام|نامی |نام |یکی از |به معنی |همان )")
out, seen, skipped = [], set(), []
for l in lines:
    if "=" not in l:
        continue
    a, b = l.split("=", 1)
    a = std_fa(a)
    if not a or re.search("[A-Za-z]", b):
        skipped.append(l); continue
    # (از اورنگ پارسی است): сам документ говорит, что слово иранское
    if re.search(r"پارسی است|فارسی است", b):
        skipped.append(l); continue
    words = []
    for w in re.split("[،,؛;]", re.sub(r"\([^)]*\)", "", b)):
        w = std_fa(w).strip(" .")
        if not w or DESCR.match(w) or len(w.split()) > 4 or w == a:
            continue
        # آرامش دادن/بخشیدن: косая черта внутри записи — вариант последнего слова
        if "/" in w:
            head, *tails = w.split("/")
            parts = head.split()
            words.append(head)
            words += [" ".join(parts[:-1] + [t.strip()]) for t in tails if t.strip()]
        elif w not in words:
            words.append(w)
    if a in seen:              # اَشکال и اِشکال: после снятия огласовок одна запись
        prev = next(r for r in out if r[0] == a)
        out[out.index(prev)] = (a, "|".join(dict.fromkeys(prev[1].split("|") + words)).strip("|"), prev[2] + " // " + l)
        continue
    seen.add(a)
    out.append((a, "|".join(dict.fromkeys(words)), l))
with open(os.path.join(HERE, "arabic_loanwords.tsv"), "w", encoding="utf-8") as f:
    for r in out:
        f.write("\t".join(r) + "\n")
print("записей", len(out), "без иранской замены", sum(1 for r in out if not r[1]), "пропущено", len(skipped))
print(skipped[:12])
print([r[:2] for r in out if not r[1]][:15])
