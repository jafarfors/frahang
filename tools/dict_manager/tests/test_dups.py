#!/usr/bin/env python3
"""Фильтр «Повторы» на копии словаря. Запуск: python3 tests/test_dups.py"""
import os, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
os.environ["FRAHANG_DATA"] = tempfile.mkdtemp(prefix="frahang-dups")
from store import Store  # noqa: E402

passed = 0
def ok(cond, name):
    global passed
    if not cond:
        print("ОШИБКА:", name); sys.exit(1)
    passed += 1; print("  ok", name)

st = Store()
ins = lambda row: st.db.execute(f"insert into words (id, {', '.join(row)}, search_main, search_syn) values (?, {', '.join('?' * len(row))}, '', '')",
                                [-(900000 + len(st.db.execute('select id from words where id < -899999').fetchall()))] + list(row.values()))
st.db.execute("delete from words")
ins({"persian_la": "kétâb", "persian_fa": "کتاب", "english": "book"})
ins({"persian_la": "nâmá", "persian_fa": "نامه", "english": "Book", "synonyms_per_fa": '["کتاب"]', "synonyms_per_la": '["kétâb"]'})
ins({"persian_la": "dúst", "persian_fa": "دوست", "english": "friend"})
ins({"persian_la": "yâr", "persian_fa": "یار", "english": "companion", "synonyms_per_fa": '["دوست"]'})
ins({"persian_la": "xâná", "persian_fa": "خانه", "english": "house"})
ins({"persian_la": "xâná", "persian_fa": "خانه", "english": "home"})
st.db.commit()

def ids(kind):
    r = st.query({"filter": {"dups": kind}, "limit": 100})
    return [x["persian_la"] for x in r["rows"]], r["total"]

la, n = ids("english")
ok(n == 2 and set(la) == {"kétâb", "nâmá"}, "тот же english (без учёта регистра)")
la, n = ids("persian")
ok(n == 6, "persian: основное слово в другой строке основным или синонимом")
ok(la.index("kétâb") + 1 == la.index("nâmá") or la.index("nâmá") + 1 == la.index("kétâb"), "строки одной группы рядом")
la, n = ids("main")
ok(n == 2 and la == ["xâná", "xâná"], "то же основное слово")
la, n = ids("any")
ok(n == 6, "любые повторы")
st.db.execute("update words set english = 'tome' where persian_la = 'nâmá'"); st.db.commit()
ok(ids("english")[1] == 0, "после правки пересчитано")
print(f"\nПройдено проверок: {passed}")
