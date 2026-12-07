#!/usr/bin/env python3
"""Общее для шагов обогащения словаря (tools/enrich). Шаги только читают frahang.db и пишут свои файлы в tools/enrich/out."""
import json, os, re, sqlite3, sys, zipfile, html, collections

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
sys.path[:0] = [os.path.join(ROOT, "tools", "dict_manager"), HERE]
from convert import Converter, base_pairs, clean_fa  # noqa: E402

DATA = os.path.join(ROOT, "checkData")
OUT = os.path.join(HERE, "out")
os.makedirs(OUT, exist_ok=True)
LOCAL = os.path.join(os.environ.get("FRAHANG_DATA") or os.path.join(ROOT, "tools", "dict_manager", "data"), "frahang.db")
L = lambda s: json.loads(s) if s else []
JUNK = re.compile(r"[\^A-Za-z0-9۰-۹٠-٩�]")


def nf(s):
    """Ключ сравнения арабицы: без огласовок, ZWNJ и пробелов, ی и ک персидские."""
    return re.sub(r"\s+", "", clean_fa(s or "").replace("ٔ", "").replace("ـ", ""))


def std_fa(s):
    """Стандартное написание арабицы: персидские ی и ک, без огласовок, пробел вместо ZWNJ."""
    if not s:
        return s
    t = clean_fa(s).replace("ٔ", "").replace("ـ", "").replace("ة", "ه")
    # پیشگوئی → پیشگویی, زانوئی → زانویی: ئ перед ی в окончании пишем как ی
    return re.sub("(?<=[اوآ])ئی", "یی", t)


def rows(path=LOCAL):
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    db.row_factory = sqlite3.Row
    return [dict(r) for r in db.execute("select * from words order by id")]


def read_exc():
    z = zipfile.ZipFile(os.path.join(DATA, "EnglishPersianWordDatabaseEXC.xlsx"))
    ss = [html.unescape("".join(re.findall(r"<t(?: [^>]*)?>(.*?)</t>", si, flags=re.S)))
          for si in re.findall(r"<si>(.*?)</si>", z.read("xl/sharedStrings.xml").decode(), flags=re.S)]
    out = []
    for r in re.findall(r"<row [^>]*>(.*?)</row>", z.read("xl/worksheets/sheet1.xml").decode(), flags=re.S):
        c = [ss[int(v)] if 't="s"' in a else v for a, v in re.findall(r"<c ([^>]*)>(?:<f>.*?</f>)?<v>(.*?)</v></c>", r)]
        if len(c) == 2:
            out.append((c[0].strip(), c[1].strip()))
    return out[1:]
