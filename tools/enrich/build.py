#!/usr/bin/env python3
"""Собирает обогащённый словарь: tools/enrich/out/enriched.db. Источник frahang.db не меняется.

Порядок задан автором: новые слова из EnglishPersianWordDatabaseEXC, русский и немецкий, примеры,
дубликаты по english, арабизмы, таджикский. Отчёт: out/report.json, карта объединений: out/merged.tsv.
"""
import collections, csv, json, os, re, sqlite3, sys, unicodedata
from common import *
from tajik import sentence_tg, to_tajik

conn = sqlite3.connect(os.path.join(ROOT, "tools/transcription/work.db"))
OLD = {r[0] for r in conn.execute("select id from words where la_status='mech'")}
ARR = ["synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa", "synonyms_en", "synonyms_ru",
       "examples_per_la", "examples_per_fa", "examples_en", "examples_ru"]
CAP = 5
report = collections.OrderedDict()


def load():
    rs = rows()
    # Пустая строка из кнопки «+ Строка» на сервер не уходит и в сборку не попадает
    rs = [r for r in rs if r["id"] > 0 or r["persian_la"] or r["persian_fa"] or r["english"] or r["russian"]]
    bad = [r["id"] for r in rs if r["id"] < 0]
    if bad:
        print("ВНИМАНИЕ: в программе есть незагруженные новые строки:", bad)
    for r in rs:
        for c in ARR:
            r[c] = L(r[c])
        r.update(german=None, synonyms_de=[], persian_tg=None, synonyms_per_tg=[], synonyms_non_persian_tg=[], examples_per_tg=[])
    return rs


def en_index(rs):
    idx = collections.defaultdict(list)
    for r in rs:
        if r["english"]:
            idx[r["english"].strip().lower()].append(r)
    for r in rs:
        for e in r["synonyms_en"]:
            k = e.strip().lower()
            if r not in idx[k]:
                idx[k].append(r)
    return idx


def has_fa(r, n):
    return n == nf(r["persian_fa"]) or any(n == nf(x) for x in r["synonyms_per_fa"] + r["synonyms_non_persian_fa"])


def add_syn(r, la, fa, col="synonyms_per"):
    if not has_fa(r, nf(fa)):
        r[col + "_la"].append(la); r[col + "_fa"].append(fa)
        return True
    return False


def corpus_freq():
    """Как часто слово встречается в персидских предложениях translation_data: помогает выбрать основное слово."""
    cache = os.path.join(OUT, "freq.json")
    if os.path.exists(cache):
        return collections.Counter(json.load(open(cache, encoding="utf-8")))
    c = collections.Counter()
    for line in open(os.path.join(DATA, "translation_data.tsv"), encoding="utf-8"):
        fa = line.rstrip("\n").split("\t")[-1]
        c.update(sentence_tokens(std_fa(fa)))
    c = collections.Counter({k: v for k, v in c.items() if v >= 3})
    json.dump(c, open(cache, "w", encoding="utf-8"), ensure_ascii=False)
    return c


def word_rank(fa, freq):
    """Чем больше, тем лучше подходит в основные: частое одиночное слово, без глагола-сочетания."""
    toks = sentence_tokens(std_fa(fa) or "")
    if not toks:
        return 0
    rank = min(freq.get(t, 0) for t in toks) / (10 ** (len(toks) - 1))
    # ام, را, به: короткие слова частые как части других слов, а не как основное значение
    return rank / 1000 if len(nf(fa)) < 3 else rank


# ── Шаг 3. EnglishPersianWordDatabaseEXC ────────────────────────────────────
def step_exc(rs, conv):
    read = {}
    for l in open(os.path.join(HERE, "exc_read.tsv"), encoding="utf-8"):
        a, b, c = l.rstrip("\n").split("\t")
        read[a] = (b, c)
    idx = en_index(rs)
    st = collections.Counter()
    unread = []
    next_id = max(r["id"] for r in rs) + 1
    for l in open(os.path.join(OUT, "exc_new.tsv"), encoding="utf-8"):
        en, raw, fa, la, kind = l.rstrip("\n").split("\t")
        if fa in read:
            fa, la = read[fa]
            if fa == "-":
                st["выброшено при чтении"] += 1
                continue
        elif kind == "guess":
            unread.append((en, fa, la))
            st["догадка без чтения: не добавлено"] += 1
            continue
        fa = std_fa(fa)
        target = idx.get(en, [None])[0]
        if target is None:
            r = {k: ([] if isinstance(v, list) else None) for k, v in rs[0].items()}
            r.update(id=next_id, english=en, persian_la=la, persian_fa=fa, new_row=True, search_main="", search_syn="", err=0, warn=0)
            next_id += 1
            rs.append(r); idx[en].append(r)
            st["новая строка"] += 1
        elif not target["persian_fa"]:
            target["persian_fa"] = fa
            if not target["persian_la"]:
                target["persian_la"] = la
            st["заполнено основное слово"] += 1
        elif add_syn(target, la, fa):
            st["добавлен синоним"] += 1
        else:
            st["уже было"] += 1
        conv.add(la, fa, "phrase")
    report["exc"] = st
    report["exc_unread"] = unread[:40]


# ── Шаг 4. Русский и немецкий ───────────────────────────────────────────────
def split_tr(s):
    out = []
    for t in re.split("[,;]", s or ""):
        t = re.sub(r"\([^)]*\)", "", t).strip()
        if t:
            out.append(t)
    return out


def step_ru(rs):
    csv.field_size_limit(10 ** 7)
    idx = en_index(rs)
    hits = collections.defaultdict(list)
    for f in ("nouns", "verbs", "adjectives", "others"):
        for line, d in enumerate(csv.DictReader(open(os.path.join(DATA, f + ".csv"), encoding="utf-8", newline=""), delimiter="\t")):
            bare = (d.get("bare") or "").strip()
            ens = split_tr(d.get("translations_en"))
            if not bare or not ens:
                continue
            for pos, e in enumerate(ens):
                for k in (e.lower(), re.sub("^to ", "", e.lower())):
                    for r in idx.get(k, []):
                        hits[r["id"]].append((pos, line, bare, ens, split_tr(d.get("translations_de")), (d.get("partner") or "").strip()))
                    if k in idx:
                        break
    byid = {r["id"]: r for r in rs}
    st = collections.Counter()
    same = lambda a, b: a.replace("ё", "е").lower() == b.replace("ё", "е").lower()
    for i, cands in hits.items():
        r = byid[i]
        cands.sort(key=lambda c: (c[0], c[1]))
        top = cands[0]
        if not r["russian"]:
            r["russian"] = top[2]; st["russian заполнен"] += 1
        added = 0
        extra = [c[2] for c in cands[:CAP + 1]] + [p.strip() for p in top[5].split(",") if p.strip()]
        for w in extra:
            if added >= CAP:
                break
            if not same(w, r["russian"]) and not any(same(w, x) for x in r["synonyms_ru"]):
                r["synonyms_ru"].append(w); added += 1
        st["synonyms_ru дополнено"] += bool(added)
        if top[0] != 0:          # слово стоит в переводах не первым: значит, у русского слова другой главный смысл
            continue
        for e in top[3][:CAP + 1]:
            if not r["english"]:
                r["english"] = e
            elif e.lower() != r["english"].strip().lower() and e.lower() not in [x.lower() for x in r["synonyms_en"]] and len(r["synonyms_en"]) < CAP:
                r["synonyms_en"].append(e)
        if top[4]:
            r["german"] = top[4][0]
            r["synonyms_de"] = top[4][1:CAP + 1]
            st["german заполнен"] += 1
    report["russian"] = st


# ── Шаг 5. Примеры ──────────────────────────────────────────────────────────


def sentence_tokens(fa):
    return [t for t in re.split(r"[\s]+", re.sub(r"[.,!?،؟؛«»]", " ", fa)) if t]


def sentence_la(fa, conv, memo):
    """Предложение слово за словом. Изафет в арабице не пишется, поэтому его здесь нет: чтение черновое."""
    tokens = re.findall(r"[^\s.,!?،؟؛«»]+|[.,!?،؟؛«»]", re.sub(r"(^| )(ن?می) ", r"\1\2", fa))
    la, tg = [], []
    for t in tokens:
        if t in ".,!?،؟؛«»":
            p = {"،": ",", "؟": "?", "؛": ";"}.get(t, t)
            la.append(p); tg.append(p)
            continue
        if t == "و":
            la.append("va"); tg.append("ва")
            continue
        if t not in memo:
            a = conv._fa_lookup(t)
            x = conv.lex.get(t) or (a[0] if a else None) or conv._fa_word(t)[0]
            if t.startswith(("می", "نمی")) and re.match("(na)?m[ií]", x):
                x = re.sub("^(na)?m[ií]", lambda m: (m.group(1) or "") + "mé", x)
            memo[t] = (x, to_tajik(x, t))
        la.append(memo[t][0]); tg.append(memo[t][1])
    join = lambda parts: re.sub(r"\s+([.,!?;«»])", r"\1", " ".join(parts))
    return join(la), join(tg)


def step_examples(rs, conv):
    fa_index = collections.defaultdict(list)
    for r in rs:
        n = sentence_tokens(std_fa(r["persian_fa"]) or "")
        if 1 <= len(n) <= 3:
            fa_index[tuple(n)].append(r["id"])
    known = set(conv.fa2la) | set(conv.lex)
    # Предложения из translation_data не используются: автор убрал их 2026-11-05, разрешения на приложение у набора нет.
    # Шахнаме: только арабица, без перевода. Индексы examples_en совпадают с первыми примерами, стихи идут последними
    verses = collections.defaultdict(list)
    inside = False
    for line in open(os.path.join(DATA, "shahnameh_PostgreSQL.sql"), encoding="utf-8"):
        if line.startswith("COPY public.verses"):
            inside = True
            continue
        if not inside:
            continue
        if line.startswith("\\."):
            break
        c = line.rstrip("\r\n").split("\t")
        if len(c) < 5:
            continue
        v = std_fa(c[3]) + " / " + std_fa(c[4])
        toks = sentence_tokens(v.replace("/", " "))
        unknown = sum(1 for t in toks if t not in known)
        if unknown:
            continue
        for size in (1, 2):
            for i in range(len(toks) - size + 1):
                for rid in fa_index.get(tuple(toks[i:i + size]), ()):
                    if rid not in verses or len(verses[rid]) < 1:
                        verses[rid].append(v)
    memo = {}
    st = collections.Counter()
    byid = {r["id"]: r for r in rs}
    for rid, vs in verses.items():
        r = byid.get(rid)
        if r:
            for v in vs:
                r["examples_per_fa"].append(v)
                a, b = v.split(" / ")
                r["examples_per_la"].append(sentence_la(a, conv, memo)[0] + " / " + sentence_la(b, conv, memo)[0])
                st["стих Шахнаме"] += 1
    report["examples"] = st


# ── Шаг 6. Дубликаты по english ─────────────────────────────────────────────
def merge_into(a, b):
    """Строка b входит в a: основное слово b становится синонимом, остальное дописывается без повторов."""
    if b["persian_fa"]:
        if not a["persian_fa"]:
            a["persian_fa"], a["persian_la"] = b["persian_fa"], b["persian_la"]
        else:
            add_syn(a, b["persian_la"] or "", b["persian_fa"])
    elif b["persian_la"] and not a["persian_la"]:
        a["persian_la"] = b["persian_la"]
    for g in ("synonyms_per", "synonyms_non_persian"):
        for x, y in zip(b[g + "_la"], b[g + "_fa"]):
            add_syn(a, x, y, g)
    for c in ("russian", "german"):
        if not a[c]:
            a[c] = b[c]
        elif b[c] and b[c] != a[c]:
            col = "synonyms_ru" if c == "russian" else "synonyms_de"
            if b[c] not in a[col]:
                a[col].append(b[c])
    for c in ("synonyms_en", "synonyms_ru", "synonyms_de"):
        for x in b[c]:
            if x not in a[c]:
                a[c].append(x)
    for i, fa in enumerate(b["examples_per_fa"]):
        if fa not in a["examples_per_fa"]:
            while len(a["examples_en"]) < len(a["examples_per_fa"]):
                a["examples_en"].append("")
            a["examples_per_fa"].append(fa)
            a["examples_per_la"].append(b["examples_per_la"][i] if i < len(b["examples_per_la"]) else "")
            a["examples_en"].append(b["examples_en"][i] if i < len(b["examples_en"]) else "")


def step_dupes(rs, freq):
    groups = collections.defaultdict(list)
    for r in rs:
        if r["english"]:
            groups[r["english"].strip().lower()].append(r)
    merged, drop = [], set()
    for en, g in groups.items():
        if len(g) < 2:
            continue
        # Остаётся строка с самым употребительным словом: mother → مادر, а не ام
        g.sort(key=lambda r: (not r["persian_fa"], -word_rank(r["persian_fa"], freq), r["id"]))
        keep = g[0]
        for b in g[1:]:
            merge_into(keep, b)
            drop.add(b["id"])
            merged.append((b["id"], keep["id"], en))
    with open(os.path.join(OUT, "merged.tsv"), "w", encoding="utf-8") as f:
        for m in merged:
            f.write("\t".join(map(str, m)) + "\n")
    report["dupes"] = {"групп": len({m[1] for m in merged}), "строк удалено": len(drop)}
    return [r for r in rs if r["id"] not in drop]


# ── Шаг 7. Арабизмы ─────────────────────────────────────────────────────────
def load_loans():
    loans = {}
    for l in open(os.path.join(HERE, "arabic_loanwords.tsv"), encoding="utf-8"):
        a, b, _ = l.rstrip("\n").split("\t")
        loans[nf(a)] = [x for x in b.split("|") if x]
    return loans


def step_arabisms(rs, conv, freq):
    loans = load_loans()
    read = {}
    for l in open(os.path.join(HERE, "reps_read.tsv"), encoding="utf-8"):
        a, b = l.rstrip("\n").split("\t")
        read[nf(a)] = b                      # без пробелов: بیگناه и بی گناه одно слово
    rep_la = lambda w: read[nf(w)] if nf(w) in read else conv.to_la(w)["text"]
    st = collections.Counter()
    for r in rs:
        # Сначала синонимы: арабизм уходит в non_persian
        keep_la, keep_fa = [], []
        for x, y in zip(r["synonyms_per_la"], r["synonyms_per_fa"]):
            if nf(y) in loans and nf(y) != nf(r["persian_fa"]):
                if nf(y) not in [nf(z) for z in r["synonyms_non_persian_fa"]]:
                    r["synonyms_non_persian_la"].append(x); r["synonyms_non_persian_fa"].append(y)
                st["синоним перемещён"] += 1
            else:
                keep_la.append(x); keep_fa.append(y)
        if len(r["synonyms_per_la"]) == len(r["synonyms_per_fa"]):
            r["synonyms_per_la"], r["synonyms_per_fa"] = keep_la, keep_fa
        n = nf(r["persian_fa"])
        if n not in loans:
            continue
        reps = [w for w in loans[n] if nf(w) not in loans and read.get(nf(w)) != "-"]
        if not reps:
            st["основное слово: нет замены, оставлено"] += 1
            continue
        # Новое основное: самое употребительное среди замен из списка и иранских синонимов строки
        syn_keys = [nf(y) for y in r["synonyms_per_fa"]]
        pool = reps + r["synonyms_per_fa"]
        chosen = max(pool, key=lambda w: word_rank(w, freq))     # max берёт первое при равенстве: порядок списка автора
        if nf(chosen) in syn_keys:
            j = syn_keys.index(nf(chosen))
            la_syn = r["synonyms_per_la"].pop(j); r["synonyms_per_fa"].pop(j)
            la_new = read.get(nf(chosen)) or la_syn
        else:
            la_new = rep_la(chosen)
        old_la, old_fa = r["persian_la"], r["persian_fa"]
        r["persian_la"], r["persian_fa"] = la_new, chosen
        if nf(old_fa) not in [nf(z) for z in r["synonyms_non_persian_fa"]]:
            r["synonyms_non_persian_la"].append(old_la or ""); r["synonyms_non_persian_fa"].append(old_fa)
        for w in reps:
            if nf(w) != nf(chosen):
                add_syn(r, rep_la(w), w)
        st["основное слово заменено"] += 1
    report["arabisms"] = st


# ── Шаг 2. Таджикский: последним, по окончательной латинице ─────────────────
def step_tajik(rs):
    st = collections.Counter()
    for r in rs:
        r["persian_tg"] = to_tajik(r["persian_la"], r["persian_fa"]) if r["persian_la"] else None
        for g, t in (("synonyms_per", "synonyms_per_tg"), ("synonyms_non_persian", "synonyms_non_persian_tg")):
            la, fa = r[g + "_la"], r[g + "_fa"]
            r[t] = [to_tajik(x, fa[i] if len(fa) == len(la) else None) for i, x in enumerate(la) if x] if la else []
        fas = r["examples_per_fa"]
        r["examples_per_tg"] = [sentence_tg(x, fas[i] if i < len(fas) else "") for i, x in enumerate(r["examples_per_la"])]
        st["persian_tg"] += bool(r["persian_tg"])
    report["tajik"] = st


def tidy(rs):
    """Синоним не повторяет основное значение и сам себя."""
    for r in rs:
        for main, col in (("english", "synonyms_en"), ("russian", "synonyms_ru"), ("german", "synonyms_de")):
            seen = {(r[main] or "").strip().lower()}
            out = []
            for x in r[col]:
                k = x.strip().lower()
                if k and k not in seen:
                    seen.add(k); out.append(x)
            r[col] = out


def save(rs):
    path = os.path.join(OUT, "enriched.db")
    if os.path.exists(path):
        os.remove(path)
    db = sqlite3.connect(path)
    cols = ["id", "persian_fa", "persian_la", "persian_tg"] + [c for c in ARR] + ["synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg",
            "english", "russian", "german", "synonyms_de", "created_at", "is_checked", "is_wrong", "new_row"]
    db.execute("create table words (" + ", ".join(c + " TEXT" if c != "id" else "id INTEGER PRIMARY KEY" for c in cols) + ")")
    arr = set(ARR) | {"synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "synonyms_de"}
    def cell(r, c):
        v = r.get(c)
        if c in arr:
            return json.dumps(v, ensure_ascii=False) if v else None
        return v if v not in ("", []) else None
    db.executemany(f"insert into words ({','.join(cols)}) values ({','.join('?' * len(cols))})", [[cell(r, c) for c in cols] for r in rs])
    db.commit()
    return path


def main():
    rs = load()
    conv = Converter(base_pairs([{k: (json.dumps(v) if isinstance(v, list) else v) for k, v in r.items()} for r in rs], OLD))
    report["строк в начале"] = len(rs)
    step_exc(rs, conv)
    step_ru(rs)
    step_examples(rs, conv)
    freq = corpus_freq()
    rs = step_dupes(rs, freq)
    step_arabisms(rs, conv, freq)
    tidy(rs)
    step_tajik(rs)
    report["строк в конце"] = len(rs)
    path = save(rs)
    json.dump(report, open(os.path.join(OUT, "report.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(json.dumps(report, ensure_ascii=False, indent=1))
    print(path, round(os.path.getsize(path) / 1e6, 1), "МБ")


if __name__ == "__main__":
    main()
