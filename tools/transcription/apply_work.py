#!/usr/bin/env python3
"""Пересобирает рабочую копию словаря work.db. Supabase и assets не трогает.

Статус строки (la_status):
  gold      — проверено автором (gold.tsv)
  phrase    — сочетание прочитано вручную (phrases_done.tsv)
  lexicon   — все слова из lexicon.tsv, сочетание собрано правилами compose.py
  mech      — исправлены только согласные, гласные как были, прошло проверку по арабице
  mech_fail — не прошло проверку, нужно разбирать вручную
  fragment  — строка без арабицы из указателя другого словаря, прочитана вручную (fragments_done.tsv)
"""
import collections, json, os, re, shutil, sqlite3
from compose import GLUED, HERE, compose, link, load_lexicon, pair_tokens, split
from validate import check

ROOT = os.path.dirname(os.path.dirname(HERE))
# Словарь до первой загрузки: от него считаются все правки (git show 81be384:app/src/main/assets/dictionary.db)
SRC, WORK = f"{HERE}/source.db", f"{HERE}/work.db"
nosp = lambda s: re.sub(r"[\s‌‍]+", "", s or "")
JUNK = re.compile(r"[ً-ْٰ‌‍\xa0]")


def mech(fa, la):
    s = JUNK.sub("", la).strip().lower()
    s = re.sub(r"\s+", " ", s).replace("’", "'").replace("‘", "'").replace("ء", "'")
    letters = iter([c for c in fa if c in "قغ"])
    s = re.sub("gh", lambda _: {"ق": "q", "غ": "ğ"}.get(next(letters, ""), "gh"), s)
    if "چ" in fa:
        s = s.replace("ch", "č")
    if "ش" in fa:
        s = s.replace("sh", "š")
    if "ژ" in fa:
        s = s.replace("jh", "ž")
    if "خ" in fa:
        s = s.replace("kh", "x")
    if "ع" in fa:
        s = s.replace("'", "‘")
        if fa.startswith("ع") and not s.startswith("‘"):
            s = "‘" + s
    else:
        s = s.replace("'", "")
    return s


GLUED_MECH = set()  # склеенные с و слова текущего запуска


def mech_tokens(fa, la):
    ft, lt = split(fa), split(la)
    if len(ft) != len(lt):
        return mech(fa, la)
    out, pair = [], False
    for n, (f, l) in enumerate(zip(ft, lt)):
        if n and f == "و":
            pair = True; continue
        m = mech(f, l)
        if n and f.startswith("و") and f in GLUED_MECH and re.match("v", m):
            m = re.sub("^v[aé]?", "", m); pair = True
        if f.endswith(("ه", "ہ")) and len(f) > 3 and m.endswith(("éh", "eh")):
            m = m[:-2] + "á"
        # Правки автора: -گی даёт -ágí, конечная ی даёт -í
        if re.search("گ(ی|ان|انه|انی)$", f):
            m = re.sub(r"[eé]g(i|í|ân|âná|âní)$", r"ág\1", m)
        if f.endswith("ی") and len(f) > 2 and m.endswith("i"):
            m = m[:-1] + "í"
        if pair and out:
            out[-1] = link(out[-1]); out.append(m); pair = False
        else:
            out.append(m)
    return " ".join(out)


def main():
    shutil.copyfile(SRC, WORK)
    db = sqlite3.connect(WORK)
    db.executescript("ALTER TABLE words ADD la_new TEXT; ALTER TABLE words ADD la_status TEXT; ALTER TABLE words ADD syn_new TEXT;")
    lex = load_lexicon()
    GLUED_MECH.update(GLUED)
    GLUED_MECH.update(t for t in {w for r in db.execute("select persian_fa from words") for w in split(r[0])} if t.startswith("و") and len(t) > 2 and t not in lex and t[1:] in lex)
    gold = {}
    for line in open(f"{HERE}/gold.tsv", encoding="utf-8"):
        p = line.rstrip("\n").split("\t")
        if len(p) >= 3:
            gold[int(p[0])] = p[2]
    syn_gold = {}
    p2 = f"{HERE}/pilot2.tsv"
    for line in open(p2, encoding="utf-8"):
        p = (line.rstrip("\n").split("\t") + ["", ""])[:4]
        if p[2]:
            syn_gold[int(p[0])] = p[2].split("|")

    phrases = {}
    for line in open(f"{HERE}/phrases_done.tsv", encoding="utf-8"):
        if line.strip():
            f, l = line.rstrip("\n").split("\t")[:2]
            phrases[f] = l

    # Второе написание по просьбе автора: идёт в синонимы, чтобы слово искалось и так
    variants = collections.defaultdict(list)
    for line in open(f"{HERE}/variants.tsv", encoding="utf-8"):
        if line.strip():
            f, l = line.rstrip("\n").split("\t")[:2]
            variants[f].append(l)

    stats, syn_stats = collections.Counter(), collections.Counter()
    fails = []
    rows = db.execute("select id,trim(persian_fa),trim(persian_la),synonyms_per_fa,synonyms_per_la from words "
                      "where trim(coalesce(persian_fa,''))<>''").fetchall()
    for i, fa, la, sf, sl in rows:
        toks = pair_tokens(split(fa), lex)
        if i in gold:
            new, st = gold[i], "gold"
        elif fa in phrases:
            new, st = phrases[fa], "phrase"
        elif all(t in lex for t in toks):
            new, st = compose([lex[t] for t in toks]), "lexicon"
        else:
            new = mech_tokens(fa, la or "")
            st = "mech" if new and check(nosp(fa), nosp(new)) else "mech_fail"
            if st == "mech_fail":
                fails.append((i, fa, la or "", new))
        stats[st] += 1

        syn = None
        if sf:
            sf_l, sl_l = json.loads(sf), json.loads(sl or "[]")
            if i in syn_gold and len(syn_gold[i]) == len(sf_l):
                syn = syn_gold[i]; syn_stats["gold"] += len(syn)
            else:
                syn = []
                for n, f in enumerate(sf_l):
                    ft = pair_tokens(split(f), lex)
                    if f in phrases:
                        syn.append(phrases[f]); syn_stats["phrase"] += 1
                    elif all(t in lex for t in ft):
                        syn.append(compose([lex[t] for t in ft])); syn_stats["lexicon"] += 1
                    else:
                        l = (sl_l[n] if n < len(sl_l) else "") or ""
                        m = mech_tokens(f, l)
                        syn.append(m)
                        syn_stats["mech" if m and check(nosp(f), nosp(m)) else "mech_fail"] += 1
        if fa in variants:
            sf_l = json.loads(sf or "[]")
            for v in variants[fa]:
                syn = (syn or []) + [v]; sf_l.append(fa); syn_stats["variant"] += 1
            db.execute("update words set synonyms_per_fa=? where id=?", (json.dumps(sf_l, ensure_ascii=False), i))
        db.execute("update words set la_new=?,la_status=?,syn_new=? where id=?",
                   (new, st, json.dumps(syn, ensure_ascii=False) if syn else None, i))
    fragments = {}
    for line in open(f"{HERE}/fragments_done.tsv", encoding="utf-8"):
        if line.strip("\n"):
            f, l = line.rstrip("\n").split("\t")[:2]
            fragments[f.strip()] = l
    for i, la in db.execute("select id,trim(persian_la) from words where trim(coalesce(persian_fa,''))='' and persian_la is not null").fetchall():
        if la.strip() in fragments:
            db.execute("update words set la_new=?,la_status='fragment' where id=?", (fragments[la.strip()], i))
            stats["fragment"] += 1
    db.commit()
    with open(f"{HERE}/mech_fail.tsv", "w", encoding="utf-8") as f:
        for r in fails:
            f.write("\t".join(map(str, r)) + "\n")
    print("строки", dict(stats))
    print("синонимы", dict(syn_stats))
    for r in fails[:25]:
        print("  ", *r[1:], sep=" | ")


if __name__ == "__main__":
    main()
