#!/usr/bin/env python3
"""Конвертация латиница ↔ арабица по словарям tools/transcription и строкам базы.

Каждый ответ говорит, откуда он взят (kind):
  exact    — такое написание уже есть в словарях
  close    — есть очень похожее написание, отличается только гласными (показываем какое)
  composed — собрано из известных слов и окончаний
  guess    — незнакомое слово, по правилам. Это догадка, проверяйте
"""
import collections, json, os, re, sys, unicodedata

sys.dont_write_bytecode = True     # без __pycache__ в tools/ и tools/transcription/
HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.dirname(HERE)
TR = os.path.join(TOOLS, "transcription")
sys.path[:0] = [TR, TOOLS]
from compose import compose, pair_tokens, split  # noqa: E402
from validate import check, tanvin_la  # noqa: E402

VOWELS = "aâáeéiíuú"
ZW = re.compile("[‌‍]")
HARAKAT = re.compile("[ً-ْٰ]")
# Источники по убыванию доверия
TRUST = {"phrase": 4, "lexicon": 3, "variant": 3, "base": 2, "base_old": 1}


def fold(la):
    """Латиница без различия гласных: jâygah и jâygâh дают один ключ."""
    t = unicodedata.normalize("NFD", la.lower())
    t = "".join(c for c in t if unicodedata.category(c) != "Mn")
    return re.sub(r"[\s‘'’-]+", "", t)


def clean_fa(fa):
    fa = HARAKAT.sub("", fa or "")
    for a, b in {"ي": "ی", "ى": "ی", "ك": "ک"}.items():
        fa = fa.replace(a, b)
    return re.sub(r"\s+", " ", ZW.sub(" ", fa)).strip()


def nosp(fa):
    return re.sub(r"\s+", "", fa)


# ── Правила для незнакомых слов ───────────────────────────────────────────────
LA2FA = {"b": "ب", "p": "پ", "t": "ت", "j": "ج", "č": "چ", "x": "خ", "d": "د", "r": "ر", "z": "ز", "ž": "ژ",
         "s": "س", "š": "ش", "‘": "ع", "ğ": "غ", "f": "ف", "q": "ق", "k": "ک", "g": "گ", "l": "ل", "m": "م",
         "n": "ن", "v": "و", "h": "ه", "y": "ی"}
FA2LA = {"ب": "b", "پ": "p", "ت": "t", "ث": "s", "ج": "j", "چ": "č", "ح": "h", "خ": "x", "د": "d", "ذ": "z",
         "ر": "r", "ز": "z", "ژ": "ž", "س": "s", "ش": "š", "ص": "s", "ض": "z", "ط": "t", "ظ": "z", "ع": "‘",
         "غ": "ğ", "ف": "f", "ق": "q", "ک": "k", "گ": "g", "ل": "l", "م": "m", "ن": "n", "آ": "â", "ء": "‘",
         "ئ": "‘", "ؤ": "‘", "أ": "a", "إ": "é"}


def la_word_by_rules(w):
    # Знаки не из алфавита читаем как их обычное значение, правописание о них предупредит отдельно
    w = re.sub("[’'ʼ`´]", "‘", w).replace("o", "u").replace("w", "v").replace("c", "k")
    out, n = [], len(w)
    i = 0
    while i < n:
        c, first, last = w[i], i == 0, i == n - 1
        if c in LA2FA:
            if not (i and w[i - 1] == c):    # удвоение пишется одной буквой
                out.append(LA2FA[c])
        elif c == "â":
            out.append("آ" if first else "ا")
        elif c == "á":
            out.append("ه" if last else ("ا" if first else ""))
        elif c in "ae":
            out.append("ا" if first or last else "")
        elif c == "é":
            out.append("ا" if first else ("ه" if last else ""))
        elif c in "ií":
            out.append(("ای" if first else "ی"))
        elif c == "u":
            out.append("ا" if first else ("و" if last else ""))
        elif c == "ú":
            out.append("او" if first else "و")
        i += 1
    return "".join(out)


def fa_word_by_rules(w):
    out, n = [], len(w)
    for i, c in enumerate(w):
        first, last = i == 0, i == n - 1
        if c in FA2LA:
            out.append(FA2LA[c])
        elif c == "ا":
            # Начальная ا — обычно краткая гласная, которую письмо не показывает
            out.append("a" if first else "â")
        elif c == "و":
            out.append("v" if first else ("ú" if not last else "u"))
        elif c == "ی":
            out.append("y" if first else ("í" if last else "i"))
        elif c == "ه":
            out.append("á" if last and n > 2 else "h")
        else:
            out.append(c)
    return "".join(out)


# Окончания и приставки: (латиница, арабица)
SUFFIXES = [("hâ", "ها"), ("ân", "ان"), ("âná", "انه"), ("ágí", "گی"), ("ágân", "گان"), ("í", "ی"), ("âní", "انی"),
            ("âí", "ایی"), ("am", "م"), ("at", "ت"), ("aš", "ش"), ("ad", "د"), ("and", "ند"), ("ím", "یم"),
            ("ánd", "اند"), ("dan", "دن"), ("tan", "تن"), ("tar", "تر"), ("tarin", "ترین"), ("âk", "اک"), ("gar", "گر"),
            ("âná", "انه"), ("á", "ه")]
PREFIXES = [("namé", "نمی"), ("mé", "می"), ("bé", "بی"), ("nâ", "نا"), ("na", "ن"), ("ba", "ب"), ("bar", "بر"),
            ("dar", "در"), ("ham", "هم"), ("pur", "پر"), ("xuš", "خوش"), ("kam", "کم"), ("bâz", "باز")]


class Converter:
    def __init__(self, base_pairs=(), old_ids=(), exclude=None):
        """base_pairs: (la, fa, source). exclude: пары, которые не брать (для честного замера точности)."""
        self.exclude = exclude or set()
        self.typos = {}
        p = os.path.join(TR, "arabic_typos.tsv")
        if os.path.exists(p):
            for line in open(p, encoding="utf-8"):
                f = line.rstrip("\n").split("\t")
                if len(f) >= 2 and f[0] and f[1]:
                    self.typos[clean_fa(f[0])] = clean_fa(f[1])
        self.la2fa = collections.defaultdict(collections.Counter)   # точная латиница → арабица
        self.fold2la = collections.defaultdict(collections.Counter)  # без гласных → латиница
        self.fa2la = collections.defaultdict(dict)                   # арабица → {латиница: доверие}
        self.fa2count = collections.defaultdict(collections.Counter)
        self.lex = {}                                                # слово: арабица → латиница (compose)
        self._load_tsv()
        for la, fa, src in base_pairs:
            self.add(la, fa, src)
        self.pair_tokens_lex = self.lex

    def _load_tsv(self):
        def rows(name):
            p = os.path.join(TR, name)
            if os.path.exists(p):
                for line in open(p, encoding="utf-8"):
                    if line.strip():
                        yield line.rstrip("\n").split("\t")
        for f in rows("lexicon.tsv"):
            if len(f) >= 2 and f[1] and (clean_fa(f[0]), f[1]) not in self.exclude:
                # Пометка «опечатка»: арабица с ошибкой, для обратного поиска не годится
                bad = len(f) > 3 and "опечатка" in f[3]
                if f[0] not in self.lex and not bad:
                    self.lex[clean_fa(f[0])] = f[1]
                if not bad:
                    weight = 3 if (len(f) < 3 or f[2] == "H") else 1
                    self.add(f[1], f[0], "lexicon", weight)
        for f in rows("phrases_done.tsv"):
            if len(f) >= 2:
                self.add(f[1], f[0], "phrase", 3)
        for f in rows("variants.tsv"):
            if len(f) >= 2:
                self.add(f[1], f[0], "variant", 1)

    def add(self, la, fa, src="base", weight=1):
        la, fa = (la or "").strip(), clean_fa(fa)
        if not la or not fa or (fa, la) in self.exclude:
            return
        fa = self.typos.get(fa, fa)
        self.la2fa[la][fa] += weight
        self.fold2la[fold(la)][la] += weight
        self.fa2count[fa][la] += weight
        cur = self.fa2la[fa].get(la, 0)
        self.fa2la[fa][la] = max(cur, TRUST.get(src, 1))

    # ── Латиница → арабица ────────────────────────────────────────────────────
    def _word_fa(self, w, depth=0):
        """Одно слово латиницей. Возвращает (арабица, kind) или None."""
        if w in self.la2fa:
            return self.la2fa[w].most_common(1)[0][0], "exact"
        # Изафет: kétâbé → kétâb, xânáé → xâná
        if depth < 2 and len(w) > 2:
            for tail in ("é",):
                if w.endswith(tail) and w[:-1] in self.la2fa:
                    return self.la2fa[w[:-1]].most_common(1)[0][0], "composed"
            for tail, fa_tail in SUFFIXES:
                stem = w[: -len(tail)]
                if w.endswith(tail) and len(stem) > 1 and stem in self.la2fa:
                    return self.la2fa[stem].most_common(1)[0][0] + fa_tail, "composed"
                # Основа на -á перед -گی: xânágí = xâná + گی без ه
                if w.endswith(tail) and tail.startswith("á") and stem + "á" in self.la2fa and tail != "á":
                    return self.la2fa[stem + "á"].most_common(1)[0][0][:-1] + fa_tail, "composed"
            for head, fa_head in PREFIXES:
                rest = w[len(head):]
                if w.startswith(head) and len(rest) > 1:
                    r = self._word_fa(rest, depth + 1) if rest in self.la2fa else None
                    if r:
                        return fa_head + r[0], "composed"
        return None

    def _split_compound(self, w):
        """Слитное слово из двух известных: xušmanzar, tarhrézí. Чем длиннее части, тем надёжнее."""
        best = None
        for cut in range(2, len(w) - 1):
            a, b = w[:cut], w[cut:]
            ra, rb = self.la2fa.get(a), self.la2fa.get(b)
            if ra and rb and len(a) >= 3 and len(b) >= 3:
                score = min(len(a), len(b)) * 10 + sum(ra.values()) + sum(rb.values())
                if not best or score > best[0]:
                    best = (score, ra.most_common(1)[0][0] + " " + rb.most_common(1)[0][0])
        return best[1] if best else None

    def _token_fa(self, t):
        """Одна часть, разделённая пробелом. Возвращает (арабица, kind, заметка)."""
        pair = re.fullmatch(r"(.+)-v?u", t)
        if pair:                                      # âb-u → آب و
            r = self._token_fa(pair.group(1))
            return r[0] + " و", r[1], r[2]
        t = t.replace("-", "")
        r = self._word_fa(t)
        if r:
            return r[0], r[1], None
        if fold(t) in self.fold2la:                   # jâygah → jâygâh
            alt = self.fold2la[fold(t)].most_common(1)[0][0]
            if self._consonants_same(t, alt):
                return self.la2fa[alt].most_common(1)[0][0], "close", alt
        c = self._split_compound(t)
        if c:
            return c, "composed", None
        return la_word_by_rules(t), "guess", None

    @staticmethod
    def _consonants_same(a, b):
        return re.sub(f"[{VOWELS}]", "", a) == re.sub(f"[{VOWELS}]", "", b)

    def to_fa(self, la):
        la = (la or "").strip()
        if not la:
            return self._answer("", "exact")
        if la in self.la2fa:
            opts = [f for f, _ in self.la2fa[la].most_common(5)]
            return self._answer(opts[0], "exact", alternatives=opts[1:])
        parts, kinds, notes = [], [], []
        for t in la.split():
            f, k, n = self._token_fa(t)
            parts.append(f); kinds.append(k)
            if n:
                notes.append(f"{t} → в словаре {n}")
        order = ["guess", "close", "composed", "exact"]
        kind = next(k for k in order if k in kinds)
        if len(parts) > 1 and kind == "exact":
            kind = "composed"                         # слова знакомы, но само сочетание собрано
        # Похожее слово часто оказывается другим словом (см. eval_convert.py): показываем и чтение по правилам
        alts = [la_word_by_rules(la.replace("-", ""))] if kind == "close" and len(parts) == 1 else []
        return self._answer(" ".join(parts), kind, alternatives=alts, notes=notes)

    # ── Арабица → латиница ────────────────────────────────────────────────────
    def _fa_lookup(self, fa):
        opts = self.fa2la.get(fa)
        if not opts:
            return []
        return sorted(opts, key=lambda la: (-opts[la], -self.fa2count[fa][la]))

    def _fa_word(self, w):
        """Слово арабицей без пробелов → (латиница, kind)."""
        if w in self.lex:
            return self.lex[w], "exact"
        opts = self._fa_lookup(w)
        if opts:
            return opts[0], "exact"
        for head, fa_head in sorted(PREFIXES, key=lambda x: -len(x[1])):
            rest = w[len(fa_head):]
            if w.startswith(fa_head) and len(rest) > 1 and rest in self.lex:
                return head + self.lex[rest], "composed"
        for tail, fa_tail in sorted(SUFFIXES, key=lambda x: -len(x[1])):
            stem = w[: -len(fa_tail)]
            if w.endswith(fa_tail) and len(stem) > 1:
                if stem in self.lex:
                    return self.lex[stem] + tail, "composed"
                if fa_tail in ("گی", "گان") and stem + "ه" in self.lex:   # خانگی → xânágí
                    return self.lex[stem + "ه"][:-1] + tail, "composed"
        # Слитное написание двух известных слов
        best = None
        for cut in range(2, len(w) - 1):
            a, b = w[:cut], w[cut:]
            if a in self.lex and b in self.lex and len(b) > 1:
                score = min(len(a), len(b))
                if not best or score > best[0]:
                    best = (score, self.lex[a] + self.lex[b])
        if best:
            return best[1], "composed"
        return fa_word_by_rules(w), "guess"

    def to_la(self, fa):
        written = fa or ""          # clean_fa убирает огласовки, а по танвину видно окончание -an
        fa = clean_fa(fa)
        if not fa:
            return self._answer("", "exact")
        notes = []
        if fa in self.typos:
            notes.append(f"похоже на опечатку, в списке правок: {self.typos[fa]}")
            fa = self.typos[fa]
        opts = self._fa_lookup(fa)
        if opts:
            return self._answer(tanvin_la(written, opts[0]), "exact", alternatives=opts[1:5], notes=notes)
        kinds, tokens = [], []
        words = re.sub(r"(^| )(ن?می) ", r"\1\2", fa)    # می روم → میروم, приставка пишется слитно: méravam
        for t in pair_tokens(split(words), self.lex):
            if t == "و":
                tokens.append("va"); kinds.append("exact")
                continue
            la, k = self._fa_word(t)
            tokens.append(la); kinds.append(k)
        order = ["guess", "composed", "exact"]
        kind = next(k for k in order if k in kinds)
        if len(tokens) > 1:
            kind = "guess" if kind == "guess" else "composed"
            text = compose(tokens)
        else:
            text = tokens[0]
        return self._answer(tanvin_la(written, text), kind, notes=notes)

    def _answer(self, text, kind, alternatives=(), notes=()):
        return {"text": text, "kind": kind, "alternatives": list(alternatives), "notes": list(notes)}

    def consonants_ok(self, fa, la):
        """Согласные сходятся? None, если проверять нечего."""
        fa, la = clean_fa(fa), (la or "").strip()
        if not fa or not la:
            return None
        pat_la = re.sub(r"\s+", "", la)
        return check(nosp(fa), pat_la)


SISTERS = [("persian_la", "persian_fa"), ("synonyms_per_la", "synonyms_per_fa"),
           ("synonyms_non_persian_la", "synonyms_non_persian_fa"), ("examples_per_la", "examples_per_fa")]


def base_pairs(rows, old_ids=()):
    """Пары латиница-арабица из строк базы. rows: словари со столбцами."""
    old = set(old_ids)
    for r in rows:
        src = "base_old" if r.get("id") in old else "base"
        if r.get("persian_la") and r.get("persian_fa"):
            yield r["persian_la"], r["persian_fa"], src
        for la_col, fa_col in SISTERS[1:]:
            a, b = r.get(la_col), r.get(fa_col)
            a = json.loads(a) if isinstance(a, str) and a else a
            b = json.loads(b) if isinstance(b, str) and b else b
            if a and b and len(a) == len(b):
                for x, y in zip(a, b):
                    yield x, y, src
