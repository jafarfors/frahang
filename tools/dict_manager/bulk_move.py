#!/usr/bin/env python3
"""Перенос неиранского слова в synonyms_non_persian по всему словарю.

Ищется слово целиком (غیر в «غیر جنسی») и в начале слитного слова (غیرممکن). Латиницей тоже можно: ğayr.
Синоним переезжает из synonyms_per в synonyms_non_persian вместе с арабицей и кириллицей.
Основное слово переезжает, а его место занимает первый иранский синоним. Если иранских синонимов нет,
основное слово остаётся (иначе у строки не будет заголовка) и только отмечается в synonyms_non_persian,
или, по желанию автора, уходит совсем.
"""
import re, unicodedata

import merge, spell

ZW = re.compile(r"[\s‌‍]+")


def norm_fa(s):
    return re.sub("[ً-ْٰٔ]", "", s or "").replace("ي", "ی").replace("ك", "ک")


def norm_la(s):
    return unicodedata.normalize("NFC", s or "").lower()


def how(word, la, fa):
    """'word' — отдельное слово, 'joined' — начало слитного, None — нет."""
    if spell.ARAB.search(word):
        w, tokens = norm_fa(word).strip(), [t for t in ZW.split(norm_fa(fa)) if t]
    else:
        w, tokens = norm_la(word).strip(), [t for t in re.split(r"[\s-]+", norm_la(la)) if t]
    if not w:
        return None
    if w in tokens:
        return "word"
    if any(t.startswith(w) and t != w for t in tokens):
        return "joined"
    return None


def iranian_first(cands):
    """Порядок замены основного слова: сначала без арабских признаков (список арабизмов, буквы ث ح ذ ص ض ط ظ ع)."""
    arabic = lambda x: spell._key(x[1]) in spell.LOANS() or any(ch in spell.ARABIC_ONLY for ch in (x[1] or ""))
    return sorted(cands, key=arabic)


def items(row, g):
    la, fa, tg = (spell.cell_items(row, f"{g}_{s}") for s in ("la", "fa", "tg"))
    if len(la) != len(fa):
        return None
    return [(a, b, tg[i] if i < len(tg) else "") for i, (a, b) in enumerate(zip(la, fa))]


def find(store, word):
    """Где встречается слово: основное слово и иранские синонимы. Неиранские пропускаются, они уже на месте."""
    word = (word or "").strip()
    if len(word) < 2:
        raise ValueError("Введите слово хотя бы из двух букв.")
    fa_side = bool(spell.ARAB.search(word))
    like = f"%{norm_fa(word) if fa_side else word}%"
    cols = ("persian_fa", "synonyms_per_fa") if fa_side else ("persian_la", "synonyms_per_la")
    sql = f"select * from words where {cols[0]} like ? or {cols[1]} like ?"
    if not fa_side:
        sql = f"select * from words where lower({cols[0]}) like lower(?) or lower({cols[1]}) like lower(?)"
    out = []
    with store.lock:
        rows = [dict(r) for r in store.db.execute(sql, (like, like))]
    for row in rows:
        per = items(row, "synonyms_per")
        main_kind = how(word, row["persian_la"], row["persian_fa"])
        if main_kind:
            rest = iranian_first([x for x in (per or []) if not how(word, x[0], x[1])])
            non = items(row, "synonyms_non_persian") or []
            marked = any(merge.same_word((row["persian_la"], row["persian_fa"]), x[:2]) for x in non)
            out.append({"id": row["id"], "where": "main", "index": None, "kind": main_kind, "marked": marked and not rest,
                        "la": row["persian_la"], "fa": row["persian_fa"], "tg": row["persian_tg"],
                        "english": row["english"] or row["russian"] or "",
                        "promote": {"la": rest[0][0], "fa": rest[0][1], "tg": rest[0][2]} if rest else None})
        if per is None:
            continue
        for i, (la, fa, tg) in enumerate(per):
            k = how(word, la, fa)
            if k:
                out.append({"id": row["id"], "where": "synonym", "index": i, "kind": k, "la": la, "fa": fa, "tg": tg,
                            "english": row["english"] or row["russian"] or "", "main": f"{row['persian_la'] or ''} {row['persian_fa'] or ''}".strip()})
    out.sort(key=lambda x: (x["where"] != "main", x["kind"] != "word", x["la"] or ""))
    return out


def plan(row, picks, word, drop_main):
    """Новые поля строки. picks: выбранные места ('main' и/или индексы синонимов)."""
    per = items(row, "synonyms_per") or []
    non = items(row, "synonyms_non_persian") or []
    fields, note = {}, None
    moved = [per[i] for i in sorted(i for i in picks if i != "main")]
    per = [x for i, x in enumerate(per) if i not in picks]
    add = lambda item: non.append(item) if not any(merge.same_word(item[:2], x[:2]) for x in non) else None
    if "main" in picks:
        old = (row["persian_la"] or "", row["persian_fa"] or "", row["persian_tg"] or "")
        # Новое основное слово: первый иранский синоним, в котором нет переносимого слова
        rest = iranian_first([x for x in per if not how(word, x[0], x[1])])
        if rest:
            new = rest[0]
            per.remove(new)
            fields.update(persian_la=new[0], persian_fa=new[1], persian_tg=new[2] or None)
            add(old)
            note = f"основным стало {new[0]}"
        elif drop_main:
            fields.update(persian_la=None, persian_fa=None, persian_tg=None)
            add(old)
            note = "основное слово пустое"
        else:
            add(old)
            note = "основное осталось, отмечено в non_persian"
    for item in moved:
        add(item)
    for g, lst in (("synonyms_per", per), ("synonyms_non_persian", non)):
        for n, s in enumerate(("la", "fa", "tg")):
            fields[f"{g}_{s}"] = [x[n] for x in lst]
    return fields, note


def apply(store, word, picks, drop_main=False):
    """picks: [{id, where, index}]. Всё одно действие: одна «Отмена» возвращает словарь как было."""
    by_row = {}
    for p in picks:
        by_row.setdefault(int(p["id"]), set()).add("main" if p["where"] == "main" else int(p["index"]))
    updates, notes = [], []
    for row_id, ps in by_row.items():
        row = store.row(row_id)
        if not row:
            continue
        fields, note = plan(row, ps, word, drop_main)
        updates.append((row_id, fields))
        if note:
            notes.append({"id": row_id, "note": note})
    store.apply_batch([], updates, f"В non_persian: {word} ({len(updates)})")
    return {"rows": len(updates), "ids": [u[0] for u in updates], "notes": notes}
