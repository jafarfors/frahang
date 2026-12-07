#!/usr/bin/env python3
"""Вкладки «Обращения», «Заявки на роль», «Роли», «Журнал» на заменителе Supabase. Запуск: python3 tests/test_roles_flow.py"""
import json, os, shutil, sys, tempfile, threading, urllib.error, urllib.request, uuid

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [os.path.dirname(HERE), HERE]
TMP = tempfile.mkdtemp(prefix="frahang-roles")
os.environ["FRAHANG_DATA"] = TMP
import mock_supabase
mock, mock_srv = mock_supabase.start()
os.environ["FRAHANG_SUPABASE_URL"] = f"http://127.0.0.1:{mock_srv.server_address[1]}"
import remote, server
remote._keychain = lambda *a, **k: type("R", (), {"returncode": 1, "stdout": ""})()
httpd = server.serve(0)
PORT = httpd.server_address[1]
threading.Thread(target=httpd.serve_forever, daemon=True).start()


def api(path, body=None):
    req = urllib.request.Request(f"http://127.0.0.1:{PORT}/api/{path}", data=json.dumps(body or {}).encode(), method="POST",
                                 headers={"X-Frahang": "1"})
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


def user(name):
    uid = str(uuid.uuid4())
    mock.users[uid] = {"email": f"{name}@test", "username": name, "created_at": "2026-11-01T00:00:00+00:00"}
    return uid


u1, a1, sa = user("Ali"), user("Sara"), user("Dariush")
mock.roles[a1] = "admin"; mock.roles[sa] = "superadmin"
ids = sorted(mock.rows)
w1, w2, w3 = ids[10], ids[11], ids[12]
row2 = mock.rows[w2]

print("Без ключа")
ok("ключ" in api("inbox").get("error", ""), "без ключа понятная ошибка")
ok(api("key", {"key": mock_supabase.SERVICE, "remember": False})["ok"], "ключ введён")

rep = mock.add("contributions", {"user_id": u1, "author_role": "user", "kind": "report", "word_id": w1, "topic": "not_iranian",
                                  "comment": "арабизм", "fields": None, "before": None, "created_at": "2026-11-06T10:00:00+00:00"})
edit = mock.add("contributions", {"user_id": a1, "author_role": "superadmin", "kind": "edit", "word_id": w2, "topic": None, "comment": "шире",
                                   "fields": {"russian": (row2["russian"] or "") + ", приятель"}, "before": {"russian": row2["russian"]},
                                   "created_at": "2026-11-06T10:01:00+00:00"})
new = mock.add("contributions", {"user_id": sa, "author_role": "superadmin", "kind": "new", "word_id": None, "topic": None, "comment": None,
                                  "fields": {"persian_la": "bâğčá", "persian_fa": "باغچه", "russian": "садик"}, "before": None,
                                  "created_at": "2026-11-06T10:02:00+00:00"})
dele = mock.add("contributions", {"user_id": sa, "author_role": "superadmin", "kind": "delete", "word_id": w3, "topic": None, "comment": "дубль",
                                   "fields": None, "before": {"persian_la": mock.rows[w3]["persian_la"]}, "created_at": "2026-11-06T10:03:00+00:00"})

print("Обращения")
inbox = api("inbox")["items"]
ok(len(inbox) == 4, "очередь видна")
ok(inbox[0]["username"] == "Ali" and inbox[0]["row"]["id"] == w1, "имя автора и слово рядом")
ok(inbox[1]["stale"] == [], "строка не менялась после отправки")
before_pending = api("meta")["pending"]
r = api("inbox_decide", {"id": edit["id"], "decision": "approved"})
ok(api("row", {"id": w2})["row"]["russian"].endswith("приятель"), "подтверждённая правка в словаре программы")
ok(r["pending"] == before_pending + 1, "и ждёт загрузки «На сервер»")
ok(not any(c["id"] == edit["id"] for c in mock.tables["contributions"]), "обращение ушло из очереди")
ok(any(n["user_id"] == a1 for n in mock.tables["notifications"]), "автору ушло уведомление")
r = api("inbox_decide", {"id": new["id"], "decision": "fixed", "fields": {"persian_la": "bâğčá", "persian_fa": "باغچه", "russian": "садик", "english": "little garden"}})
nr = api("row", {"id": r["row_id"]})["row"]
ok(nr["english"] == "little garden" and nr["id"] < 0, "исправить и подтвердить: новая строка с правкой автора")
ok(nr["persian_tg"], "таджикский для новой строки появился сам")
r = api("inbox_decide", {"id": rep["id"], "decision": "rejected", "note": "это иранское слово"})
ok(any("reject" in l["summary"] for l in mock.tables["action_log"]), "отказ записан в журнал")
api("inbox_decide", {"id": dele["id"], "decision": "approved"})
ok(api("row", {"id": w3})["row"] is None, "удаление подтверждено")
ok(api("inbox")["items"] == [], "очередь пуста")
ok("уже нет" in api("inbox_decide", {"id": edit["id"], "decision": "approved"})["error"], "повторное решение: понятная ошибка")

print("Сбой сервера при решении не оставляет правку")
edit2 = mock.add("contributions", {"user_id": a1, "author_role": "superadmin", "kind": "edit", "word_id": w1, "topic": None, "comment": None,
                                    "fields": {"english": "zzz"}, "before": {"english": mock.rows[w1]["english"]}, "created_at": "2026-11-06T11:00:00+00:00"})
old_en = api("row", {"id": w1})["row"]["english"]
real = mock.rpc
mock.rpc = lambda name, b: (_ for _ in ()).throw(mock_supabase.RpcError("not_found")) if name == "owner_decide_contribution" else real(name, b)
ok("error" in api("inbox_decide", {"id": edit2["id"], "decision": "approved"}), "ошибка показана")
ok(api("row", {"id": w1})["row"]["english"] == old_en, "правка отменена")
mock.rpc = real

print("Заявки на роль")
req = mock.add("role_requests", {"user_id": u1, "wanted_role": "superadmin", "full_name": "Али Валиев", "profession": "учитель",
                                  "persian_level": "native", "motivation": "x" * 40, "contact": "@ali", "created_at": "2026-11-06T12:00:00+00:00"})
items = api("requests")["items"]
ok(items[0]["contact"] == "@ali" and items[0]["username"] == "Ali", "заявка с контактом видна владельцу")
api("request_decide", {"id": req["id"], "approve": True})
ok(mock.roles[u1] == "superadmin" and not mock.tables["role_requests"], "одобрено: роль есть, заявка с контактом удалена")

print("Роли")
users = api("users", {"q": ""})["items"]
ok(users[0]["role"] != "user", "сначала пользователи с ролями")
ok(api("set_role", {"user_id": u1, "role": "superadmin"})["ok"] and mock.roles[u1] == "superadmin", "владелец назначает суперадмина")
ok("error" in api("set_role", {"user_id": u1, "role": "admin"}), "роли admin больше нет")
mock.roles.update({user(f"s{i}"): "superadmin" for i in range(1)})
mock.seats = 2             # предел проверяем на малом числе мест, на сервере их 1000
extra = user("extra")
ok("мест" in api("set_role", {"user_id": extra, "role": "superadmin"})["error"], "места кончились")
api("set_role", {"user_id": u1, "role": "user"})
ok(u1 not in mock.roles, "роль снята")
ok("error" in api("set_role", {"user_id": u1, "role": "owner"}), "чужая роль не принимается")

print("Журнал")
log = api("log")["items"]
ok(len(log) >= 6 and log[0]["action"] == "set_role", "журнал: свежее сверху")
ok(any(l["subject_name"] == "Sara" for l in log), "имена в журнале")

print("Обзор базы")
ov = api("overview", {"force": True})
ok(ov["local"]["rows"] > 39000 and ov["local"]["phrases"] > 10000, "строки и фразы посчитаны")
ok(ov["server"]["db_bytes"] == 143 * 1024 ** 2 and ov["server"]["limits"]["db_bytes"] == 500 * 1024 ** 2, "сервер и лимиты")
ok(len(ov["local"]["radar"]["groups"]) == 8 and all(p["ids"] for p in ov["local"]["radar"]["points"]), "точки радара ведут к строкам")
ok(not any(k["column"] == "examples_per_fa" and k["msg"].startswith("лишние") for k in ov["local"]["kinds"]), "«/» в стихах не ошибка")
ok(any("Копии" in x["title"] for x in ov["suggestions"]), "предложение про резервные копии")
cols = {c["column"]: c for c in ov["local"]["columns"]}
ok(len(cols) == 20 and cols["persian_la"]["values"] == cols["persian_la"]["rows"], "доли: все 20 столбцов")
ok(cols["synonyms_per_la"]["values"] > cols["synonyms_per_la"]["rows"], "у синонимов считается каждое значение")
ok(sum(ov["local"]["row_fill"].values()) == ov["local"]["rows"], "полнота строк: сумма сходится")
ok(sum(ov["local"]["synonym_count"].values()) == ov["local"]["rows"], "число синонимов: сумма сходится")
ok(sum(ov["local"]["word_count"].values()) == cols["persian_la"]["rows"], "слов в записи: сумма сходится")
before = ov["local"]["err"]
api("save", {"id": w1, "fields": {"german": "кириллица"}})
ov2 = api("overview")
ok(ov2["local"]["err"] == before + 1 and ov2["local"]["pending"] >= 1, "обзор сразу видит новую ошибку")
api("undo")

print("Без ключа записи")
remote._session_key = mock_supabase.jwt("anon")
ok(api("inbox")["items"] == [], "anon-ключ ничего не видит")
remote._session_key = None

shutil.rmtree(TMP, ignore_errors=True)
print(f"\nПройдено проверок: {passed}")
