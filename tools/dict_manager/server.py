#!/usr/bin/env python3
"""Сервер программы: только на этом компьютере (127.0.0.1). Страница лежит в static/."""
import json, mimetypes, os, re, threading, unicodedata
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from convert import Converter, HERE, base_pairs
import bulk_move, loans_fill, merge, remote, spell
from store import ARRAYS, FIELDS, Store, COLUMNS, clean_value, to_tajik

STATIC = os.path.join(HERE, "static")
PAIRS = dict(spell.SISTERS)
PAIRS_BACK = {v: k for k, v in PAIRS.items()}
LINKS = {"VAJEHYAB": "https://vajehyab.com/?q={}", "VAZHAJU": "https://vazhaju.tj/search/{}",
         "FASTDIC": "https://fastdic.com/word/{}",
         "ABADIS": "https://abadis.ir/fatofa/{}/",
         "GOOGLE": "https://translate.google.ru/?hl=ru&tab=rT&sl=fa&tl=en&text={}&op=translate",
         "WIKIPEDIA": "https://fa.wikipedia.org/wiki/{}"}
WIKI_EN = "https://en.wikipedia.org/wiki/{}"


def old_row_ids():
    """Строки, где исправлены только согласные: их гласным в конвертации доверяем меньше."""
    import sqlite3
    from convert import TR
    p = os.path.join(TR, "work.db")
    if not os.path.exists(p):
        return set()
    db = sqlite3.connect(f"file:{p}?mode=ro", uri=True)
    try:
        return {r[0] for r in db.execute("select id from words where la_status='mech'")}
    finally:
        db.close()


def parse_entries(text):
    """Запятая разделяет записи, / разделяет синонимы внутри записи.

    Перенос строки рядом с / запись не ломает. Перенос без запятой и / считается концом записи:
    так удобно вставлять столбец слов из таблицы.
    """
    t = unicodedata.normalize("NFC", text or "").replace("\r\n", "\n").replace("\r", "\n").replace("،", ",")
    t = re.sub(r"\s*/\s*", "/", t)
    out, seen = [], set()
    for raw in re.split(r"[,\n]", t):
        words = []
        for w in raw.split("/"):
            w = re.sub(r"\s+", " ", w).strip()
            if w and w not in words:
                words.append(w)
        if words and tuple(words) not in seen:
            seen.add(tuple(words))
            out.append(words)
    return out


def is_arabic(text):
    return bool(spell.ARAB.search(text or ""))


class App:
    def __init__(self):
        self.store = Store()
        if self.store.db.execute("select count(*) from history").fetchone()[0]:
            self.store.backup("start")
        rows = [dict(r) for r in self.store.db.execute("select * from words")]
        self.conv = Converter(base_pairs(rows, old_row_ids()))
        self.uploader = remote.Uploader(self.store)
        if self.store.needs_server_dates():
            threading.Thread(target=self._load_dates, daemon=True).start()

    def _load_dates(self):
        try:
            self.store.set_server_dates([
                {"id": r["id"], "created_at": r["created_at"], "is_checked": r.get("is_checked"), "is_wrong": r.get("is_wrong")}
                for r in remote.fetch_dates()])
        except Exception as e:      # без интернета попробуем при следующем запуске
            print("Даты создания не загружены:", e)

    def remember(self, row):
        """Новое написание сразу работает для следующих слов."""
        for la, fa, src in base_pairs([row]):
            self.conv.add(la, fa, src)

    def word_card(self, la, fa):
        """Пара латиница-арабица: чего не хватает, конвертируем и честно говорим, откуда взяли."""
        out = {"la": la or "", "fa": fa or "", "from": None}
        if la and not fa:
            a = self.conv.to_fa(la)
            out.update(fa=a["text"], **{"from": "la", "kind": a["kind"], "alternatives": a["alternatives"], "notes": a["notes"]})
        elif fa and not la:
            a = self.conv.to_la(fa)
            out.update(la=a["text"], **{"from": "fa", "kind": a["kind"], "alternatives": a["alternatives"], "notes": a["notes"]})
        return out

    def parse(self, column, text):
        if column in ("persian_la", "persian_fa"):
            entries = []
            for words in parse_entries(text):
                pairs = []
                for w in words:
                    pairs.append(self.word_card(None, w) if is_arabic(w) else self.word_card(w, None))
                first = pairs[0]
                entries.append({"main": first, "synonyms": pairs[1:], "same": self.store.find_same(first["la"], first["fa"]),
                                "same_syn": [{"word": p["la"], "same": self.store.find_same(p["la"], p["fa"], limit=4)} for p in pairs[1:]]})
            return {"entries": entries}
        if column in PAIRS or column in PAIRS_BACK:
            if column.startswith("examples"):
                parts = [p.strip() for p in (text or "").split("\n") if p.strip()]
            else:
                parts = [w for ws in parse_entries(text) for w in ws]
            return {"items": [self.word_card(None, w) if is_arabic(w) else self.word_card(w, None) for w in parts]}
        if column in ARRAYS:
            return {"plain": [w for ws in parse_entries(text) for w in ws]}
        return {"plain": [(text or "").strip()]}

    def commit(self, body):
        new_rows, updates, added = [], [], 0
        for e in body.get("new") or []:
            new_rows.append(e)
        for u in body.get("update") or []:
            row_id, extra = int(u["id"]), u["append"]
            cur = self.store.row(row_id)
            if cur is None:
                continue
            fields = {}
            pairs_done = set()
            for la_col, fa_col in spell.SISTERS[1:]:      # сёстры дополняем вместе, чтобы значения шли парами
                if la_col in extra or fa_col in extra:
                    la_new, fa_new = extra.get(la_col) or [], extra.get(fa_col) or []
                    la_all, fa_all = spell.cell_items(cur, la_col), spell.cell_items(cur, fa_col)
                    have = set(zip(la_all, fa_all))
                    for x, y in zip(la_new, fa_new):
                        if x and (x, y) not in have and x != cur.get("persian_la"):
                            la_all.append(x); fa_all.append(y); have.add((x, y))
                    fields[la_col], fields[fa_col] = la_all, fa_all
                    pairs_done |= {la_col, fa_col}
            for col, vals in extra.items():
                if col in pairs_done:
                    continue
                if col in ARRAYS:
                    have = spell.cell_items(cur, col)
                    fields[col] = have + [v for v in vals if v not in have]
                elif col in FIELDS:
                    fields[col] = vals
            updates.append((row_id, fields))
            added += 1
        out = self.store.apply_batch(new_rows, updates, body.get("label") or "Добавление")
        for r in out:
            self.remember(r)
        for row_id, _ in updates:
            r = self.store.row(row_id)
            if r:
                self.remember(r)
        return {"inserted": [r["id"] for r in out], "updated": added}


APP = None


class Handler(BaseHTTPRequestHandler):
    server_version = "Frahang"
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def allowed(self):
        # Другие сайты в браузере не должны достучаться до программы: проверяем Host и Origin
        port = self.server.server_address[1]
        good = {f"127.0.0.1:{port}", f"localhost:{port}"}
        if self.headers.get("Host") not in good:
            return False
        origin = self.headers.get("Origin")
        return origin is None or origin in {f"http://{g}" for g in good}

    def reply(self, data, code=200):
        body = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if not self.allowed():
            return self.reply({"error": "forbidden"}, 403)
        path = self.path.split("?")[0]
        name = "index.html" if path == "/" else path.lstrip("/")
        file = os.path.normpath(os.path.join(STATIC, name))
        if file.startswith(STATIC + os.sep) and os.path.isfile(file):
            data = open(file, "rb").read()
            self.send_response(200)
            self.send_header("Content-Type", (mimetypes.guess_type(file)[0] or "application/octet-stream") + "; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)
        else:
            self.reply({"error": "not found"}, 404)

    def do_POST(self):
        # Свой заголовок нельзя отправить с чужого сайта без разрешения, а разрешений сервер не даёт
        if not self.allowed() or self.headers.get("X-Frahang") != "1":
            return self.reply({"error": "forbidden"}, 403)
        n = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(n) or b"{}")
        fn = ROUTES.get(self.path)
        if not fn:
            return self.reply({"error": "not found"}, 404)
        try:
            self.reply(fn(body))
        except Exception as e:
            self.reply({"error": str(e)}, 500)


def r_meta(_):
    s = APP.store
    return {"columns": COLUMNS, "fields": FIELDS, "arrays": sorted(ARRAYS), "pairs": PAIRS, "links": LINKS, "wiki_en": WIKI_EN,
            "stats": s.stats(), "pending": s.pending_count(), "undo": s.undo_state(), "key": remote.key_state(),
            "dates_loaded": not s.needs_server_dates()}


def r_query(b):
    return APP.store.query(b)


def r_row(b):
    r = APP.store.row(int(b["id"]))
    return {"row": APP.store.to_ui(r) if r else None}


def r_save(b):
    r = APP.store.update_row(int(b["id"]), b["fields"], b.get("label") or "Правка")
    APP.remember(r)
    return {"row": APP.store.to_ui(r), "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_new_empty(_):
    r = APP.store.insert_rows([{}], "Пустая строка")[0]
    return {"row": APP.store.to_ui(r), "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_delete(b):
    APP.store.delete_rows([int(i) for i in b["ids"]])
    return {"pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_undo(_):
    label = APP.store.undo()
    return {"label": label, "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_redo(_):
    label = APP.store.redo()
    return {"label": label, "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_convert(b):
    return APP.conv.to_fa(b["text"]) if b["to"] == "fa" else APP.conv.to_la(b["text"])


def r_tg(b):
    return {"tg": to_tajik(b.get("la"), b.get("fa")) or ""}


def r_lint(b):
    """Находки для окна правки. row: столбцы как в интерфейсе. В окне правки ещё и подозрения по буквам."""
    row = b.get("row") or {}
    return {"issues": spell.check_row(row), "suspect": spell.suspect_arabic(row.get("persian_fa"))}


def r_same(b):
    return {"same": APP.store.find_same(b.get("la"), b.get("fa"))}


def r_parse(b):
    return APP.parse(b["column"], b["text"])


def r_commit(b):
    res = APP.commit(b)
    res.update(pending=APP.store.pending_count(), undo=APP.store.undo_state())
    return res


def r_pending(_):
    return {"items": APP.store.pending(), "key": remote.key_state()}


def r_revert(b):
    APP.store.revert(int(b["id"]))
    return {"pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


def r_conflicts(_):
    try:
        return {"conflicts": remote.conflicts(APP.store)}
    except Exception as e:
        return {"error": f"Сервер не отвечает: {e}"}


def r_resolve(b):
    remote.resolve(APP.store, int(b["id"]), b["choice"])
    return {"pending": APP.store.pending_count()}


def r_key(b):
    problem = remote.key_problem(b.get("key"))
    if problem:
        return {"ok": False, "error": problem}
    if not remote.save_key(b["key"], bool(b.get("remember"))):
        return {"ok": True, "state": "session", "warning": "В Связку ключей сохранить не удалось: ключ действует до закрытия программы."}
    return {"ok": True, "state": "keychain" if b.get("remember") else "session"}


def r_key_forget(_):
    remote.forget_key()
    return {"state": remote.key_state()}


def r_upload(b):
    return {"started": APP.uploader.start(bool(b.get("allow_deletes")))}


def r_upload_status(_):
    return dict(APP.uploader.state, pending=APP.store.pending_count())


# ── Объединение строк ───────────────────────────────────────────────────────
def _merge_rows(b):
    ids = list(dict.fromkeys(int(i) for i in b.get("ids") or []))
    rows = [APP.store.row(i) for i in ids]
    return ids, [r for r in rows if r]


def _row_card(r):
    return {"id": r["id"], "la": r["persian_la"], "fa": r["persian_fa"], "tg": r["persian_tg"], "english": r["english"], "russian": r["russian"], "german": r["german"]}


def r_merge_preview(b):
    """Что получится. main: id строки с главным словом. Пока он не выбран, только карточки строк."""
    ids, rows = _merge_rows(b)
    out = {"rows": [_row_card(r) for r in rows], "all_same": len(rows) > 1 and all(merge.same_word(merge.main_of(rows[0]), merge.main_of(r)) for r in rows[1:])}
    keep_id = b.get("main")
    if keep_id is None or len(rows) < 2 or int(keep_id) not in {r["id"] for r in rows}:
        return out
    keep = next(r for r in rows if r["id"] == int(keep_id))
    res = merge.merge(rows, keep["id"])
    ui = APP.store.to_ui(keep)
    changes = []
    for col, new in res["fields"].items():
        if col.endswith("_tg") and isinstance(new, list):
            new = [v for v in new if v]
        changes.append({"column": col, "old": ui.get(col), "new": new})
    out.update(res, changes=sorted(changes, key=lambda c: FIELDS.index(c["column"])), keep=keep["id"], delete=[r["id"] for r in rows if r["id"] != keep["id"]])
    return out


def r_merge(b):
    ids, rows = _merge_rows(b)
    if len(rows) < 2 or len(rows) != len(ids):
        raise ValueError("Нужны минимум две существующие строки.")
    keep_id = int(b["main"])
    if keep_id not in ids:
        raise ValueError("Главное слово должно быть из выбранных строк.")
    res = merge.merge(rows, keep_id)
    delete = [i for i in ids if i != keep_id]
    row = APP.store.merge_rows(keep_id, res["fields"], delete, f"Объединение {keep_id} и {', '.join(map(str, delete))}")
    APP.remember(row)
    return {"row": APP.store.to_ui(row), "deleted": delete, "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


# ── Перенос неиранского слова в non_persian по всему словарю ────────────────
def r_nonpersian_find(b):
    return {"items": bulk_move.find(APP.store, b.get("word"))}


def r_nonpersian_move(b):
    res = bulk_move.apply(APP.store, b["word"], b.get("picks") or [], bool(b.get("drop_main")))
    for i in res["ids"]:
        r = APP.store.row(i)
        if r:
            APP.remember(r)
    return dict(res, pending=APP.store.pending_count(), undo=APP.store.undo_state())


# ── Иранские замены из списка арабизмов ──────────────────────────────────────
def r_loans_suggest(b):
    return loans_fill.candidates(APP.store, APP.conv, int(b.get("offset") or 0), int(b.get("limit") or 30), b.get("scope") or "all")


def r_loans_apply(b):
    ids = loans_fill.apply(APP.store, b.get("items") or [])
    for i in ids:
        r = APP.store.row(i)
        if r:
            APP.remember(r)
    return {"rows": len(ids), "pending": APP.store.pending_count(), "undo": APP.store.undo_state()}


# ── Обращения, заявки на роль, роли, журнал ─────────────────────────────────
KIND_RU = {"report": "Ошибка", "edit": "Правка", "new": "Новое слово", "delete": "Удаление"}


def _inbox_item(c):
    """Обращение + слово из локальной базы. stale: столбцы, которые здесь уже не такие, как видел автор обращения."""
    row = APP.store.row(c["word_id"]) if c.get("word_id") else None
    stale = []
    if row and c.get("before"):
        stale = [k for k, v in c["before"].items() if k in FIELDS and clean_value(k, v) != row.get(k)]
    return dict(c, kind_ru=KIND_RU.get(c["kind"], c["kind"]), row=APP.store.to_ui(row) if row else None, stale=stale,
                issues=spell.check_row(c["fields"]) if c.get("fields") else {})


def r_inbox(_):
    return {"items": [_inbox_item(c) for c in remote.fetch_inbox()], "key": remote.key_state()}


def r_inbox_decide(b):
    """Подтвердить / исправить и подтвердить / отказать. Изменение ложится в очередь «На сервер», обращение уходит из очереди."""
    decision = b["decision"]
    if decision not in ("approved", "fixed", "rejected"):
        raise ValueError("bad decision")
    c = remote.fetch_contribution(b["id"])
    fields = b.get("fields") or c.get("fields")     # «исправить и подтвердить» присылает исправленные поля
    label = f"Обращение {c['id']}"
    applied = None
    if decision != "rejected":
        if c["kind"] == "new":
            applied = APP.store.insert_rows([fields], label)[0]
        elif c["kind"] == "delete":
            if APP.store.row(c["word_id"]):
                APP.store.delete_rows([c["word_id"]])
                applied = True
        elif c.get("word_id") and fields:          # правка или обращение, по которому автор исправил слово
            if not APP.store.row(c["word_id"]):
                raise RuntimeError(f"Строки {c['word_id']} нет в программе: обновите словарь.")
            applied = APP.store.update_row(c["word_id"], fields, label)
    try:
        remote.decide_contribution(c["id"], decision, b.get("note"))
    except Exception:
        if applied is not None:
            APP.store.undo()                       # решение не записалось: правку не оставляем
        raise
    if isinstance(applied, dict):
        APP.remember(applied)
    return {"pending": APP.store.pending_count(), "undo": APP.store.undo_state(),
            "row_id": applied["id"] if isinstance(applied, dict) else None}


def r_requests(_):
    return {"items": remote.fetch_role_requests(), "key": remote.key_state()}


def r_request_decide(b):
    remote.decide_role_request(b["id"], b["approve"], b.get("note"))
    return {"ok": True}


def r_users(b):
    return {"items": remote.owner_users(b.get("q")), "key": remote.key_state()}


def r_set_role(b):
    if b.get("role") not in ("user", "superadmin"):
        raise ValueError("bad role")
    remote.set_role(b["user_id"], b["role"])
    return {"ok": True}


def r_log(_):
    return {"items": remote.fetch_log(), "key": remote.key_state()}


# ── Обзор базы ──────────────────────────────────────────────────────────────
def _mb(b):
    return f"{b / 1024 ** 2:.0f} МБ" if b >= 1024 ** 2 else f"{b / 1024:.0f} КБ"


def suggestions(local, srv):
    """Предупреждения и что с ними сделать. action: что делает кнопка в окне."""
    out = []
    for k in local["kinds"][:6]:
        if k["n"] < 2 and k["level"] != "error":
            continue
        out.append({"level": k["level"], "title": f"{k['msg']}: {k['n']}", "text": f"Столбец {k['column']}. Откройте строки и исправьте по подсказкам в окне строки.",
                    "action": {"kind": "ids", "ids": k["ids"], "label": "Показать строки"}})
    if local["pending"]:
        out.append({"level": "warn", "title": f"Не загружено на сервер: {local['pending']}", "text": "Телефоны увидят эти правки только после загрузки.",
                    "action": {"kind": "upload", "label": "На сервер"}})
    if local["no_translation"]:
        out.append({"level": "info", "title": f"Без перевода: {local['no_translation']}", "text": "Нет ни английского, ни русского, ни немецкого. Такие строки приложение не показывает, если нет и арабицы.",
                    "action": {"kind": "filter", "filter": {"no_translation": True}, "label": "Открыть фильтр"}})
    if srv and "error" not in srv:
        lim = srv["limits"]
        share = srv["db_bytes"] / lim["db_bytes"]
        if share > .7:
            out.append({"level": "error" if share > .9 else "warn", "title": f"База занята на {share:.0%}",
                        "text": "Бесплатный тариф: 500 МБ. Удалите старые копии или перейдите на платный тариф.", "action": None})
        backups = sum(b["bytes"] for b in srv["backups"])
        if backups > srv["db_bytes"] * .3:
            names = ", ".join(b["name"] for b in srv["backups"][:3])
            out.append({"level": "warn", "title": f"Копии занимают {_mb(backups)}", "text": f"{backups / srv['db_bytes']:.0%} базы. Самые большие: {names}. Их можно выгрузить в файл и удалить в SQL Editor.",
                        "action": None})
        if srv["contributions"]:
            out.append({"level": "info", "title": f"Обращений ждут решения: {srv['contributions']}", "text": "Пользователи и админы ждут ответа.",
                        "action": {"kind": "tab", "tab": "inbox", "label": "Открыть обращения"}})
        if srv["role_requests"]:
            out.append({"level": "info", "title": f"Заявок на роль: {srv['role_requests']}", "text": "Контакты удалятся после решения.",
                        "action": {"kind": "tab", "tab": "requests", "label": "Открыть заявки"}})
    return out


def r_overview(b):
    local = APP.store.overview()
    srv = remote.owner_stats(0 if b.get("force") else 60) if remote.key_state() != "none" else {"error": "Нет секретного ключа: сервер не опрашивается. Ключ вводится в окне «На сервер»."}
    return {"local": local, "server": srv, "suggestions": suggestions(local, srv), "key": remote.key_state()}


ROUTES = {"/api/meta": r_meta, "/api/query": r_query, "/api/row": r_row, "/api/save": r_save, "/api/new_empty": r_new_empty,
          "/api/delete": r_delete, "/api/undo": r_undo, "/api/redo": r_redo, "/api/convert": r_convert, "/api/tg": r_tg, "/api/lint": r_lint,
          "/api/same": r_same, "/api/parse": r_parse, "/api/commit": r_commit, "/api/pending": r_pending,
          "/api/revert": r_revert, "/api/conflicts": r_conflicts, "/api/resolve": r_resolve, "/api/key": r_key,
          "/api/key_forget": r_key_forget, "/api/upload": r_upload, "/api/upload_status": r_upload_status,
          "/api/inbox": r_inbox, "/api/inbox_decide": r_inbox_decide, "/api/requests": r_requests,
          "/api/request_decide": r_request_decide, "/api/users": r_users, "/api/set_role": r_set_role, "/api/log": r_log, "/api/overview": r_overview,
          "/api/merge_preview": r_merge_preview, "/api/merge": r_merge,
          "/api/nonpersian_find": r_nonpersian_find, "/api/nonpersian_move": r_nonpersian_move,
          "/api/loans_suggest": r_loans_suggest, "/api/loans_apply": r_loans_apply}


def serve(port):
    global APP
    APP = App()
    httpd = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    return httpd
