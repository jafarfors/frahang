#!/usr/bin/env python3
"""Заменитель Supabase для проверок: копия словаря в памяти, настоящий сервер не трогается.

Ведёт себя как настоящий там, где это важно: anon-ключ читает, но запись даёт 200 и ноль строк (RLS),
updated_at ставится при правке и вставке, id выдаёт счётчик, массивы хранятся как списки.
"""
import base64, datetime, json, os, re, sqlite3, sys, threading, urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "dictionary.db")
FIELDS = ["persian_fa", "persian_la", "synonyms_per_la", "synonyms_per_fa", "synonyms_non_persian_la", "synonyms_non_persian_fa",
          "english", "synonyms_en", "russian", "synonyms_ru", "examples_per_la", "examples_per_fa", "examples_en", "examples_ru"]
NEW = ["persian_tg", "synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "german", "synonyms_de"]
ARRAYS = {f for f in FIELDS if f.startswith(("synonyms_", "examples_"))}


def jwt(role):
    p = base64.urlsafe_b64encode(json.dumps({"role": role}).encode()).decode().rstrip("=")
    return f"xxxxxxxxxx.{p}.yyyyyyyyyy"


SERVICE = jwt("service_role")


class Mock:
    def __init__(self):
        db = sqlite3.connect(ASSETS); db.row_factory = sqlite3.Row
        self.rows = {}
        for r in db.execute("select id," + ",".join(FIELDS + NEW) + " from words"):
            d = dict(r)
            for f in ARRAYS | {"synonyms_per_tg", "synonyms_non_persian_tg", "examples_per_tg", "synonyms_de"}:
                d[f] = json.loads(d[f]) if d[f] else None
            d.update(created_at="2026-03-15T00:00:00+00:00", is_checked=None, is_wrong=None, updated_at=None)
            self.rows[d["id"]] = d
        self.next_id = max(self.rows) + 1
        self.writes = []
        self.lock = threading.Lock()
        # Роли и обращения (миграция 000007): заполняются тестами напрямую
        self.users = {}            # uuid → {email, username, created_at}
        self.roles = {}            # uuid → admin | superadmin
        self.tables = {"contributions": [], "role_requests": [], "action_log": [], "notifications": []}
        self.seq = 1
        self.seats = 1000          # мест для суперадминов, как private.superadmin_seats()

    def add(self, table, row):
        row = dict(row, id=self.seq); self.seq += 1
        self.tables[table].append(row)
        return row

    def log(self, action, subject, word_id, summary):
        self.add("action_log", {"at": datetime.datetime.now(datetime.timezone.utc).isoformat(), "actor": None, "actor_role": "owner",
                                "action": action, "subject_user": subject, "word_id": word_id, "summary": summary})

    def set_role(self, uid, role):
        if uid not in self.users:
            raise RpcError("no_user")
        if role == "superadmin":
            taken = sum(1 for u, r in self.roles.items() if r == role and u != uid)
            if taken >= self.seats:
                raise RpcError("seats_full")
            self.roles[uid] = role
        else:
            self.roles.pop(uid, None)

    def rpc(self, name, b):
        """Функции владельца, как в SQL. Ошибка: RpcError с тем же текстом, что raise exception."""
        if name == "owner_decide_contribution":
            if b["p_decision"] not in ("approved", "fixed", "rejected"):
                raise RpcError("bad_decision")
            found = [c for c in self.tables["contributions"] if c["id"] == b["p_id"]]
            if not found:
                raise RpcError("not_found")
            c = found[0]; self.tables["contributions"].remove(c)
            self.log("decide_" + c["kind"], c["user_id"], c.get("word_id"), f"{c['author_role']}: {c.get('topic') or ''} → {b['p_decision']}")
            self.add("notifications", {"user_id": c["user_id"], "body": b["p_decision"], "read_at": None})
            return c
        if name == "owner_decide_role_request":
            found = [q for q in self.tables["role_requests"] if q["id"] == b["p_id"]]
            if not found:
                raise RpcError("not_found")
            q = found[0]
            if b["p_approve"]:
                self.set_role(q["user_id"], q["wanted_role"])
            self.tables["role_requests"].remove(q)
            self.log("approve_role" if b["p_approve"] else "reject_role", q["user_id"], None, q["wanted_role"])
            self.add("notifications", {"user_id": q["user_id"], "body": "approved" if b["p_approve"] else "rejected", "read_at": None})
            return {"ok": True}
        if name == "owner_set_role":
            if b["p_role"] not in ("user", "superadmin"):
                raise RpcError("bad_role")
            old = self.roles.get(b["p_user"], "user")
            self.set_role(b["p_user"], b["p_role"])
            self.log("set_role", b["p_user"], None, f"{old} → {b['p_role']}")
            return {"ok": True}
        if name == "owner_users":
            q = (b.get("p_query") or "").lower()
            out = [{"user_id": u, "username": d["username"], "email": d["email"], "role": self.roles.get(u, "user"), "created_at": d["created_at"]}
                   for u, d in self.users.items() if not q or q in (d["username"] or "").lower() or q in d["email"] or q == u]
            return sorted(out, key=lambda r: (r["role"] == "user", r["created_at"]))
        if name == "owner_stats":
            return {"db_bytes": 143 * 1024 ** 2, "dictionary_bytes": 43 * 1024 ** 2, "storage_bytes": 28303,
                    "backups": [{"name": "dictionary_backup_enrich", "bytes": 30 * 1024 ** 2}, {"name": "dictionary_backup", "bytes": 31 * 1024 ** 2}],
                    "users": len(self.users), "users_7d": len(self.users), "rows": len(self.rows), "changed_24h": 0,
                    "contributions": len(self.tables["contributions"]), "role_requests": len(self.tables["role_requests"]),
                    "admins": sum(r == "admin" for r in self.roles.values()), "superadmins": sum(r == "superadmin" for r in self.roles.values()),
                    "actions_today": 0, "favorites": 0, "server_time": "2026-11-06T12:00:00+00:00"}
        raise KeyError(name)


class RpcError(Exception):
    pass


def make_handler(mock):
    class H(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        def log_message(self, *a): pass

        def answer(self, data, code=200):
            b = json.dumps(data, ensure_ascii=False).encode()
            self.send_response(code); self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)

        def parse(self):
            u = urllib.parse.urlparse(self.path)
            return u, {k: v[0] for k, v in urllib.parse.parse_qs(u.query).items()}

        def select(self, q):
            rows = sorted(mock.rows.values(), key=lambda r: r["id"])
            if q.get("id", "").startswith("gt."):
                rows = [r for r in rows if r["id"] > int(q["id"][3:])]
            if q.get("id", "").startswith("eq."):
                rows = [r for r in rows if r["id"] == int(q["id"][3:])]
            if q.get("id", "").startswith("in.("):
                want = {int(x) for x in q["id"][4:-1].split(",") if x}
                rows = [r for r in rows if r["id"] in want]
            return rows

        def pick(self, r, q):
            cols = q.get("select")
            return {c: r.get(c) for c in cols.split(",")} if cols and cols != "*" else r

        def is_writer(self):
            return self.headers.get("apikey") == SERVICE

        def other(self, u, q):
            """Таблицы ролей: читает только секретный ключ (у остальных RLS отдаёт ноль строк)."""
            name = u.path.rsplit("/", 1)[-1]
            if name == "profiles":
                rows = [{"id": k, "username": v["username"]} for k, v in mock.users.items()]
            elif name in mock.tables:
                rows = list(mock.tables[name])
            else:
                return None
            if not self.is_writer():
                return []
            f = q.get("id", "")
            if f.startswith("eq."):
                rows = [r for r in rows if str(r["id"]) == f[3:]]
            if f.startswith("in.("):
                want = set(f[4:-1].split(","))
                rows = [r for r in rows if str(r["id"]) in want]
            if q.get("order", "").endswith(".desc"):
                rows = rows[::-1]
            return rows[:int(q["limit"])] if "limit" in q else rows

        def do_GET(self):
            u, q = self.parse()
            extra = self.other(u, q)
            if extra is not None:
                return self.answer(extra)
            rows = self.select(q)
            if "limit" in q:
                rows = rows[:int(q["limit"])]
            self.answer([self.pick(r, q) for r in rows])

        def body(self):
            n = int(self.headers.get("Content-Length") or 0)
            return json.loads(self.rfile.read(n) or b"{}")

        def do_POST(self):
            u, q = self.parse(); b = self.body()
            if "/rpc/" in u.path:
                if not self.is_writer():
                    return self.answer({"message": "permission denied for function"}, 401)
                try:
                    with mock.lock:
                        return self.answer(mock.rpc(u.path.rsplit("/", 1)[-1], b))
                except RpcError as e:
                    return self.answer({"code": "P0001", "message": str(e)}, 400)
            if not self.is_writer():
                return self.answer({"message": "new row violates row-level security policy"}, 401)
            if isinstance(b, list):       # массовая загрузка: on_conflict=id
                with mock.lock:
                    for item in b:
                        mock.rows.setdefault(item["id"], {}).update(item)
                        mock.writes.append(("UPSERT", item["id"], item, dict(self.headers)))
                return self.answer([], 201)
            with mock.lock:
                row = {f: None for f in FIELDS + NEW}
                row.update(b); row.update(id=mock.next_id, created_at=datetime.datetime.now(datetime.timezone.utc).isoformat(),
                                          updated_at=datetime.datetime.now(datetime.timezone.utc).isoformat(), is_checked=None, is_wrong=None)
                mock.rows[row["id"]] = row; mock.next_id += 1
                mock.writes.append(("POST", row["id"], b, dict(self.headers)))
            self.answer([self.pick(row, q)], 201)

        def do_PATCH(self):
            _, q = self.parse(); b = self.body()
            if not self.is_writer():
                return self.answer([])   # RLS: 200 и ноль строк
            rows = self.select(q)
            with mock.lock:
                for r in rows:
                    r.update(b); r["updated_at"] = datetime.datetime.now(datetime.timezone.utc).isoformat()
                    mock.writes.append(("PATCH", r["id"], b, dict(self.headers)))
            self.answer([self.pick(r, q) for r in rows])

        def do_DELETE(self):
            _, q = self.parse()
            if not self.is_writer():
                return self.answer([])
            rows = self.select(q)
            with mock.lock:
                for r in rows:
                    del mock.rows[r["id"]]
                    mock.writes.append(("DELETE", r["id"], None, dict(self.headers)))
            self.answer([self.pick(r, q) for r in rows])
    return H


def start(port=0):
    mock = Mock()
    httpd = ThreadingHTTPServer(("127.0.0.1", port), make_handler(mock))
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    return mock, httpd


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8799
    mock, httpd = start(port)
    print(f"mock supabase on {port}; service key: {SERVICE}", flush=True)
    threading.Event().wait()
