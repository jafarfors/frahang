#!/usr/bin/env python3
"""Связь с Supabase. Чтение: публичный anon-ключ (SUPABASE_URL / SUPABASE_ANON_KEY в local.properties). Запись: секретный ключ автора.

Секретный ключ хранится только в Связке ключей macOS или в памяти на время работы; в файлы и в браузер не попадает.
updated_at ставит триггер на сервере: телефоны докачают изменения сами, отключать его здесь не нужно.
"""
import base64, json, os, re, subprocess, threading, urllib.error, urllib.parse, urllib.request

import convert  # noqa: F401  (добавляет tools/ в путь импорта)
from export_dictionary import anon_key
from store import ALL_FIELDS as FIELDS, ARRAYS, now

SERVICE, ACCOUNT = "Frahang словарь: ключ Supabase", "service_role"
PAGE = 1000
_session_key = None


def endpoint():
    url, anon = anon_key()
    return os.environ.get("FRAHANG_SUPABASE_URL") or url, anon


def ref_of(url):
    m = re.match(r"https://([a-z0-9]+)\.supabase\.co", url)
    return m.group(1) if m else None


def key_problem(key):
    """Почему ключ не подойдёт. None, если подойдёт."""
    if not re.fullmatch(r"[A-Za-z0-9._\-]{20,}", key or ""):
        return "Это не похоже на ключ: проверьте, что скопирован целиком."
    if key.startswith("sb_publishable_"):
        return "Это публичный ключ, им нельзя записывать. Нужен секретный (secret или service_role)."
    if key.startswith("sb_secret_"):
        return None
    try:
        payload = key.split(".")[1]
        data = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
    except Exception:
        return "Не удалось прочитать ключ: проверьте, что скопирован целиком."
    if data.get("role") != "service_role":
        return f"У этого ключа роль {data.get('role')!r}, им нельзя записывать. Нужен service_role."
    url, _ = endpoint()
    if ref_of(url) and data.get("ref") and data["ref"] != ref_of(url):
        return "Этот ключ от другого проекта Supabase."
    return None


def _keychain(*args, stdin=None):
    return subprocess.run(["/usr/bin/security", *args], input=stdin, capture_output=True, text=True)


def save_key(key, remember):
    global _session_key
    _session_key = key
    if remember:
        # Через stdin, а не в аргументах: так ключ не виден в списке процессов. Символы проверены в key_problem.
        cmd = f'add-generic-password -U -s "{SERVICE}" -a "{ACCOUNT}" -w "{key}"\n'
        r = _keychain("-i", stdin=cmd)
        if r.returncode != 0:
            return False
    return True


def forget_key():
    global _session_key
    _session_key = None
    _keychain("delete-generic-password", "-s", SERVICE, "-a", ACCOUNT)


def get_key():
    if os.environ.get("FRAHANG_TEST_KEY"):      # только для tests/: при заменителе Supabase Связку ключей не трогаем
        return os.environ["FRAHANG_TEST_KEY"]
    if _session_key:
        return _session_key
    r = _keychain("find-generic-password", "-s", SERVICE, "-a", ACCOUNT, "-w")
    return r.stdout.strip() if r.returncode == 0 and r.stdout.strip() else None


def key_state():
    if _session_key:
        return "session"
    return "keychain" if get_key() else "none"


def _headers(key, extra=None):
    h = {"apikey": key, "Content-Type": "application/json"}
    if not key.startswith("sb_"):
        h["Authorization"] = f"Bearer {key}"
    h.update(extra or {})
    return h


def _request(method, path, key, body=None, extra=None, timeout=60):
    url, _ = endpoint()
    data = None if body is None else json.dumps(body, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(f"{url}/rest/v1/{path}", data=data, method=method, headers=_headers(key, extra))
    with urllib.request.urlopen(req, timeout=timeout) as r:
        text = r.read().decode("utf-8")
    return json.loads(text) if text else None


def fetch_dates(progress=None):
    _, anon = endpoint()
    rows, last = [], 0
    while True:
        page = _request("GET", f"dictionary?select=id,created_at,is_checked,is_wrong&id=gt.{last}&order=id.asc&limit={PAGE}", anon)
        if not page:
            return rows
        rows += page
        last = page[-1]["id"]


def to_local(server_row):
    """Строка сервера → вид хранения в локальной базе."""
    out = {}
    for f in FIELDS:
        v = server_row.get(f)
        if f in ARRAYS:
            v = json.dumps(v, ensure_ascii=False) if v else None
        else:
            v = v if v else None
        out[f] = v
    return out


def fetch_rows(ids):
    _, anon = endpoint()
    found = {}
    for n in range(0, len(ids), 200):
        chunk = ",".join(str(i) for i in ids[n:n + 200])
        for r in _request("GET", f"dictionary?select=*&id=in.({chunk})", anon):
            found[r["id"]] = r
    return found


def conflicts(store):
    """Строки, которые на сервере уже не такие, какими программа их видела при правке."""
    items = [p for p in store.pending() if p["kind"] != "insert"]
    server = fetch_rows([p["id"] for p in items])
    out = []
    for p in items:
        base, srv = store.base_row(p["id"]), server.get(p["id"])
        if srv is None:
            out.append({"id": p["id"], "kind": p["kind"], "reason": "gone", "fields": []})
            continue
        local = to_local(srv)
        # Столбец, которого ещё нет в этой копии base или на сервере, конфликтом не считаем
        diff = [f for f in FIELDS if f in srv and local[f] != base.get(f)]
        if diff:
            out.append({"id": p["id"], "kind": p["kind"], "reason": "changed", "fields": diff, "server": {f: srv.get(f) for f in diff}})
    return out


def resolve(store, row_id, choice):
    srv = fetch_rows([row_id]).get(row_id)
    if srv is None:
        if choice == "server":        # на сервере строки больше нет: убираем и здесь
            with store.lock, store.db:
                store.db.execute("delete from words where id=?", (row_id,))
                store.db.execute("delete from base where id=?", (row_id,))
        return
    if choice == "server":
        store.take_server(row_id, to_local(srv))
    else:
        store.set_base_fields(row_id, to_local(srv))


def _ui_value(col, stored):
    if col in ARRAYS:
        return json.loads(stored) if stored else None
    return stored


class Uploader:
    """Загружает по одной строке: при обрыве уже записанное учтено, остаток можно догрузить."""

    def __init__(self, store):
        self.store = store
        self.state = {"running": False, "done": 0, "total": 0, "failed": [], "finished": False, "verified": None, "message": ""}
        self.thread = None

    def start(self, allow_deletes):
        if self.state["running"]:
            return False
        self.state = {"running": True, "done": 0, "total": 0, "failed": [], "finished": False, "verified": None, "message": "Готовлю…"}
        self.thread = threading.Thread(target=self._run, args=(allow_deletes,), daemon=True)
        self.thread.start()
        return True

    def _run(self, allow_deletes):
        s = self.state
        try:
            key = get_key()
            if not key:
                raise RuntimeError("Нет ключа")
            self.store.backup("upload")
            items = [p for p in self.store.pending() if not p.get("empty") and (p["kind"] != "delete" or allow_deletes)]
            s["total"] = len(items)
            updated = []
            for p in items:
                s["message"] = f"Строка {p['id']}"
                try:
                    self._one(key, p, updated)
                    self.store.log_upload(p["id"], p["kind"], True)
                except urllib.error.HTTPError as e:
                    detail = e.read().decode("utf-8", "replace")[:300]
                    self.store.log_upload(p["id"], p["kind"], False, detail)
                    s["failed"].append({"id": p["id"], "error": f"HTTP {e.code}: {detail}"})
                    if e.code in (401, 403):
                        s["message"] = "Сервер не принял ключ, загрузка остановлена."
                        break
                except Exception as e:  # обрыв сети, 0 строк и так далее: остаток остаётся в очереди
                    self.store.log_upload(p["id"], p["kind"], False, str(e))
                    s["failed"].append({"id": p["id"], "error": str(e)})
                s["done"] += 1
            s["verified"] = self._verify(updated)
            if not s["failed"]:
                s["message"] = "Готово."
        except Exception as e:
            s["message"] = f"Ошибка: {e}"
        finally:
            s["running"], s["finished"] = False, True

    def _one(self, key, p, updated):
        rep = {"Prefer": "return=representation"}
        cols = "select=id,created_at"
        if p["kind"] == "insert":
            row = self.store.row(p["id"])
            body = {f: _ui_value(f, row[f]) for f in FIELDS if row[f] is not None}
            res = _request("POST", f"dictionary?{cols}", key, body, rep)
            if not res or len(res) != 1:
                raise RuntimeError("сервер не вернул новую строку")
            self.store.mark_uploaded_insert(p["id"], res[0]["id"], res[0].get("created_at"))
            updated.append(res[0]["id"])
        elif p["kind"] == "update":
            row = self.store.row(p["id"])
            body = {c["column"]: _ui_value(c["column"], row[c["column"]]) for c in p["changes"]}
            res = _request("PATCH", f"dictionary?id=eq.{p['id']}&{cols}", key, body, rep)
            # Ключ без прав записи получает ответ 200 и ноль строк
            if not res or len(res) != 1:
                raise RuntimeError("сервер не изменил строку: нет прав или строки уже нет")
            self.store.mark_uploaded_update(p["id"])
            updated.append(p["id"])
        else:
            res = _request("DELETE", f"dictionary?id=eq.{p['id']}&{cols}", key, None, rep)
            if not res or len(res) != 1:
                raise RuntimeError("сервер не удалил строку: нет прав или строки уже нет")
            self.store.mark_uploaded_delete(p["id"])

    def _verify(self, ids):
        """Читаем загруженное обратно и сравниваем с локальной базой."""
        if not ids:
            return {"checked": 0, "same": 0, "different": []}
        srv = fetch_rows(ids)
        diff = []
        for i in ids:
            cur = self.store.row(i)
            if i not in srv or not cur:
                diff.append(i)
                continue
            local = to_local(srv[i])
            if any(local[f] != cur[f] for f in FIELDS):
                diff.append(i)
        return {"checked": len(ids), "same": len(ids) - len(diff), "different": diff[:50],
                "updated_at_set": sum(1 for i in ids if srv.get(i, {}).get("updated_at")), "at": now()}


# ── Роли и обращения (миграция 20261106000007_roles.sql). Всё только секретным ключом ──────────────
OWNER_ERRORS = {
    "seats_full": "Свободных мест нет: суперадминистраторов не больше 1000.",
    "not_found": "Этого уже нет в очереди: возможно, решено в другом окне.",
    "no_user": "Такого пользователя нет.",
    "bad_role": "Неверная роль.",
    "bad_decision": "Неверное решение.",
}


def _owner(method, path, body=None):
    key = get_key()
    if not key:
        raise RuntimeError("Нужен секретный ключ: введите его в окне «На сервер».")
    try:
        return _request(method, path, key, body)
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", "replace")
        try:
            msg = json.loads(detail).get("message") or detail
        except ValueError:
            msg = detail
        if e.code == 404 and "Could not find" in msg:
            raise RuntimeError("На сервере нет таблиц ролей: сначала запустите миграцию 20261106000007_roles.sql в SQL Editor.")
        raise RuntimeError(OWNER_ERRORS.get(msg, f"Сервер ответил {e.code}: {msg[:200]}"))


def _names(ids):
    ids = sorted({i for i in ids if i})
    if not ids:
        return {}
    rows = _owner("GET", "profiles?select=id,username&id=in.(" + ",".join(ids) + ")")
    return {r["id"]: r.get("username") for r in rows}


def fetch_inbox():
    items = _owner("GET", "contributions?select=*&order=created_at.asc&limit=500")
    names = _names([i["user_id"] for i in items])
    for i in items:
        i["username"] = names.get(i["user_id"])
    return items


def fetch_contribution(cid):
    rows = _owner("GET", f"contributions?select=*&id=eq.{int(cid)}")
    if not rows:
        raise RuntimeError(OWNER_ERRORS["not_found"])
    return rows[0]


def decide_contribution(cid, decision, note):
    return _owner("POST", "rpc/owner_decide_contribution", {"p_id": int(cid), "p_decision": decision, "p_note": note or None})


def fetch_role_requests():
    items = _owner("GET", "role_requests?select=*&order=created_at.asc")
    names = _names([i["user_id"] for i in items])
    for i in items:
        i["username"] = names.get(i["user_id"])
    return items


def decide_role_request(rid, approve, note):
    return _owner("POST", "rpc/owner_decide_role_request", {"p_id": int(rid), "p_approve": bool(approve), "p_note": note or None})


def owner_users(query):
    return _owner("POST", "rpc/owner_users", {"p_query": query or ""})


def set_role(user_id, role):
    return _owner("POST", "rpc/owner_set_role", {"p_user": user_id, "p_role": role})


def fetch_log(limit=300):
    items = _owner("GET", f"action_log?select=*&order=at.desc&limit={int(limit)}")
    names = _names([i.get("actor") for i in items] + [i.get("subject_user") for i in items])
    for i in items:
        i["actor_name"] = names.get(i.get("actor"))
        i["subject_name"] = names.get(i.get("subject_user"))
    return items


# Лимиты бесплатного тарифа Supabase: база 500 МБ, файлы 1 ГБ. Если тариф сменится, поправить здесь
PLAN_LIMITS = {"db_bytes": 500 * 1024 ** 2, "storage_bytes": 1024 ** 3, "superadmins": 1000}
_stats_cache = {"at": 0, "data": None}


def owner_stats(max_age=60):
    """Статистика сервера (миграция 000008). Не чаще раза в минуту: окно обновляется каждые 10 секунд."""
    import time
    if _stats_cache["data"] is not None and time.time() - _stats_cache["at"] < max_age:
        return _stats_cache["data"]
    try:
        data = _owner("POST", "rpc/owner_stats", {})
    except RuntimeError as e:
        msg = str(e)
        if "owner_stats" in msg or "Could not find" in msg or "404" in msg:
            msg = "На сервере нет функции owner_stats: запустите миграцию 20261106000008_owner_stats.sql в SQL Editor."
        data = {"error": msg}
    data = dict(data, limits=PLAN_LIMITS) if "error" not in data else data
    _stats_cache.update(at=time.time(), data=data)
    return data
