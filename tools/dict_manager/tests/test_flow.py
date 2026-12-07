#!/usr/bin/env python3
"""Сценарии задания через настоящий сервер программы и заменитель Supabase. Запуск: python3 tests/test_flow.py"""
import json, os, shutil, sys, tempfile, threading, time, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
TMP = tempfile.mkdtemp(prefix="frahang-test")
os.environ["FRAHANG_DATA"] = TMP
import mock_supabase
mock, mock_srv = mock_supabase.start()
os.environ["FRAHANG_SUPABASE_URL"] = f"http://127.0.0.1:{mock_srv.server_address[1]}"
import remote, server
httpd = server.serve(0)
PORT = httpd.server_address[1]
threading.Thread(target=httpd.serve_forever, daemon=True).start()
# Связку ключей не трогаем: при проверке ключ только в памяти
remote._keychain = lambda *a, **k: type("R", (), {"returncode": 1, "stdout": ""})()


def api(path, body=None, headers=None):
    req = urllib.request.Request(f"http://127.0.0.1:{PORT}/api/{path}", data=json.dumps(body or {}).encode(), method="POST",
                                 headers={"X-Frahang": "1", **(headers or {})})
    with urllib.request.urlopen(req) as r:
        return json.load(r)


passed = 0
def ok(cond, name):
    global passed
    if not cond:
        print("ОШИБКА:", name); raise SystemExit(1)
    passed += 1
    print("  ok", name)


print("Таджикский и арабизмы")
r = api("save", {"id": 1, "fields": {"persian_la": "abâxtar"}})["row"]
ok(r["persian_tg"] == "абохтар", "таджикский сам появляется при правке")
tg = api("save", {"id": 1, "fields": {"persian_tg": "абохтари"}})["row"]["persian_tg"]
ok(tg == "абохтари", "ручная правка таджикского сохраняется")
ok(api("save", {"id": 1, "fields": {"english": "north"}})["row"]["persian_tg"] == "абохтари", "и не затирается другими правками")
ok(api("lint", {"row": {"persian_fa": "آثار", "persian_la": "âsâr"}})["issues"]["persian_fa"][0]["msg"].startswith("Арабизм"), "арабизм из списка: предупреждение")
ok(api("lint", {"row": {"persian_fa": "حثضان"}})["suspect"], "подозрение по буквам")
ok(not api("lint", {"row": {"persian_fa": "خانه"}})["suspect"], "خانه без подозрения")
ok(api("lint", {"row": {"persian_tg": "kitob"}})["issues"]["persian_tg"][0]["level"] == "error", "латиница в таджикском")
ok("persian_tg" not in api("lint", {"row": {"persian_tg": "китоб"}})["issues"], "кириллица в таджикском допустима")
api("undo"); api("undo"); api("undo")
r = api("commit", {"update": [{"id": 1, "append": {"persian_tg": "абохтари"}}], "label": "В строку 1: persian_tg"})
ok(api("row", {"id": 1})["row"]["persian_tg"] == "абохтари", "«Добавить» в persian_tg записывает таджикский")
api("undo")

print("Поиск")
ok(api("query", {"q": "ketab", "limit": 5})["rows"][0]["persian_la"].startswith("k"), "ketab без диакритики находит kétâb")
ok(api("query", {"q": "kétâb", "limit": 1})["total"] == api("query", {"q": "ketab", "limit": 1})["total"], "kétâb и ketab дают одно и то же")
ok(api("query", {"q": "کتاب", "mode": "word", "limit": 1})["total"] > 0, "арабица")
ok(api("query", {"q": "1, 2, 3", "mode": "id", "limit": 9})["total"] == 3, "по id")
ok(api("query", {"q": "shadmani", "limit": 9})["total"] > 0, "sh = š, как в приложении")
inside = api("query", {"q": "kardan", "mode": "inside", "limit": 3})
ok(inside["total"] > 100, "слово внутри фраз")
ok(api("query", {"filter": {"no_translation": True}, "limit": 1})["total"] > 0, "фильтр без перевода")
ok(api("query", {"filter": {"empty": ["persian_la"]}, "limit": 1})["total"] > 0, "фильтр null в столбце")
ok(api("query", {"conditions": [{"column": "english", "op": "equals", "value": "north"}], "limit": 2})["total"] >= 1, "расширенный поиск")

print("Сценарий jâygah")
p = api("parse", {"column": "persian_la", "text": "jâygah"})["entries"]
ok(len(p) == 1 and p[0]["main"]["fa"] == "جایگاه", "jâygah → جایگاه")
ok(any(s["persian_la"] == "jâygâh" or "jâygâh" in s["synonyms_per_la"] for s in api("same", {"la": "jâygâh"})["same"]), "jâygâh находится как существующее")
print("Сценарий одно значение на запись")
p = api("parse", {"column": "persian_la", "text": "šâdmâní, fuzuní, rávšanravân, gusastá"})["entries"]
ok([e["main"]["la"] for e in p] == ["šâdmâní", "fuzuní", "rávšanravân", "gusastá"], "каждое слово отдельная запись")
ok(p[0]["main"]["fa"] == "شادمانی" and p[3]["main"]["fa"] == "گسسته", "арабица подставлена")
ok(p[0]["same"], "šâdmâní уже есть как синоним: программа предупреждает")
print("Сценарий с / и переносом строки")
text = "darândan, darkardan, sipúzidan/sipúxtan/supúzidan/supúxtan, dargéréftan, darnavardidan/darnavaštan/\ndarnavéštan"
p = api("parse", {"column": "persian_la", "text": text})["entries"]
ok(len(p) == 5, "5 записей")
ok(p[2]["main"]["la"] == "sipúzidan" and [s["la"] for s in p[2]["synonyms"]] == ["sipúxtan", "supúzidan", "supúxtan"], "/ даёт синонимы")
ok([s["la"] for s in p[4]["synonyms"]] == ["darnavaštan", "darnavéštan"], "перенос строки не ломает запись")
print("Обратное направление")
p = api("parse", {"column": "persian_fa", "text": "جایگاه"})["entries"]
ok(p[0]["main"]["la"] == "jâygâh", "جایگاه → jâygâh")
print("Правописание")
lint = lambda **row: api("lint", {"row": row})["issues"]
i = lint(persian_la="a’zo")["persian_la"]
ok(any(x.get("fix") == "a‘zo" for x in i), "a’zo: кавычка исправляется")
ok(any("алфавит" in x["msg"] or "знаки" in x["msg"] for x in i), "a’zo: o не из алфавита")
ok(lint(english="дом")["english"][0]["level"] == "error", "кириллица в english")
ok(lint(persian_la="дом")["persian_la"][0]["level"] == "error", "кириллица в persian_la")
ok("russian" not in lint(russian="дом"), "кириллица в russian допустима")
ok("examples_ru" not in lint(examples_ru=["дом"]), "кириллица в examples_ru допустима")
ok(any("знак" in x["msg"] for x in lint(persian_la="kar, dom")["persian_la"]), "запятая в persian_la")
ok(lint(persian_la="kétâb", persian_fa="كتاب")["persian_fa"][0].get("fix") == "کتاب", "ك → ک")
ok(lint(persian_la="dúst", persian_fa="کتاب").get("persian_la"), "согласные не сходятся")
ok(not lint(persian_la="mazhab", persian_fa="مذهب"), "mazhab: zh подтверждено арабицей, предупреждения нет")

print("Правка, отмена, возврат")
r1 = api("row", {"id": 1})["row"]
ok(r1["persian_la"] == "abâxtar", "строка 1 до правки")
ok(api("save", {"id": 1, "fields": {"english": "north qqzz"}})["pending"] == 1, "правка попала в загрузку")
ok(api("query", {"q": "north qqzz", "limit": 1})["total"] == 1, "поиск видит правку сразу")
ok(api("undo")["pending"] == 0, "отмена убирает из загрузки")
ok(api("row", {"id": 1})["row"]["english"] == "north", "значение вернулось")
ok(api("redo")["pending"] == 1, "возврат")
api("undo")

print("Добавление и загрузка")
res = api("commit", {"new": [{"persian_la": "jâygah", "persian_fa": "جایگاه", "english": "place", "synonyms_per_la": ["maqâm"], "synonyms_per_fa": ["مقام"]}], "label": "тест"})
new_id = res["inserted"][0]
ok(new_id < 0, "новая строка пока с временным id")
ok(api("query", {"q": "جایگاه", "mode": "word", "limit": 9})["total"] >= 1, "новая строка находится")
api("commit", {"update": [{"id": 2, "append": {"synonyms_per_la": ["testsyn"], "synonyms_per_fa": ["تست"]}}], "label": "синоним"})
r2 = api("row", {"id": 2})["row"]
ok(r2["synonyms_per_la"][-1] == "testsyn" and r2["synonyms_per_fa"][-1] == "تست", "синоним дописан в обе сестры")
before = api("row", {"id": 2})["row"]["synonyms_per_la"]
api("commit", {"update": [{"id": 2, "append": {"synonyms_per_la": ["testsyn"], "synonyms_per_fa": ["تست"]}}], "label": "повтор"})
ok(api("row", {"id": 2})["row"]["synonyms_per_la"] == before, "повторный синоним не дублируется")
ok(api("row", {"id": 2})["row"]["synonyms_per_tg"][-1].startswith("тес"), "таджикский дописан сам")
api("save", {"id": 3, "fields": {"english": "fame"}})
api("delete", {"ids": [4]})
pend = api("pending")["items"]
ok(sorted(x["kind"] for x in pend) == ["delete", "insert", "update", "update"], "экран загрузки показывает 4 изменения")
upd2 = next(x for x in pend if x["id"] == 2)
ok({c["column"] for c in upd2["changes"] if not c["column"].endswith("_tg")} == {"synonyms_per_la", "synonyms_per_fa"}, "уходят только изменённые столбцы и таджикский")

print("Конфликт с сервером")
mock.rows[3]["english"] = "changed on server"
c = api("conflicts")["conflicts"]
ok(len(c) == 1 and c[0]["id"] == 3, "замечено изменение на сервере")
api("resolve", {"id": 3, "choice": "mine"})
ok(not api("conflicts")["conflicts"], "решено: оставить мою")

print("Ключ")
ok(not api("key", {"key": mock_supabase.jwt("anon")})["ok"], "anon-ключ отклонён")
ok(not api("key", {"key": "sb_publishable_aaaaaaaaaaaaaaaaaaaaaaaa"})["ok"], "публичный ключ отклонён")
ok(not api("key", {"key": "abc"})["ok"], "обрывок отклонён")
ok(api("key", {"key": mock_supabase.SERVICE, "remember": False})["state"] == "session", "секретный ключ принят")
meta = json.dumps(api("meta")) + json.dumps(api("pending"))
ok(mock_supabase.SERVICE not in meta, "ключ не возвращается в браузер")


def wait_upload():
    while True:
        s = api("upload_status")
        if s["finished"]:
            return s
        time.sleep(.05)


before_updated = mock.rows[2]["updated_at"]
api("upload", {"allow_deletes": False})
s = wait_upload()
ok(not s["failed"], "загрузка без ошибок")
ok(s["verified"]["different"] == [] and s["verified"]["checked"] == 3, "прочитано обратно, совпало")
ok(s["verified"]["updated_at_set"] == 3, "updated_at поставлен: телефоны докачают")
ok(mock.rows[2]["updated_at"] != before_updated, "триггер сработал")
ok(mock.rows[4] is not None, "удаление без галочки не отправлено")
added = [i for i, r in mock.rows.items() if r["persian_la"] == "jâygah"]
ok(len(added) == 1 and added[0] > 570157, "id выдан сервером")
ok(mock.rows[added[0]]["synonyms_per_fa"] == ["مقام"], "массив ушёл массивом")
patch2 = next(w for w in mock.writes if w[0] == "PATCH" and w[1] == 2)
ok({c for c in patch2[2] if not c.endswith("_tg")} == {"synonyms_per_la", "synonyms_per_fa"}, "PATCH только с изменёнными столбцами")
ok("updated_at" not in patch2[2], "updated_at не отправляем сами")
ok(api("row", {"id": added[0]})["row"]["persian_la"] == "jâygah", "локально строка с настоящим id")
ok(api("row", {"id": new_id})["row"] is None, "временного id больше нет")
ok([x["kind"] for x in api("pending")["items"]] == ["delete"], "остаётся только удаление")
api("upload", {"allow_deletes": True}); s = wait_upload()
ok(4 not in mock.rows and not api("pending")["items"], "удаление с галочкой выполнено")

print("Отмена после загрузки")
api("undo")
ok(api("row", {"id": 4})["row"] is None, "загруженное удаление больше не отменяется")
ok(not [x for x in api("pending")["items"] if x["id"] == 4], "строка 4 не расходится с сервером")
api("redo")

print("Ключ без прав")
api("key_forget")
remote._session_key = mock_supabase.jwt("service_role").replace("xxxxxxxxxx", "zzzzzzzzzz")   # сервер его не знает
api("save", {"id": 5, "fields": {"english": "no rights"}})
api("upload", {}); s = wait_upload()
ok(any(f["id"] == 5 for f in s["failed"]), "0 изменённых строк считается ошибкой")
ok(any(x["id"] == 5 for x in api("pending")["items"]), "незагруженное осталось в очереди")

print("Защита от других сайтов")
for headers, name in (({"X-Frahang": ""}, "без своего заголовка"), ({"Origin": "https://evil.example"}, "чужой Origin"), ({"Host": "evil.example"}, "чужой Host")):
    try:
        api("meta", {}, headers); ok(False, name)
    except urllib.error.HTTPError as e:
        ok(e.code == 403, name)

print("Резервные копии")
ok(os.listdir(os.path.join(TMP, "backups")), "копия сделана перед загрузкой")
shutil.rmtree(TMP, ignore_errors=True)
print(f"\nПройдено проверок: {passed}")
