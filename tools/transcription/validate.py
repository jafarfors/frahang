#!/usr/bin/env python3
"""Проверяет транскрипцию по арабице: согласные должны совпасть с буквами слова.

Гласная может быть ошибочной и пройти проверку, а лишняя или пропавшая согласная — нет.
"""
import re

V = "aâáeéiíuú"
# Основа вокруг буквы: необязательные гласные между согласными вставляет сборка шаблона
CONS = {
    "ب": "b", "پ": "p", "ت": "t", "ث": "s", "ج": "j", "چ": "č", "ح": "h", "خ": "x", "د": "d",
    "ذ": "z", "ر": "r", "ز": "z", "ژ": "ž", "س": "s", "ش": "š", "ص": "s", "ض": "z", "ط": "t",
    "ظ": "z", "ع": "‘", "غ": "ğ", "ف": "f", "ق": "q", "ک": "k", "ك": "k", "گ": "g", "ل": "l",
    "م": "m", "ن": "n",
}
# Слабые буквы могут быть гласной, согласной или молчать
WEAK = {
    "ا": f"[{V}]?", "آ": "â", "أ": "[aâu‘]?", "إ": "[éi]?", "ٱ": "[aâ]?",
    "و": f"(?:v{{1,2}}|[uúá]|áv)?", "ی": "(?:y{1,2}|[iíéâa]|áy|éy)?", "ي": "(?:y{1,2}|[iíéâa]|áy)?",
    "ى": "[âa]?", "ه": "(?:h{1,2}|á|é)?", "ہ": "(?:h{1,2}|á|é)?", "ة": "[át]?",
    "ء": "(?:‘|y)?", "ئ": "(?:‘|y|[iíé])?", "ؤ": "(?:‘|[uú])?",
}
HARAKAT = re.compile("[ً-ْٰ‌‍]")


def pattern(fa: str) -> str:
    out, gap = [], f"[{V}]*"
    clean = HARAKAT.sub("", fa)
    for n, ch in enumerate(clean):
        if ch == "ا" and n == len(clean) - 1:
            out.append(f"(?:an|[{V}])?")  # конечный танвин: نسبتا → nésbatan
        elif ch in CONS:
            out.append(f"{CONS[ch]}{{1,2}}" if ch != "ع" else "‘")
        elif ch in WEAK:
            out.append(WEAK[ch])
        else:
            return ""  # неизвестный символ в арабице
    return gap + gap.join(out) + gap


def check(fa: str, la: str) -> bool:
    """True, если согласные la соответствуют арабскому написанию fa."""
    p = pattern(fa)
    return bool(p) and re.fullmatch(p, la.replace("-", "")) is not None


TANVIN = "\u064b"


def ends_tanvin(word: str) -> bool:
    """Слово на اً: قبلاً, نسبتاً (танвин ставят и после алифа, и перед ним)."""
    return word.endswith("ا" + TANVIN) or word.endswith(TANVIN + "ا")


def an_ending(la: str) -> str:
    """qablâ → qablan: конечная гласная меняется на -an."""
    return la if la.endswith("an") else re.sub(f"[{V}]$", "", la) + "an"


def tanvin_la(fa: str, la: str) -> str:
    """Латиница по арабице: слова на اً всегда читаются на -an."""
    fw, lw = fa.split(), la.split()
    if len(fw) != len(lw):
        return la
    return " ".join(an_ending(l) if ends_tanvin(f) else l for f, l in zip(fw, lw))


if __name__ == "__main__":
    good = [("کتاب", "kétâb"), ("هفته", "haftá"), ("دوست", "dúst"), ("نو", "náv"), ("مقدس", "muqaddas"),
            ("عشق", "‘éšq"), ("نژاد", "nážâd"), ("خواب", "xâb"), ("اسموکینگ", "smuking")]
    bad = [("قطع", "ghat‘"), ("ملفوظ", "malfvz")]
    for fa, la in good:
        assert check(fa, la), (fa, la)
    assert not check(*bad[0])
    print("ok")
