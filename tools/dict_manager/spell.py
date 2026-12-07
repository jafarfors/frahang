#!/usr/bin/env python3
"""Правописание: что недопустимо в каком столбце. Каждая находка: level, msg и, если можно, fix (готовый текст)."""
import json, os, re, unicodedata
from validate import TANVIN, an_ending, check, ends_tanvin

ERROR, WARN, HINT = "error", "warn", "hint"      # подсказка не считается ошибкой и не красит таблицу
LA_COLS = {"persian_la", "synonyms_per_la", "synonyms_non_persian_la", "examples_per_la"}
FA_COLS = {"persian_fa", "synonyms_per_fa", "synonyms_non_persian_fa", "examples_per_fa"}
RU_COLS = {"russian", "synonyms_ru", "examples_ru"}
EN_COLS = {"english", "synonyms_en", "examples_en"}
TG_COLS = {"persian_tg", "synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg"}
DE_COLS = {"german", "synonyms_de"}
EXAMPLES = {"examples_per_la", "examples_per_fa", "examples_en", "examples_ru"}
ARRAYS = {"synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa",
          "synonyms_en", "synonyms_ru", "examples_per_la", "examples_per_fa", "examples_en", "examples_ru",
          "synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "synonyms_de"}
SISTERS = [("persian_la", "persian_fa"), ("synonyms_per_la", "synonyms_per_fa"),
           ("synonyms_non_persian_la", "synonyms_non_persian_fa"), ("examples_per_la", "examples_per_fa")]

CYR = re.compile("[Ѐ-ӿ]")
ARAB = re.compile("[؀-ۿﭐ-ﻼ]")
LATIN = re.compile("[A-Za-zÀ-ɏ]")
ALPHABET = set("abdefghjklmnpqrstuvxyzâáéiíuúğšžč‘ -")
# «/» в примерах разделяет полустишия (Шахнаме), это не ошибка
PUNCT = set(".,!?:;«»()\"…–—/")
# Меняется вместе с правилами: Store пересчитывает err/warn у всех строк
SPELL_REV = "4"
QUOTES = "’'ʼ`´′‛ʻʹ"
LOOKALIKE = {"ā": "â", "ä": "â", "à": "â", "ī": "i", "ì": "í", "ū": "u", "ù": "ú", "ü": "u", "ē": "é", "è": "é", "ê": "é",
             "ë": "é", "ă": "a", "î": "i", "û": "u", "ı": "i", "ş": "š", "ç": "č", "ǧ": "ğ", "ġ": "ğ"}
DIGRAPHS = {"sh": "š", "ch": "č", "zh": "ž", "gh": "ğ", "kh": "x"}
FA_FIX = {"ي": "ی", "ى": "ی", "ك": "ک"}
FA_ALLOWED = re.compile("[ء-غـ-ٰٟٹ-ۓ ‌‍،؟؛-]")


def _tidy(t):
    return re.sub(r"[ \t\xa0]+", " ", t).strip()


def check_value(col, text):
    """Находки в одном значении столбца."""
    out = []
    if not text:
        return out

    def add(level, msg, fix=None):
        out.append({"level": level, "msg": msg, **({"fix": fix} if fix is not None and fix != text else {})})

    nfc = unicodedata.normalize("NFC", text)
    if nfc != text:
        add(WARN, "буквы с диакритикой записаны двумя знаками", nfc)
    if _tidy(text) != text:
        add(WARN, "лишний пробел", _tidy(text))
    if "‌" in text and col in LA_COLS | EN_COLS | RU_COLS:
        add(ERROR, "невидимый знак (ZWNJ)", text.replace("‌", ""))

    if CYR.search(text) and col not in RU_COLS | TG_COLS:
        add(ERROR, f"кириллица в {col}: {''.join(sorted(set(CYR.findall(text))))}. Она только в русских столбцах")

    if col in LA_COLS:
        if ARAB.search(text):
            add(ERROR, "арабица в столбце латиницы")
        t = nfc
        if any(q in t for q in QUOTES):
            fixed = re.sub(f"[{QUOTES}]", "‘", t)
            add(WARN, "кавычка: для ع пишется только ‘", fixed)
            t = fixed
        if t != t.lower():
            add(WARN, "заглавные буквы: все слова строчными", t.lower())
            t = t.lower()
        like = [c for c in t if c in LOOKALIKE]
        if like:
            add(ERROR, f"буквы не из алфавита: {' '.join(sorted(set(like)))}", "".join(LOOKALIKE.get(c, c) for c in t))
        if col != "examples_per_la":
            for sep in ",/;":
                if sep in t:
                    add(ERROR, f"в одном значении знак «{sep}»: так пишут несколько слов, в столбце должно быть одно")
                    break
        allowed = ALPHABET | (PUNCT if col in EXAMPLES else set())
        allowed_all = allowed | set(QUOTES) | set(LOOKALIKE) | set(",/;")
        bad = sorted({c for c in t if c not in allowed_all and not CYR.match(c) and not ARAB.match(c)})
        if bad:
            shown = " ".join("пробел" if c.isspace() else c for c in bad)
            add(ERROR, f"лишние знаки, в алфавите их нет: {shown}")
        for dg, ok in DIGRAPHS.items():
            if dg in t:
                add(WARN, f"«{dg}»: если это один звук, пишется {ok}", t.replace(dg, ok))
                out[-1]["digraph"] = True
        for w in re.split(r"[\s-]+", t):
            if len(w) >= 3 and not re.search("[aâáeéiíuú]", w):
                add(WARN, f"слово без гласных: {w}")
                break
    elif col in FA_COLS:
        if LATIN.search(text):
            add(ERROR, "латиница в столбце арабицы")
        fixed = "".join(FA_FIX.get(c, c) for c in nfc)
        if fixed != nfc:
            add(WARN, "арабские ي/ك: в персидском ی и ک", fixed)
        extra = PUNCT if col in EXAMPLES else set()
        bad = sorted({c for c in text if not FA_ALLOWED.match(c) and c not in extra and not LATIN.match(c)
                      and not CYR.match(c) and c not in "‌‍\xa0"})
        if bad:
            add(ERROR, "лишние знаки: " + " ".join(bad))
    elif col in RU_COLS:
        if ARAB.search(text):
            add(ERROR, "арабица в русском столбце")
        if LATIN.search(text) and col == "russian":
            add(WARN, "латинские буквы в русском столбце")
    elif col in EN_COLS | DE_COLS:
        if ARAB.search(text):
            add(ERROR, "арабица в столбце перевода")
    elif col in TG_COLS:
        if ARAB.search(text) or LATIN.search(text):
            add(ERROR, "в таджикском столбце только кириллица")
    return out


def cell_items(row, col):
    v = row.get(col)
    if v is None or v == "":
        return []
    if isinstance(v, str) and col in ARRAYS:
        return json.loads(v)
    return v if isinstance(v, list) else [v]


def consonants_match(fa, la):
    """Целиком и, если слов поровну, по словам: у слова на -an (قبلا) внутри фразы окончание иначе не видно."""
    fa = fa.replace("\u200c", "").replace("\u200d", "")
    if check(re.sub(r"\s+", "", fa), re.sub(r"\s+", "", la)):
        return True
    fw, lw = fa.split(), la.split()
    return len(fw) == len(lw) and all(check(f, l) for f, l in zip(fw, lw))


def tanvin_notes(la, fa):
    """Слова на -an: اً, а у ا ещё и بالا/قبلا. Возвращает (уровень, сторона, текст, исправление этой стороны, исправление другой).

    Подсказка про لا не считается ошибкой: если её оставить без внимания, слово иранское (bâlâ, lâlâ).
    """
    if not fa or LATIN.search(fa):
        return []
    fw, lw = fa.split(" "), la.split(" ") if la else None
    if lw is not None and len(lw) != len(fw):
        return []
    out = []
    swap = lambda words, i, new: " ".join(new if k == i else w for k, w in enumerate(words))
    for i, w in enumerate(fw):
        l = lw[i] if lw else ""
        if ends_tanvin(w):
            if lw and not l.endswith("an"):
                out.append((WARN, "la", f"{w} читается на -an: {an_ending(l)}", swap(lw, i, an_ending(l)), None))
        elif w.endswith("ا") and len(w) > 2 and l.endswith("an"):         # نسبتا nésbatan, قبلا qablan
            new = w + TANVIN
            out.append((HINT, "fa", f"Окончание -an пишется через танвин: {new}", swap(fw, i, new), None))
        elif w.endswith("لا") and len(w) > 2:                              # لا без -an: спрашиваем только про него
            new = w + TANVIN
            if not lw:
                out.append((HINT, "fa", f"Если это слово на -an, пишите {new}. Если иранское, оставьте как есть.", swap(fw, i, new), None))
            elif re.search("l[âaá]$", l):
                out.append((HINT, "fa", f"Если это слово на -an: {new}, {an_ending(l)}. Если иранское, оставьте как есть.", swap(fw, i, new), swap(lw, i, an_ending(l))))
    return out


def check_row(row):
    """Все находки строки: {column: [находки]}. Массивы проверяются по элементам."""
    found = {}

    def put(col, item, idx=None):
        if idx is not None:
            item = dict(item, index=idx)
        found.setdefault(col, []).append(item)

    for col in LA_COLS | FA_COLS | RU_COLS | EN_COLS | TG_COLS | DE_COLS:
        items = cell_items(row, col)
        for n, v in enumerate(items):
            for it in check_value(col, v):
                put(col, it, n if col in ARRAYS else None)
    for la_col, fa_col in SISTERS:
        la, fa = cell_items(row, la_col), cell_items(row, fa_col)
        if la_col != "persian_la" and bool(la or fa) and len(la) != len(fa):
            put(fa_col, {"level": WARN, "msg": f"разное число значений: латиница {len(la)}, арабица {len(fa)}"})
        if len(la) == len(fa) and la_col != "examples_per_la":
            for n, (a, b) in enumerate(zip(la, fa)):
                if a and b and not ARAB.search(a) and not LATIN.search(b):
                    if not consonants_match(b, a):
                        put(la_col, {"level": WARN, "msg": f"согласные не сходятся с арабицей: {a} / {b}"},
                            n if la_col in ARRAYS else None)
                    elif la_col in found:
                        # mazhab: z+h, арабица подтверждает, что это два звука
                        found[la_col] = [i for i in found[la_col] if not (i.get("digraph") and i.get("index") == (n if la_col in ARRAYS else None))]
                        if not found[la_col]:
                            del found[la_col]
    for la_col, fa_col in SISTERS[:3]:
        la, fa = cell_items(row, la_col), cell_items(row, fa_col)
        for n, b in enumerate(fa):
            for level, side, msg, fix, also in tanvin_notes(la[n] if len(la) == len(fa) else None, b):
                col = fa_col if side == "fa" else la_col
                put(col, {"level": level, "msg": msg, "fix": fix, **({"also": also} if also else {})}, n if col in ARRAYS else None)
    loan = LOANS().get(_key(cell_items(row, "persian_fa")[0])) if cell_items(row, "persian_fa") else None
    if loan is not None:
        tail = f" Иранские слова: {', '.join(loan[:6])}." if loan else ""
        put("persian_fa", {"level": WARN, "msg": "Арабизм из списка: ему место в synonyms_non_persian." + tail})
    for n, v in enumerate(cell_items(row, "synonyms_per_fa")):
        if _key(v) in LOANS():
            put("synonyms_per_fa", {"level": WARN, "msg": f"Арабизм из списка: {v}. Ему место в synonyms_non_persian.", "index": n})
    return found


_loans = None
ARABIC_ONLY = "ثحذصضطظع"


def _key(s):
    s = re.sub("[\u064b-\u0652\u0670\u0654]", "", s or "").replace("ي", "ی").replace("ك", "ک")
    return re.sub(r"[\s\u200c\u200d]+", "", s)


def LOANS():
    """Список арабизмов автора: tools/enrich/arabic_loanwords.tsv. Ключ — арабица без пробелов."""
    global _loans
    if _loans is None:
        _loans = {}
        path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "enrich", "arabic_loanwords.tsv")
        if os.path.exists(path):
            for line in open(path, encoding="utf-8"):
                a, b, *_ = line.rstrip("\n").split("\t")
                _loans[_key(a)] = [x for x in b.split("|") if x]
    return _loans


def suspect_arabic(fa):
    """Подозрение по буквам, только для окна правки: в таблице цветом не отмечается, ошибается часто (تهران, صد)."""
    if not fa or _key(fa) in LOANS():
        return None
    letters = sorted(set(fa) & set(ARABIC_ONLY))
    return f"Возможно, арабское слово: буквы {' '.join(letters)} редки в иранских словах. Проверьте по кнопкам словарей." if letters else None


def counts(found):
    err = sum(1 for items in found.values() for i in items if i["level"] == ERROR)
    warn = sum(1 for items in found.values() for i in items if i["level"] == WARN)
    return err, warn
