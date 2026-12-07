#!/usr/bin/env python3
"""
Выгружает словарь из Supabase в app/src/main/assets/dictionary.db (SQLite),
который приложение кладёт в себя и ищет по нему без интернета.

Запуск из корня проекта (ключ — публичный anon, тот же что в приложении):
    python3 tools/export_dictionary.py

Запускайте перед каждым выпуском: изменения после выгрузки приложение
докачает само (раз в день, по колонке updated_at).
"""
import datetime
import json
import os
import re
import sqlite3
import sys
import unicodedata
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GRADLE = os.path.join(ROOT, "app", "build.gradle.kts")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "dictionary.db")
PAGE = 1000

FIELDS = [
    "persian_fa", "persian_la",
    "synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa",
    "english", "synonyms_en", "russian", "synonyms_ru",
    "examples_per_la", "examples_per_fa", "examples_en", "examples_ru",
    "persian_tg", "synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "german", "synonyms_de",
]
ARRAYS = {f for f in FIELDS if f.startswith(("synonyms_", "examples_"))}
MAIN = ["persian_la", "persian_fa", "english", "russian", "persian_tg", "german"]
SYNONYMS = ["synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la",
            "synonyms_non_persian_fa", "synonyms_en", "synonyms_ru",
            "synonyms_per_tg", "synonyms_non_persian_tg", "synonyms_de"]

# ── Нормализация. ДОЛЖНА совпадать с SearchNormalizer.kt ──────────────────────
LATIN = {"š": "sh", "č": "ch", "ž": "zh", "ğ": "gh", "'": "", "’": "", "ʼ": "", "‘": "", "-": ""}
ARABIC = {"ي": "ی", "ى": "ی", "ك": "ک", "ة": "ه", "أ": "ا", "إ": "ا", "ٱ": "ا", "‌": " "}
HARAKAT = re.compile("[ً-ٰٟ]")


def normalize(text):
    if not text:
        return ""
    t = text.lower()
    for k, v in LATIN.items():
        t = t.replace(k, v)
    for k, v in ARABIC.items():
        t = t.replace(k, v)
    t = HARAKAT.sub("", t)
    # â→a, é→e, í→i, ё→е …: убираем диакритику у латиницы и кириллицы
    t = "".join(c for c in unicodedata.normalize("NFD", t) if unicodedata.category(c) != "Mn"
                or "؀" <= c <= "ۿ")
    t = unicodedata.normalize("NFC", t)
    return re.sub(r"\s+", " ", t).strip()


def to_cell(value):
    # Массивы храним как JSON-текст, пустые — как NULL
    if isinstance(value, list):
        return json.dumps(value, ensure_ascii=False) if value else None
    return value


def anon_key():
    """Адрес Supabase и публичный anon-ключ: переменные окружения SUPABASE_URL / SUPABASE_ANON_KEY или local.properties."""
    props = {}
    path = os.path.join(ROOT, "local.properties")
    if os.path.exists(path):
        for line in open(path, encoding="utf-8"):
            if "=" in line and not line.lstrip().startswith("#"):
                k, v = line.split("=", 1)
                props[k.strip()] = v.strip()
    url = os.environ.get("SUPABASE_URL") or props.get("SUPABASE_URL")
    key = os.environ.get("SUPABASE_ANON_KEY") or props.get("SUPABASE_ANON_KEY")
    if not url or not key:
        sys.exit("Set SUPABASE_URL and SUPABASE_ANON_KEY (environment or local.properties)")
    return url, key


def fetch_all(base, key):
    rows, last_id = [], 0
    cols = ",".join(["id"] + FIELDS)
    while True:
        # Постранично по id (keyset), а не offset — быстро и без пропусков
        req = urllib.request.Request(
            f"{base}/rest/v1/dictionary?select={cols}&id=gt.{last_id}&order=id.asc&limit={PAGE}",
            headers={"apikey": key, "Authorization": f"Bearer {key}"},
        )
        with urllib.request.urlopen(req, timeout=60) as r:
            page = json.load(r)
        if not page:
            return rows
        rows += page
        last_id = page[-1]["id"]
        print(f"\r  загружено {len(rows)}", end="", flush=True)


def main():
    base, key = anon_key()
    started = datetime.datetime.now(datetime.timezone.utc).isoformat()
    print("Выгрузка словаря из Supabase…")
    rows = fetch_all(base, key)
    print()

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    tmp = OUT + ".tmp"
    if os.path.exists(tmp):
        os.remove(tmp)
    db = sqlite3.connect(tmp)
    db.executescript(f"""
        PRAGMA page_size = 4096;
        CREATE TABLE words (
            id INTEGER PRIMARY KEY,
            {", ".join(f + " TEXT" for f in FIELDS)},
            search_main TEXT NOT NULL,   -- |латиница|арабица|english|русский| (нормализованы)
            search_syn TEXT NOT NULL     -- все синонимы через |
        );
        CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
    """)

    def pack(row, names):
        parts = []
        for n in names:
            v = row.get(n)
            for item in (v if isinstance(v, list) else [v]):
                s = normalize(item)
                if s:
                    parts.append(s)
        return "|" + "|".join(parts) + "|"

    db.executemany(
        f"INSERT INTO words (id, {', '.join(FIELDS)}, search_main, search_syn) "
        f"VALUES ({', '.join('?' * (len(FIELDS) + 3))})",
        [
            [r["id"]]
            + [to_cell(r.get(f)) for f in FIELDS]
            + [pack(r, MAIN), pack(r, SYNONYMS)]
            for r in rows
        ],
    )
    # version — чтобы приложение заменило старую копию базы после обновления
    db.executemany("INSERT INTO meta VALUES (?, ?)", [
        ("version", datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%d%H%M%S")),
        ("synced_at", started),
        ("count", str(len(rows))),
    ])
    db.commit()
    db.execute("VACUUM")
    db.close()
    os.replace(tmp, OUT)
    print(f"Готово: {len(rows)} слов → {os.path.relpath(OUT, ROOT)} ({os.path.getsize(OUT) / 1e6:.1f} МБ)")


if __name__ == "__main__":
    main()
