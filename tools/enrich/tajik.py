#!/usr/bin/env python3
"""Латиница автора → таджикская кириллица. Правила алфавита: tools/transcription/RULES.md.

Почти всё однозначно. Неоднозначна только é: она даёт «и» (kétâb → китоб) или «е» (péš → пеш).
Решает арабица: если é стоит на месте ی, это таджикское е (پیش → пеш); перед ‘ и h тоже е (šé‘r → шеър, méhmân → меҳмон).
"""
import re

SIMPLE = {"a": "а", "â": "о", "á": "а", "b": "б", "d": "д", "f": "ф", "g": "г", "ğ": "ғ", "h": "ҳ", "i": "и", "í": "ӣ", "j": "ҷ",
          "k": "к", "l": "л", "m": "м", "n": "н", "p": "п", "q": "қ", "r": "р", "s": "с", "š": "ш", "t": "т", "u": "у", "ú": "ӯ",
          "v": "в", "x": "х", "z": "з", "ž": "ж", "č": "ч"}
VOWELS = "aâáeéiíuú"
YOT = {"a": "я", "á": "я", "â": "ё", "u": "ю", "e": "е", "é": "е"}
HARAKAT = re.compile("[ً-ْٰ‌‍]")
# Буквы арабицы для выравнивания: согласные обязательны, слабые могут молчать
FA_CONS = {"ب": "b", "پ": "p", "ت": "t", "ث": "s", "ج": "j", "چ": "č", "ح": "h", "خ": "x", "د": "d", "ذ": "z", "ر": "r", "ز": "z",
           "ژ": "ž", "س": "s", "ش": "š", "ص": "s", "ض": "z", "ط": "t", "ظ": "z", "ع": "‘", "غ": "ğ", "ف": "f", "ق": "q", "ک": "k",
           "ك": "k", "گ": "g", "ل": "l", "م": "m", "ن": "n"}


def e_on_yeh(la, fa):
    """Позиции é в la, которые стоят на месте ی в fa. None, если выровнять не удалось."""
    gap = f"[{VOWELS}]*?"       # нежадно: é должна достаться букве ی, а не промежутку
    out, groups = [], 0
    for ch in HARAKAT.sub("", fa or ""):
        if ch in FA_CONS:
            out.append(f"{FA_CONS[ch]}{{1,2}}")
        elif ch in "یيى":
            out.append(f"(?P<y{groups}>y{{1,2}}|[iíéâa]|áy|éy)?")
            groups += 1
        elif ch in "اآأإٱ":
            out.append(f"[{VOWELS}]?")
        elif ch == "و":
            out.append(f"(?:v{{1,2}}|[uúá]|áv)?")
        elif ch in "هہة":
            out.append("(?:h{1,2}|á|é|t)?")
        elif ch in "ءئؤ":
            out.append(f"(?:‘|y|[{VOWELS}])?")
        elif ch.isspace():
            continue
        else:
            return None
    m = re.fullmatch(gap + gap.join(out) + gap, la)
    if not m:
        return None
    hits = set()
    for n in range(groups):
        a, b = m.span(f"y{n}")
        for i in range(a, b):
            if a >= 0 and la[i] == "é":
                hits.add(i)
    return hits


def word(w, yeh, initial=True):
    """Одно слово. yeh: позиции é на месте ی или None."""
    out, n = [], len(w)
    for i, c in enumerate(w):
        prev, nxt = w[i - 1] if i else "", w[i + 1] if i + 1 < n else ""
        if c == "y":
            if prev == "â" and nxt == "é":
                continue                                  # после â: namâyéš → намоиш, jâyé → ҷои
            if nxt in YOT and nxt != "é" and nxt != "e":
                continue                                  # ya, yâ, yu дают одну букву, её пишет следующий шаг
            out.append("й")
        elif prev == "y" and c in YOT and c not in "ée":
            out.append(YOT[c])
        elif c == "‘":
            # Начальная ع не пишется, между гласными тоже: ‘éšq → ишқ, du‘â → дуо; иначе ъ: šé‘r → шеър, qat‘ → қатъ
            if i == 0 or (prev in VOWELS and nxt in VOWELS and nxt):
                continue
            out.append("ъ")
        elif c == "é" and prev == "í":
            out[-1] = "и"                                  # изафет после -í: мутасаддии
            out.append("и")
        elif c == "é":
            before_soft = nxt == "h" or (nxt == "‘" and (i + 2 >= n or w[i + 2] not in VOWELS))
            is_e = before_soft or (yeh is not None and i in yeh)
            if prev == "y" and w[i - 2:i] == "ây":
                out.append("и")
            elif i == 0:
                out.append("э" if is_e else "и")
            else:
                out.append("е" if is_e else "и")
        elif c == "e":
            out.append("э" if i == 0 else "е")
        elif c == "-":
            continue
        else:
            out.append(SIMPLE.get(c, c))
    return "".join(out)


def to_tajik(la, fa=None):
    """la и fa одного значения. Сочетания выравниваются целиком: в арабице пробелы часто стоят иначе."""
    if not la:
        return None
    text = la.strip()
    hits = e_on_yeh(re.sub(r"[\s-]+", "", text), fa) if fa else None
    if fa and HARAKAT.sub("", fa).startswith("ای") and text.startswith("é"):
        hits = (hits or set()) | {0}     # ایران → эрон: é стоит на ای, но выравнивание отдаёт её букве ا
    out, pos = [], 0
    for tok in re.split(r"(\s+)", text):
        if tok.isspace() or not tok:
            out.append(tok)
            continue
        clean = tok.replace("-", "")
        local = {i - pos for i in hits if pos <= i < pos + len(clean)} if hits else None
        out.append(word(clean, local))
        pos += len(clean)
    return "".join(out)


def sentence_tg(la, fa):
    """Предложение по словам: арабица рядом решает, где é даёт е, а где и."""
    punct = ".,!?;«»،؟؛"
    fa_toks = [t.strip(punct) for t in re.sub(r"(^| )(ن?می) ", r"\1\2", fa).split() if t.strip(punct)]
    la_toks = la.split()
    same = len(fa_toks) == len([t for t in la_toks if t.strip(punct)])
    out, n = [], 0
    for w in la_toks:
        core = w.strip(punct)
        if not core:
            out.append(w)
            continue
        f = fa_toks[n] if same else None
        n += 1
        if core == "/":
            out.append("/")
        elif core == "va":
            out.append(w.replace("va", "ва"))
        else:
            out.append(w.replace(core, to_tajik(core, f) or core))
    return " ".join(out)


if __name__ == "__main__":
    good = [("kétâb", "کتاب", "китоб"), ("dél", "دل", "дил"), ("péš", "پیش", "пеш"), ("zér", "زیر", "зер"), ("réxtan", "ریختن", "рехтан"),
            ("érân", "ایران", "эрон"), ("émrúz", "امروز", "имрӯз"), ("šé‘r", "شعر", "шеър"), ("méhmân", "مهمان", "меҳмон"), ("‘éšq", "عشق", "ишқ"),
            ("yák", "یک", "як"), ("čášm", "چشم", "чашм"), ("náv", "نو", "нав"), ("haftá", "هفته", "ҳафта"), ("kétâbí", "کتابی", "китобӣ"),
            ("dúst", "دوست", "дӯст"), ("âb-u havâ", "آب و هوا", "обу ҳаво"), ("tirá-vu târ", "تیره و تار", "тираву тор"),
            ("sahmé mumtâz", "سهم ممتاز", "саҳми мумтоз"), ("éjâzáé čâp", "اجازه چاپ", "иҷозаи чоп"), ("du‘â", "دعا", "дуо"), ("qat‘", "قطع", "қатъ"),
            ("ma‘ní", "معنی", "маънӣ"), ("médâram", "میدارم", "медорам"), ("bé", "بی", "бе"), ("ké", "که", "ки"), ("xayâl", "خیال", "хаёл"),
            ("seks", "سکس", "секс"), ("béhbud", "بهبود", "беҳбуд"), ("mé‘dá", "معده", "меъда"), ("pâyân", "پایان", "поён"), ("mutasaddíé bâr", "متصدی بار", "мутасаддии бор"),
            ("rávšan", "روشن", "равшан"), ("guzaštágân", "گذشتگان", "гузаштагон"), ("nék", "نیک", "нек"), ("namâyéš", "نمایش", "намоиш"), ("jâyé muqaddas", "جای مقدس", "ҷои муқаддас"), ("firéb", "فریب", "фиреб"), ("jâygâh", "جایگاه", "ҷойгоҳ"), ("éqtésâd", "اقتصاد", "иқтисод")]
    bad = 0
    for la, fa, want in good:
        got = to_tajik(la, fa)
        if got != want:
            bad += 1
            print("ОШИБКА", la, fa, got, "≠", want)
    print("проверено", len(good), "ошибок", bad)
