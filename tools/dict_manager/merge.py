#!/usr/bin/env python3
"""Объединение строк словаря. Здесь только расчёт: что станет со строкой, которая остаётся. Записывает Store.merge_rows.

Остаётся строка с главным словом, её основное слово не меняется. Основные слова остальных строк уходят в synonyms_per,
их синонимы и примеры дописываются. Что уже есть, второй раз не добавляется.
"""
import itertools, unicodedata

import spell

PAIR_GROUPS = ["synonyms_per", "synonyms_non_persian", "examples_per"]
TRANSLATIONS = [("english", "synonyms_en"), ("russian", "synonyms_ru"), ("german", "synonyms_de")]


def la_key(s):
    return unicodedata.normalize("NFC", s or "").strip().lower()


def fa_key(s):
    return spell._key(s or "")


def same_word(a, b):
    """a, b: (латиница, арабица). Одно слово: совпало всё, что записано у обоих. Разная арабица при той же латинице это другое написание."""
    la_a, la_b, fa_a, fa_b = la_key(a[0]), la_key(b[0]), fa_key(a[1]), fa_key(b[1])
    la_same, fa_same = bool(la_a) and la_a == la_b, bool(fa_a) and fa_a == fa_b
    return (la_same and fa_same) or (la_same and not (fa_a and fa_b)) or (fa_same and not (la_a and la_b))


def main_of(row):
    return row.get("persian_la"), row.get("persian_fa")


def label(pair):
    return " · ".join(x for x in pair[:2] if x)


def group_items(row, group):
    la, fa, tg = (spell.cell_items(row, f"{group}_{s}") for s in ("la", "fa", "tg"))
    return [(a or "", b or "", c or "") for a, b, c in itertools.zip_longest(la, fa, tg)], len(la) != len(fa)


def merge(rows, keep_id):
    """rows: строки в виде хранения, в порядке выбора. Возвращает поля для записи в оставшуюся строку и пояснения."""
    keep = next(r for r in rows if r["id"] == keep_id)
    others = [r for r in rows if r["id"] != keep_id]
    fields, notes, skipped, warnings = {}, [], [], []
    groups = {}
    for g in PAIR_GROUPS:
        groups[g], broken = group_items(keep, g)
        if broken:
            warnings.append(f"У строки {keep_id} в {g} разное число значений латиницы и арабицы: проверьте пары.")
    start = {g: len(v) for g, v in groups.items()}
    known = lambda pair: any(same_word(pair, x) for g in ("synonyms_per", "synonyms_non_persian") for x in groups[g]) or same_word(pair, main_of(keep))
    main_fill = {}

    def add(group, item, why=None):
        if known(item[:2]):
            skipped.append(label(item))
            return
        groups[group].append(item)
        if why:
            notes.append(why)

    for r in others:
        pair = main_of(r)
        if same_word(pair, main_of(keep)):
            notes.append(f"Строка {r['id']}: то же слово ({label(pair)}), остаётся одно.")
            for col in ("persian_la", "persian_fa", "persian_tg"):       # у оставшейся строки чего-то не было
                if not keep.get(col) and r.get(col) and col not in main_fill:
                    main_fill[col] = r[col]
        elif any(pair):
            add("synonyms_per", (pair[0] or "", pair[1] or "", r.get("persian_tg") or ""), f"{label(pair)} уходит в синонимы.")
        for g in ("synonyms_per", "synonyms_non_persian"):
            items, broken = group_items(r, g)
            if broken:
                warnings.append(f"У строки {r['id']} в {g} разное число значений латиницы и арабицы: проверьте пары.")
            for item in items:
                add(g, item)
        items, broken = group_items(r, "examples_per")
        if broken:
            warnings.append(f"У строки {r['id']} в examples_per разное число значений латиницы и арабицы: проверьте пары.")
        for item in items:
            if any(la_key(item[0]) == la_key(x[0]) and fa_key(item[1]) == fa_key(x[1]) for x in groups["examples_per"]):
                skipped.append(item[0] or item[1])
            else:
                groups["examples_per"].append(item)

    fields.update(main_fill)
    for g in PAIR_GROUPS:
        added = groups[g][start[g]:]
        if not added:
            continue
        # Значение без пары идёт в конец, иначе пары ниже него разъедутся: пустые значения база не хранит
        if any(not a or not b for a, b, _ in added):
            warnings.append(f"В {g} есть слово без латиницы или арабицы: списки будут разной длины.")
        items = groups[g][:start[g]] + sorted(added, key=lambda x: not (x[0] and x[1]))
        for n, s in enumerate(("la", "fa", "tg")):
            fields[f"{g}_{s}"] = [x[n] for x in items]

    for main, syn in TRANSLATIONS:
        value, have = keep.get(main), list(spell.cell_items(keep, syn))
        seen = {la_key(v) for v in have} | ({la_key(value)} if value else set())
        count = len(have)
        for r in others:
            for v in ([r[main]] if r.get(main) else []) + spell.cell_items(r, syn):
                k = la_key(v)
                if k in seen:
                    if v != r.get(main):
                        skipped.append(v)
                elif not value:
                    value = v
                    fields[main] = v
                    seen.add(k)
                else:
                    have.append(v)
                    seen.add(k)
        if len(have) > count:
            fields[syn] = have

    if sum(1 for r in rows if spell.cell_items(r, "examples_per_la")) > 1 and any(spell.cell_items(r, c) for r in rows for c in ("examples_en", "examples_ru")):
        warnings.append("У примеров есть переводы: проверьте, что они стоят напротив своих примеров.")
    for r in others:
        for col in ("examples_en", "examples_ru"):
            add_to = fields.get(col, list(spell.cell_items(keep, col)))
            new = add_to + [v for v in spell.cell_items(r, col) if v not in add_to]
            if new != add_to:
                fields[col] = new
    return {"fields": fields, "notes": notes, "skipped": list(dict.fromkeys(skipped)), "warnings": list(dict.fromkeys(warnings))}
