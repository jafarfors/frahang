#!/usr/bin/env python3
"""Объединение строк: расчёт и настоящий сервер программы. Запуск: python3 tests/test_merge.py"""
import json, os, shutil, sys, tempfile, threading, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
TMP = tempfile.mkdtemp(prefix="frahang-merge")
os.environ["FRAHANG_DATA"] = TMP
import mock_supabase
mock, mock_srv = mock_supabase.start()
os.environ["FRAHANG_SUPABASE_URL"] = f"http://127.0.0.1:{mock_srv.server_address[1]}"
import convert  # noqa: F401
import merge, remote, server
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


def row(i, la, fa, **kw):
    r = {"id": i, "persian_la": la, "persian_fa": fa, "persian_tg": kw.pop("tg", None)}
    for k, v in kw.items():
        r[k] = json.dumps(v, ensure_ascii=False) if isinstance(v, list) else v
    return r


print("Расчёт")
a = row(1, "pádar", "پدر", tg="падар", english="father", russian="отец", synonyms_per_la=["âqâjân"], synonyms_per_fa=["آقا جان"], synonyms_per_tg=["оқоҷон"], synonyms_ru=["батя"])
b = row(2, "pâpâ", "پاپا", tg="попо", english="daddy", russian="папа", synonyms_per_la=["âqâjân", "bâbâ"], synonyms_per_fa=["آقا جان", "بابا"], synonyms_per_tg=["оқоҷон", "бобо"], synonyms_ru=["батя", "тятя"])
m = merge.merge([b, a], 1)
f = m["fields"]
ok(f["synonyms_per_la"] == ["âqâjân", "pâpâ", "bâbâ"], "главное слово второй строки в синонимах, повтор не добавлен")
ok(f["synonyms_per_fa"] == ["آقا جان", "پاپا", "بابا"] and f["synonyms_per_tg"] == ["оқоҷон", "попо", "бобо"], "арабица и кириллица идут парами")
ok("persian_la" not in f and "english" not in f, "главное слово и перевод выбранной строки не меняются")
ok(f["synonyms_en"] == ["daddy"] and f["synonyms_ru"] == ["батя", "папа", "тятя"], "перевод второй строки уходит в синонимы перевода без повторов")
ok("âqâjân · آقا جان" in m["skipped"], "пропущенные повторы показаны")
m2 = merge.merge([b, a], 2)
ok(m2["fields"]["synonyms_per_la"][:2] == ["âqâjân", "bâbâ"] and "pádar" in m2["fields"]["synonyms_per_la"], "можно выбрать главным другое слово")

same = row(3, "pádar", "پدر", english="dad", synonyms_per_la=["vâlid"], synonyms_per_fa=["والد"])
m3 = merge.merge([a, same], 1)
ok("pádar" not in m3["fields"]["synonyms_per_la"] and m3["fields"]["synonyms_per_la"] == ["âqâjân", "vâlid"], "одинаковые слова: остаётся одно")
ok(any("то же слово" in n for n in m3["notes"]), "об этом сказано")
ok(not merge.same_word(("karam", "کرم"), ("kirm", "کرم")), "омографы с разной латиницей: разные слова")
ok(merge.same_word(("kétâb", None), ("kétâb", "کتاب")), "нет арабицы у одного: то же слово")
empty = row(4, None, None)
filled = row(5, "bâğ", "باغ", tg="боғ", english="garden", german="Garten")
m4 = merge.merge([empty, filled], 4)
ok(m4["fields"].get("english") == "garden" and m4["fields"].get("german") == "Garten", "пустой перевод заполняется")
non = row(6, "dúst", "دوست", synonyms_non_persian_la=["rafiq"], synonyms_non_persian_fa=["رفیق"])
other = row(7, "yâr", "یار", synonyms_per_la=["rafiq"], synonyms_per_fa=["رفیق"])
m5 = merge.merge([non, other], 6)
ok(m5["fields"]["synonyms_per_la"] == ["yâr"], "слово из неиранских не попадает ещё и в иранские")
half = row(8, "abc", None)
m6 = merge.merge([a, half], 1)
ok(m6["fields"]["synonyms_per_la"][-1] == "abc" and m6["warnings"], "слово без арабицы в конце, с предупреждением")

print("Через программу")
A, B = 592, 513452
before_a, before_b = api("row", {"id": A})["row"], api("row", {"id": B})["row"]
if not before_a or not before_b:
    ids = sorted(i for i in mock.rows if mock.rows[i]["persian_la"] and mock.rows[i]["persian_fa"])[:2]
    A, B = ids
    before_a, before_b = api("row", {"id": A})["row"], api("row", {"id": B})["row"]
card = api("merge_preview", {"ids": [B, A]})
ok(len(card["rows"]) == 2 and "changes" not in card, "до выбора только карточки строк")
pv = api("merge_preview", {"ids": [B, A], "main": A})
ok(pv["keep"] == A and pv["delete"] == [B] and pv["changes"], "предпросмотр: что останется и что удалится")
ok(api("row", {"id": B})["row"] is not None, "предпросмотр ничего не меняет")
pending = api("meta")["pending"]
r = api("merge", {"ids": [B, A], "main": A})
ok(r["row"]["id"] == A and r["row"]["persian_la"] == before_a["persian_la"], "главное слово выбранной строки на месте")
ok(before_b["persian_la"] in r["row"]["synonyms_per_la"], "второе слово в синонимах")
ok(len(r["row"]["synonyms_per_la"]) == len(r["row"]["synonyms_per_fa"]) == len(r["row"]["synonyms_per_tg"]), "пары не разъехались")
ok(api("row", {"id": B})["row"] is None, "вторая строка удалена")
kinds = {p["id"]: p["kind"] for p in api("pending")["items"]}
ok(kinds.get(A) == "update" and kinds.get(B) == "delete", "на сервер: правка и удаление")
api("undo")
ok(api("row", {"id": B})["row"]["persian_la"] == before_b["persian_la"] and api("row", {"id": A})["row"]["synonyms_per_la"] == before_a["synonyms_per_la"], "одна отмена возвращает обе строки")
ok(api("meta")["pending"] == pending, "после отмены загружать нечего")
ok("error" in api("merge", {"ids": [A], "main": A}), "одной строки мало")
ok("error" in api("merge", {"ids": [A, B], "main": max(A, B) + 987654}), "главное слово только из выбранных")
ok("error" in api("merge", {"ids": [A, 999999999], "main": A}), "несуществующая строка")
shutil.rmtree(TMP, ignore_errors=True)
print(f"\nПройдено проверок: {passed}")
