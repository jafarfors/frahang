#!/usr/bin/env python3
"""Слова на لا и لاً: проверка и конвертация. Запуск: python3 tests/test_tanvin.py"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
import convert, spell

passed = 0
def ok(cond, name):
    global passed
    if not cond:
        print("ОШИБКА:", name); raise SystemExit(1)
    passed += 1
    print("  ok", name)

T = "ً"
def issues(la, fa, la_col="persian_la", fa_col="persian_fa"):
    arr = la_col != "persian_la"
    row = {la_col: [la] if arr else la, fa_col: [fa] if arr else fa}
    f = spell.check_row(row)
    return f.get(la_col, []), f.get(fa_col, [])

la, fa = issues("qablan âgâhânidan", "قبلا آگاهانیدن", "synonyms_non_persian_la", "synonyms_non_persian_fa")
ok(not [i for i in la + fa if i["level"] == "warn" and "согласные" in i["msg"]], "согласные больше не считаются ошибкой")
h = [i for i in fa if i["level"] == "hint"]
ok(len(h) == 1 and h[0]["fix"] == "قبلا" + T + " آگاهانیدن" and "also" not in h[0], "предлагает لاً, латиница уже верна")
la, fa = issues("kâmélan", "کاملا")
ok(fa[0]["level"] == "hint" and fa[0]["fix"] == "کاملا" + T, "отдельное слово")
ok(spell.counts(spell.check_row({"persian_la": "bâgélan", "persian_fa": "باگلا"})) == (0, 0), "подсказка не считается ни ошибкой, ни предупреждением")
la, fa = issues("bâlâ", "بالا")
ok(fa[0]["level"] == "hint" and fa[0]["fix"] == "بالا" + T and fa[0]["also"] == "bâlan", "bâlâ: можно исправить или оставить, тогда слово иранское")
ok(spell.counts(spell.check_row({"persian_la": "bâlâ", "persian_fa": "بالا"})) == (0, 0), "оставленное bâlâ не ошибка")
la, fa = issues("bâgélan", "باگلا" + T)
ok(not la and not fa, "لاً и -an: всё верно")
la, fa = issues("mjmlâ", "مجملا" + T)
ok(la[0]["level"] == "warn" and la[0]["fix"] == "mjmlan", "لاً без -an: предупреждение с исправлением")
la, fa = issues("", "قبلا")
ok(fa[0]["level"] == "hint" and fa[0]["fix"] == "قبلا" + T, "латиницы ещё нет: подсказка про арабицу")
la, fa = issues("lâ", "لا")
ok(not fa, "само слово لا не трогаем")
ok(spell.tanvin_notes("a b", "قبلا") == [], "разное число слов: молчим")
la, fa = issues("kétâb", "دفتر")
ok(any("согласные" in i["msg"] for i in la), "настоящее расхождение по-прежнему видно")
la, fa = issues("nésbatan", "نسبتا")
ok(fa and fa[0]["level"] == "hint" and fa[0]["fix"] == "نسبتا" + T, "другие слова на -an: тоже подсказка")
ok(spell.counts(spell.check_row({"persian_la": "nésbatan", "persian_fa": "نسبتا"})) == (0, 0), "и она не считается ошибкой")
la, fa = issues("ba‘dan âmad", "بعدا آمد")
ok(fa and fa[0]["fix"] == "بعدا" + T + " آمد", "внутри фразы")
la, fa = issues("asâsâ", "اساسا" + T)
ok(la[0]["level"] == "warn" and la[0]["fix"] == "asâsan", "اً без -an: предупреждение с исправлением")
la, fa = issues("dânâ", "دانا")
ok(not fa, "иранское слово на â без подсказки")
ok(convert.tanvin_la("نسبتا" + T, "nésbatâ") == "nésbatan", "конвертация: اً даёт -an")
ok(convert.tanvin_la("قبلا" + T, "qablâ") == "qablan", "конвертация: لاً даёт -an")
ok(convert.tanvin_la("بالا", "bâlâ") == "bâlâ", "конвертация: لا не меняет")
ok(convert.tanvin_la("قبلا" + T + " آمد", "qablâ âmad") == "qablan âmad", "конвертация внутри фразы")
print(f"\nПройдено проверок: {passed}")
