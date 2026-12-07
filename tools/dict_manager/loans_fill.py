#!/usr/bin/env python3
"""Иранские замены из списка арабизмов автора (tools/enrich/arabic_loanwords.tsv).

Три источника в строке:
- main: в основном слове есть слово из списка (قیمت گذاشتن) — предлагается та же фраза с заменой (ارزش گذاشتن);
- per: то же в иранском синониме;
- non: у строки нет иранского слова, а к её неиранским синонимам в списке есть замены.
Записывается только то, что отметил автор. Латиница: у фразы меняется только заменённое слово, остальное как было.
"""
import re

import bulk_move, merge, spell

HOMOGRAPHS = {"آن", "شکر"}      # «тот», «сахар»: в фразах это почти всегда иранские слова
MAX_ALTS = 4
SPLIT = re.compile(r"([\s‌]+)")
_iranian = None


def iranian_words():
    """Слова, которые в списке стоят иранской заменой и сами арабизмом не числятся."""
    global _iranian
    if _iranian is None:
        loans = spell.LOANS()
        _iranian = {spell._key(fa) for alts in loans.values() for fa in alts} - set(loans)
    return _iranian


def arab_tokens(fa):
    """Слова из списка внутри значения: [(номер слова, слово, замены)]."""
    parts = SPLIT.split(fa or "")
    out = []
    for n, t in enumerate(parts[::2]):
        k = spell._key(t)
        if k and k not in HOMOGRAPHS and spell.LOANS().get(k):
            out.append((n, t, spell.LOANS()[k][:MAX_ALTS]))
    return out


def replace_token(fa, la, n, alt, conv, cache):
    """Фраза с заменой n-го слова. Латиница: меняется только это слово, если слов столько же.
    Окончание прежнего слова сохраняется: изафет (masnu‘í → qimaté…), -vu, -u."""
    parts = SPLIT.split(fa)
    old = parts[2 * n]
    parts[2 * n] = alt
    new_fa = "".join(parts)
    for w in (alt, old):
        if w not in cache:
            cache[w] = conv.to_la(w)
    lw = (la or "").split()
    if la and len(lw) == len(parts[::2]):
        base, cur = cache[old]["text"], lw[n]
        tail = cur[len(base):] if base and cur.startswith(base) and len(cur) - len(base) <= 3 else ""
        lw[n] = cache[alt]["text"] + tail
        return new_fa, " ".join(lw), cache[alt]["kind"]
    a = conv.to_la(new_fa)
    return new_fa, a["text"], a["kind"]


def scan(store):
    """Где есть что предложить, без конвертации: она дорогая и делается только для показанной страницы."""
    with store.lock:
        rows = [dict(r) for r in store.db.execute("select * from words")]
    found = []
    for row in rows:
        per = bulk_move.items(row, "synonyms_per")
        if per is None:
            continue                               # списки разной длины: такую строку правят вручную
        non = bulk_move.items(row, "synonyms_non_persian") or []
        has_main = bool((row["persian_fa"] or "").strip() or (row["persian_la"] or "").strip())
        src = []
        if arab_tokens(row["persian_fa"]):
            src.append({"where": "main", "index": None, "la": row["persian_la"], "fa": row["persian_fa"]})
        for i, (la, fa, _) in enumerate(per):
            if arab_tokens(fa):
                src.append({"where": "per", "index": i, "la": la, "fa": fa})
        if non and (not per or not has_main):
            if any(spell.LOANS().get(spell._key(x[1])) or spell._key(x[1]) in iranian_words() for x in non):
                src.append({"where": "non", "index": None, "la": None, "fa": None})
        if src:
            kind = "empty" if not has_main else "main" if src[0]["where"] == "main" else "per" if src[0]["where"] == "per" else "empty"
            found.append((row, src, kind))
    order = {"empty": 0, "main": 1, "per": 2}
    found.sort(key=lambda f: (order[f[2]], f[0]["persian_la"] or ""))
    return found


def expand(row, src, conv, cache):
    """Варианты замен для показа."""
    have = [(row["persian_la"], row["persian_fa"])] + [x[:2] for g in ("synonyms_per", "synonyms_non_persian") for x in (bulk_move.items(row, g) or [])]
    known = lambda fa: any(h[1] and spell._key(h[1]) == spell._key(fa) for h in have)
    out = []
    for s in src:
        alts = []
        if s["where"] in ("main", "per"):
            for n, word, repl in arab_tokens(s["fa"]):
                whole = len(SPLIT.split(s["fa"])[::2]) == 1
                for alt in repl:
                    fa, la, kind = replace_token(s["fa"], s["la"], n, alt, conv, cache)
                    if not known(fa):
                        alts.append({"fa": fa, "la": la, "kind": kind, "for": word, "phrase": not whole})
        else:
            seen = set()
            for la, fa, _ in bulk_move.items(row, "synonyms_non_persian") or []:
                if spell._key(fa) in iranian_words():
                    alts.append({"fa": fa, "la": la, "kind": "move", "for": None, "phrase": False})
                    seen.add(spell._key(fa))
            for w in spell.cell_items(row, "synonyms_non_persian_fa"):
                for fa in spell.LOANS().get(spell._key(w)) or []:
                    k = spell._key(fa)
                    if k in seen or known(fa):
                        continue
                    seen.add(k)
                    if fa not in cache:
                        cache[fa] = conv.to_la(fa)
                    alts.append({"fa": fa, "la": cache[fa]["text"], "kind": cache[fa]["kind"], "for": w, "phrase": False})
        if alts:
            out.append(dict(s, alts=alts))
    return out


def candidates(store, conv, offset=0, limit=30, scope="all"):
    found = [f for f in scan(store) if scope == "all" or f[2] == scope]
    cache, page = {}, []
    for row, src, kind in found[offset:offset + limit]:
        sources = expand(row, src, conv, cache)
        if sources:
            page.append({"id": row["id"], "la": row["persian_la"], "fa": row["persian_fa"], "english": row["english"], "russian": row["russian"],
                         "non": spell.cell_items(row, "synonyms_non_persian_la"), "non_fa": spell.cell_items(row, "synonyms_non_persian_fa"),
                         "empty_main": kind == "empty" and not (row["persian_fa"] or row["persian_la"]), "kind": kind, "sources": sources})
    counts = {k: sum(1 for f in found if f[2] == k) for k in ("empty", "main", "per")} if scope == "all" else None
    return {"total": len(found), "counts": counts, "items": page}


def plan(row, sources):
    """sources: [{where, index, fa, picks: [{fa, la, move}], make_main, move_out}]. Возвращает поля или None."""
    per = bulk_move.items(row, "synonyms_per") or []
    non = bulk_move.items(row, "synonyms_non_persian") or []
    add = lambda lst, it: lst.append(it) if not any(merge.same_word(it[:2], x[:2]) for x in lst) else None
    clean = lambda picks: [(p["la"].strip(), p["fa"].strip(), p.get("tg") or "") for p in picks if p.get("fa", "").strip() and p.get("la", "").strip()]
    fields, changed = {}, False
    main = (row["persian_la"] or "", row["persian_fa"] or "", row["persian_tg"] or "")
    for s in sources:
        picks = s.get("picks") or []
        if s["where"] == "per":
            item = next((x for x in per if spell._key(x[1]) == spell._key(s.get("fa"))), None)
            for p in clean(picks):
                add(per, p); changed = True
            if item and s.get("move_out", True) and picks:
                per.remove(item); add(non, item); changed = True
        elif s["where"] == "main":
            picks = clean(picks)
            if not picks:
                continue
            if s.get("make_main", True):
                new = picks.pop(0)
                add(non, main)
                main = (new[0], new[1], "")
                fields.update(persian_la=new[0], persian_fa=new[1], persian_tg=None)
            for p in picks:
                add(per, p)
            changed = True
        else:
            for p in picks:
                if p.get("move"):                    # иранское слово из неиранских: переезжает со своей кириллицей
                    hit = next((x for x in non if merge.same_word((p["la"], p["fa"]), x[:2])), None)
                    if hit:
                        non.remove(hit); p["tg"] = hit[2]
            picks = clean(picks)
            if not picks:
                continue
            if not (main[0] or main[1]) or s.get("make_main"):
                new = picks.pop(0)
                if main[0] or main[1]:
                    add(non, main)
                main = new
                fields.update(persian_la=new[0], persian_fa=new[1], persian_tg=new[2] or None)
            for p in picks:
                add(per, p)
            changed = True
    if not changed:
        return None
    for g, lst in (("synonyms_per", per), ("synonyms_non_persian", non)):
        for n, s in enumerate(("la", "fa", "tg")):
            fields[f"{g}_{s}"] = [x[n] for x in lst]
    return fields


def apply(store, items):
    """items: [{id, sources: [...]}]. Одно действие: одна «Отмена» возвращает всё."""
    updates = []
    for it in items:
        row = store.row(int(it["id"]))
        if not row:
            continue
        fields = plan(row, it.get("sources") or [])
        if fields:
            updates.append((row["id"], fields))
    if updates:
        store.apply_batch([], updates, f"Иранские замены из списка: {len(updates)}")
    return [u[0] for u in updates]
