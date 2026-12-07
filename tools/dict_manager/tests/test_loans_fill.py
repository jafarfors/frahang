#!/usr/bin/env python3
"""Иранские замены из списка арабизмов. Запуск: python3 tests/test_loans_fill.py"""
import json, os, shutil, sys, tempfile, threading, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
TMP = tempfile.mkdtemp(prefix="frahang-loans")
os.environ["FRAHANG_DATA"] = TMP
import mock_supabase
mock, mock_srv = mock_supabase.start()
os.environ["FRAHANG_SUPABASE_URL"] = f"http://127.0.0.1:{mock_srv.server_address[1]}"
import convert  # noqa: F401
import remote, server, spell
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


import loans_fill
ok(spell.LOANS().get(spell._key("آتیه")) == ["آینده"], "в списке: آتیه = آینده")
ok(spell.LOANS().get(spell._key("قیمت")) == ["ارزش", "بها"], "в списке: قیمت = ارزش، بها")
ok([t[1] for t in loans_fill.arab_tokens("قیمت گذاشتن")] == ["قیمت"], "арабизм найден внутри фразы")
ok(not loans_fill.arab_tokens("آن چند"), "омограф آن не трогаем")
mk = lambda f: api("commit", {"new": [f], "label": "тест"})["inserted"][0]
empty = mk({"english": "future", "synonyms_non_persian_la": ["âtiyá"], "synonyms_non_persian_fa": ["آتیه"]})
phrase = mk({"persian_la": "qimat gozâštan", "persian_fa": "قیمت گذاشتن", "english": "to price"})
syn = mk({"persian_la": "arzéš", "persian_fa": "ارزش", "english": "value", "synonyms_per_la": ["qimaté bâlâ"], "synonyms_per_fa": ["قیمت بالا"]})

def find(i, scope="all"):
    off = 0
    while True:
        res = api("loans_suggest", {"offset": off, "limit": 500, "scope": scope})
        hit = next((x for x in res["items"] if x["id"] == i), None)
        if hit or off + 500 >= res["total"]:
            return hit, res
        off += 500

e, res = find(empty)
ok(e and e["empty_main"] and e["sources"][0]["where"] == "non" and e["sources"][0]["alts"][0]["fa"] == "آینده", "строка без основного слова: предложена آینده")
ok(res["counts"]["empty"] >= 1 and res["counts"]["main"] >= 1, "счётчики по видам")
p, _ = find(phrase, "main")
alts = p["sources"][0]["alts"]
ok(p["sources"][0]["where"] == "main" and [a["fa"] for a in alts] == ["ارزش گذاشتن", "بها گذاشتن"], "фраза: قیمت заменено, остальное на месте")
ok(alts[0]["la"].endswith(" gozâštan") and alts[0]["phrase"], "латиница: меняется только заменённое слово")
q, _ = find(syn, "per")
sa = q["sources"][0]["alts"][0]
ok(q["sources"][0]["where"] == "per" and sa["fa"] == "ارزش بالا" and sa["la"].endswith("é bâlâ"), "синоним: изафет сохранился")

api("loans_apply", {"items": [
    {"id": empty, "sources": [{"where": "non", "picks": [{"fa": "آینده", "la": "âyandá"}]}]},
    {"id": phrase, "sources": [{"where": "main", "fa": "قیمت گذاشتن", "picks": [{"fa": alts[0]["fa"], "la": alts[0]["la"]}, {"fa": alts[1]["fa"], "la": alts[1]["la"]}], "make_main": True}]},
    {"id": syn, "sources": [{"where": "per", "index": 0, "fa": "قیمت بالا", "picks": [{"fa": sa["fa"], "la": sa["la"]}], "move_out": True}]}]})
r1, r2, r3 = (api("row", {"id": i})["row"] for i in (empty, phrase, syn))
ok(r1["persian_fa"] == "آینده" and r1["persian_tg"], "пустое основное заполнено, кириллица появилась сама")
ok(r2["persian_fa"] == "ارزش گذاشتن" and r2["synonyms_per_fa"] == ["بها گذاشتن"] and r2["synonyms_non_persian_fa"] == ["قیمت گذاشتن"], "основное: замена стала основным, вторая в синонимах, арабская фраза в non_persian")
ok(len(r2["synonyms_per_tg"]) == 1 and len(r2["synonyms_non_persian_tg"]) == 1, "кириллица по парам")
ok(r3["synonyms_per_fa"] == ["ارزش بالا"] and r3["synonyms_non_persian_fa"] == ["قیمت بالا"], "синоним заменён, арабский убран в non_persian")
ok(not find(phrase, "main")[0], "после записи строка из списка уходит")
api("undo")
ok(api("row", {"id": phrase})["row"]["persian_fa"] == "قیمت گذاشتن" and api("row", {"id": empty})["row"]["persian_fa"] is None, "одна отмена возвращает всё")
api("loans_apply", {"items": [{"id": phrase, "sources": [{"where": "main", "fa": "قیمت گذاشتن", "picks": [{"fa": "ارزش گذاشتن", "la": "arzéš gozâštan"}], "make_main": False}]}]})
r = api("row", {"id": phrase})["row"]
ok(r["persian_fa"] == "قیمت گذاشتن" and r["synonyms_per_fa"] == ["ارزش گذاشتن"], "без «основным»: замена идёт в иранские синонимы")
ok(api("loans_apply", {"items": [{"id": phrase, "sources": [{"where": "main", "picks": []}]}]})["rows"] == 0, "ничего не отмечено: ничего не меняется")
shutil.rmtree(TMP, ignore_errors=True)
print(f"\nПройдено проверок: {passed}")
