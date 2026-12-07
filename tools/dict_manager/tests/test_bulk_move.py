#!/usr/bin/env python3
"""Перенос слова в synonyms_non_persian по всему словарю. Запуск: python3 tests/test_bulk_move.py"""
import json, os, shutil, sys, tempfile, threading, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
TMP = tempfile.mkdtemp(prefix="frahang-move")
os.environ["FRAHANG_DATA"] = TMP
import mock_supabase
mock, mock_srv = mock_supabase.start()
os.environ["FRAHANG_SUPABASE_URL"] = f"http://127.0.0.1:{mock_srv.server_address[1]}"
import convert  # noqa: F401
import bulk_move, remote, server
remote._keychain = lambda *a, **k: type("R", (), {"returncode": 1, "stdout": ""})()
httpd = server.serve(0)
PORT = httpd.server_address[1]
threading.Thread(target=httpd.serve_forever, daemon=True).start()


def api(path, body=None):
    req = urllib.request.Request(f"http://127.0.0.1:{PORT}/api/{path}", data=json.dumps(body or {}).encode(), method="POST", headers={"X-Frahang": "1"})
    try:
        with urllib.request.urlopen(req) as r:
            return json.load(r)
    except urllib.error.HTTPError as e:
        return json.load(e)


passed = 0
def ok(cond, name):
    global passed
    if not cond:
        print("ОШИБКА:", name); raise SystemExit(1)
    passed += 1
    print("  ok", name)


print("Распознавание")
ok(bulk_move.how("غیر", "ğayr jinsí", "غیر جنسی") == "word", "отдельное слово во фразе")
ok(bulk_move.how("غیر", "ğayrhamzamâní", "غیرهمزمانی") == "joined", "начало слитного слова")
ok(bulk_move.how("غیر", "x", "غیر‌قانونی") == "word", "через полупробел")
ok(bulk_move.how("غیر", "x", "دیگر") is None, "чужое слово")
ok(bulk_move.how("ğayr", "ğayr jinsí", "غیر جنسی") == "word", "латиницей")

print("Через программу")
# три строки: основное слово с иранским синонимом, без синонимов, слово в синонимах
mk = lambda f: api("commit", {"new": [f], "label": "тест"})["inserted"][0]
a = mk({"persian_la": "ğayr jinsí", "persian_fa": "غیر جنسی", "english": "asexual", "synonyms_per_la": ["bé jins", "ğayrjinsí"], "synonyms_per_fa": ["بی جنس", "غیرجنسی"]})
b = mk({"persian_la": "ğayrmumkén", "persian_fa": "غیرممکن", "english": "impossible"})
c = mk({"persian_la": "nâšodaní", "persian_fa": "ناشدنی", "english": "impossible", "synonyms_per_la": ["ğayr mumkén", "nâmumkén"], "synonyms_per_fa": ["غیر ممکن", "ناممکن"]})
found = api("nonpersian_find", {"word": "غیر"})["items"]
mine = [x for x in found if x["id"] in (a, b, c)]
ok(len(mine) == 4, "найдено: два основных слова и два синонима")
ok(next(x for x in mine if x["id"] == a and x["where"] == "main")["promote"]["la"] == "bé jins", "основным станет иранский синоним")
ok(next(x for x in mine if x["id"] == b)["promote"] is None, "у строки без синонимов замены нет")
ok("error" in api("nonpersian_find", {"word": "غ"}), "одной буквы мало")
before_total = len(found)
r = api("nonpersian_move", {"word": "غیر", "picks": [{"id": x["id"], "where": x["where"], "index": x["index"]} for x in mine]})
ok(r["rows"] == 3, "изменены три строки")
ra, rb, rc = (api("row", {"id": i})["row"] for i in (a, b, c))
ok(ra["persian_la"] == "bé jins" and ra["persian_fa"] == "بی جنس", "строка 1: основное слово иранское")
ok(ra["synonyms_per_la"] == [] and sorted(ra["synonyms_non_persian_la"]) == sorted(["ğayr jinsí", "ğayrjinsí"]), "строка 1: оба غیر в non_persian")
ok(len(ra["synonyms_non_persian_la"]) == len(ra["synonyms_non_persian_fa"]) == len(ra["synonyms_non_persian_tg"]), "пары не разъехались")
ok(rb["persian_la"] == "ğayrmumkén" and rb["synonyms_non_persian_la"] == ["ğayrmumkén"], "строка 2: основное осталось и отмечено")
ok(rc["persian_la"] == "nâšodaní" and rc["synonyms_per_la"] == ["nâmumkén"] and rc["synonyms_non_persian_la"] == ["ğayr mumkén"], "строка 3: синоним перенесён, иранский остался")
ok(not [x for x in api("nonpersian_find", {"word": "غیر"})["items"] if x["id"] in (a, c)], "повторный поиск их больше не находит")
api("undo")
ok(api("row", {"id": a})["row"]["persian_la"] == "ğayr jinsí", "одна отмена возвращает всё")
r = api("nonpersian_move", {"word": "غیر", "picks": [{"id": b, "where": "main", "index": None}], "drop_main": True})
ok(api("row", {"id": b})["row"]["persian_la"] is None, "по желанию основное слово уходит совсем")
api("undo")
ok(before_total > 400, f"в словаре найдено {before_total} мест с غیر")
shutil.rmtree(TMP, ignore_errors=True)
print(f"\nПройдено проверок: {passed}")
