#!/usr/bin/env python3
"""Локальная база программы: data/frahang.db. Не work.db и не assets: их пересобирают другие скрипты.

base    — как строка выглядит на сервере; запись появляется при первой правке строки.
          Что грузить = разница между words и base. Отмена правки сама убирает строку из загрузки.
history — действия для отмены и возврата.
Новые строки живут с отрицательным id, настоящий id выдаёт Supabase при загрузке.
"""
import datetime, glob, json, os, re, shutil, sqlite3, sys, threading

from convert import HERE, TOOLS
import spell
from export_dictionary import FIELDS as APP_FIELDS, ARRAYS as APP_ARRAYS, MAIN, SYNONYMS, normalize
sys.path.insert(0, os.path.join(TOOLS, "enrich"))
from tajik import sentence_tg, to_tajik  # noqa: E402

FIELDS = APP_FIELDS
ALL_FIELDS = FIELDS
ARRAYS = set(APP_ARRAYS)

ROOT = os.path.dirname(TOOLS)
ASSETS = os.path.join(ROOT, "app", "src", "main", "assets", "dictionary.db")
DATA = os.environ.get("FRAHANG_DATA") or os.path.join(HERE, "data")
DB_PATH = os.path.join(DATA, "frahang.db")
BACKUPS = os.path.join(DATA, "backups")
KEEP_BACKUPS = 10
READONLY = ["created_at", "is_checked", "is_wrong"]
COLUMNS = ["id"] + FIELDS + READONLY


def now():
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%S+00:00")


def pack(row, names):
    """Как pack() в export_dictionary.py и LocalDictionary.kt."""
    parts = []
    for n in names:
        v = row.get(n)
        if isinstance(v, str) and n in ARRAYS:
            v = json.loads(v)
        for item in (v if isinstance(v, list) else [v]):
            s = normalize(item)
            if s:
                parts.append(s)
    return "|" + "|".join(parts) + "|"


def clean_value(col, value):
    """Значение от интерфейса → вид хранения: массивы JSON-текстом, пустое как NULL."""
    if col in ARRAYS:
        if isinstance(value, str):
            value = value.split("\n")
        items = [v.strip() for v in (value or []) if v and v.strip()]
        return json.dumps(items, ensure_ascii=False) if items else None
    value = (value or "").strip() if isinstance(value, str) else value
    return value or None


TG_OF = {"persian_tg": ("persian_la", "persian_fa"), "synonyms_per_tg": ("synonyms_per_la", "synonyms_per_fa"),
         "synonyms_non_persian_tg": ("synonyms_non_persian_la", "synonyms_non_persian_fa"), "examples_per_tg": ("examples_per_la", "examples_per_fa")}


def derive_tg(new, cur, fields):
    """Таджикский следует за латиницей и арабицей. Ручная правка автора (не None в fields) важнее."""
    if "persian_tg" in fields and fields["persian_tg"] is not None:
        new["persian_tg"] = clean_value("persian_tg", fields["persian_tg"])
    elif new.get("persian_la") != cur.get("persian_la") or new.get("persian_fa") != cur.get("persian_fa") or not new.get("persian_tg"):
        new["persian_tg"] = to_tajik(new.get("persian_la"), new.get("persian_fa"))
    for tg, (la_c, fa_c) in list(TG_OF.items())[1:]:
        la, fa = spell.cell_items(new, la_c), spell.cell_items(new, fa_c)
        given = fields.get(tg)
        old = dict(zip(zip(spell.cell_items(cur, la_c), spell.cell_items(cur, fa_c)), spell.cell_items(cur, tg))) if cur else {}
        conv = sentence_tg if tg == "examples_per_tg" else to_tajik
        out = []
        for i, x in enumerate(la):
            f = fa[i] if len(fa) == len(la) else None
            if given and i < len(given) and given[i]:
                out.append(given[i])            # написано вручную
            elif (x, f) in old:
                out.append(old[(x, f)])         # пара не менялась: прежнее написание остаётся
            else:
                out.append(conv(x, f or ("" if tg == "examples_per_tg" else None)))
        new[tg] = json.dumps(out, ensure_ascii=False) if out else None


def _cond(cell, op, value, exact):
    """Условие расширенного поиска. Для массива достаточно совпадения одного элемента."""
    if op == "empty":
        return cell is None or cell == ""
    if op == "notempty":
        return not (cell is None or cell == "")
    if cell is None:
        return False
    items = json.loads(cell) if cell.startswith("[") else [cell]
    if op == "regex":
        try:
            return any(re.search(value, i) for i in items)
        except re.error:
            return False
    conv = (lambda s: s.lower()) if exact else normalize
    v = conv(value)
    for i in items:
        i = conv(i)
        if (op == "contains" and v in i) or (op == "equals" and v == i) or (op == "starts" and i.startswith(v)) \
                or (op == "ends" and i.endswith(v)):
            return True
    return False


class Store:
    def __init__(self, path=None):
        self.path = path or DB_PATH
        self.lock = threading.RLock()
        os.makedirs(os.path.dirname(self.path), exist_ok=True)
        fresh = not os.path.exists(self.path)
        if fresh:
            self._seed()
        self.db = sqlite3.connect(self.path, check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.create_function("cond", 4, _cond, deterministic=True)
        have = {c[1] for c in self.db.execute("pragma table_info(words)")}
        for f in FIELDS:
            if f not in have:
                self.db.execute(f"alter table words add column {f} TEXT")
        # Поиск теперь включает таджикский и немецкий: как search_main в export_dictionary.py
        if self.meta("search_version") != "2":
            rows = self.db.execute(f"select id, {', '.join(FIELDS)} from words").fetchall()
            self.db.executemany("update words set search_main=?, search_syn=? where id=?",
                                [(pack(dict(r), MAIN), pack(dict(r), SYNONYMS), r["id"]) for r in rows])
            self.set_meta("search_version", 2)
        if self.meta("spell_rev") != spell.SPELL_REV:
            self.recount()
        self.db.commit()

    def recount(self):
        """Правила правописания изменились: пересчитываем ошибки и предупреждения у всех строк."""
        rows = self.db.execute(f"select id, {', '.join(FIELDS)} from words").fetchall()
        self.db.executemany("update words set err=?, warn=? where id=?",
                            [(*spell.counts(spell.check_row(dict(r))), r["id"]) for r in rows])
        self.set_meta("spell_rev", spell.SPELL_REV)

    def _seed(self):
        tmp = self.path + ".tmp"
        if os.path.exists(tmp):
            os.remove(tmp)
        db = sqlite3.connect(tmp)
        db.row_factory = sqlite3.Row
        db.executescript(f"""
            CREATE TABLE words (
                id INTEGER PRIMARY KEY,
                {", ".join(f + " TEXT" for f in FIELDS)},
                created_at TEXT, is_checked INTEGER, is_wrong INTEGER,
                search_main TEXT NOT NULL, search_syn TEXT NOT NULL,
                err INTEGER NOT NULL DEFAULT 0, warn INTEGER NOT NULL DEFAULT 0
            );
            CREATE INDEX words_created ON words (created_at);
            CREATE TABLE base (id INTEGER PRIMARY KEY, json TEXT NOT NULL);
            CREATE TABLE actions (id INTEGER PRIMARY KEY AUTOINCREMENT, ts TEXT, label TEXT, undone INTEGER NOT NULL DEFAULT 0);
            CREATE TABLE history (action_id INTEGER, row_id INTEGER, before TEXT, after TEXT);
            CREATE INDEX history_action ON history (action_id);
            CREATE TABLE upload_log (ts TEXT, row_id INTEGER, kind TEXT, ok INTEGER, detail TEXT);
            CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
        """)
        src = sqlite3.connect(ASSETS)
        src.row_factory = sqlite3.Row
        cols = ["id"] + APP_FIELDS + ["search_main", "search_syn"]
        rows = []
        for r in src.execute(f"select {', '.join(cols)} from words"):
            d = dict(r)
            d["err"], d["warn"] = spell.counts(spell.check_row(d))
            rows.append(d)
        names = cols + ["err", "warn"]
        db.executemany(f"insert into words ({', '.join(names)}) values ({', '.join(':' + n for n in names)})", rows)
        synced = src.execute("select value from meta where key='synced_at'").fetchone()[0]
        db.executemany("insert into meta values (?, ?)", [("seeded_at", now()), ("seeded_from_synced_at", synced),
                                                         ("next_new_id", "-1")])
        db.commit(); db.close(); src.close()
        os.replace(tmp, self.path)

    # ── Служебное ─────────────────────────────────────────────────────────────
    def meta(self, key, default=None):
        r = self.db.execute("select value from meta where key=?", (key,)).fetchone()
        return r[0] if r else default

    def set_meta(self, key, value):
        self.db.execute("insert or replace into meta values (?, ?)", (key, str(value)))

    def backup(self, reason="start"):
        with self.lock:
            os.makedirs(BACKUPS, exist_ok=True)
            stamp = datetime.datetime.now().strftime("%Y%m%d-%H%M%S")
            target = sqlite3.connect(os.path.join(BACKUPS, f"frahang-{stamp}-{reason}.db"))
            self.db.backup(target)
            target.close()
            for old in sorted(glob.glob(os.path.join(BACKUPS, "frahang-*.db")))[:-KEEP_BACKUPS]:
                os.remove(old)

    def needs_server_dates(self):
        return self.meta("dates_loaded") != "1"

    def set_server_dates(self, rows):
        """created_at, is_checked, is_wrong: их нет в assets, берём с сервера при первом запуске."""
        with self.lock:
            self.db.executemany("update words set created_at=:created_at, is_checked=:is_checked, is_wrong=:is_wrong where id=:id",
                                rows)
            self.set_meta("dates_loaded", "1")
            self.db.commit()

    # ── Чтение ────────────────────────────────────────────────────────────────
    def row(self, row_id):
        r = self.db.execute(f"select {', '.join(COLUMNS)} from words where id=?", (row_id,)).fetchone()
        return dict(r) if r else None

    @staticmethod
    def to_ui(row):
        out = dict(row)
        for f in FIELDS:
            if f in ARRAYS:
                out[f] = json.loads(row[f]) if row.get(f) else []
        out["issues"] = spell.check_row(row)
        return out

    def duplicates(self):
        """Повторы: {id: ключ группы}. english — тот же английский перевод в нескольких строках.
        persian — основное слово этой строки есть в другой строке основным словом или синонимом (арабица, без пробелов;
        у строк без арабицы — латиница). Считается заново, только когда база изменилась."""
        with self.lock:
            stamp = self.db.total_changes
            if getattr(self, "_dups", None) and self._dups[0] == stamp:
                return self._dups[1]
            def key_fa(s):
                return re.sub(r"[\s\u200c\u200d]+", "", normalize(s))
            def items(v):
                try:
                    return json.loads(v) if v else []
                except ValueError:
                    return []
            english, main, syn = {}, {}, {}
            for r in self.db.execute("select id, english, persian_fa, persian_la, synonyms_per_fa, synonyms_per_la, "
                                     "synonyms_non_persian_fa, synonyms_non_persian_la from words"):
                e = normalize(r["english"])
                if e:
                    english.setdefault(e, set()).add(r["id"])
                k = ("fa:" + key_fa(r["persian_fa"])) if r["persian_fa"] else ("la:" + normalize(r["persian_la"])) if r["persian_la"] else None
                if k and len(k) > 3:
                    main.setdefault(k, set()).add(r["id"])
                for fa_col, la_col in (("synonyms_per_fa", "synonyms_per_la"), ("synonyms_non_persian_fa", "synonyms_non_persian_la")):
                    for v in items(r[fa_col]):
                        syn.setdefault("fa:" + key_fa(v), set()).add(r["id"])
                    for v in items(r[la_col]):
                        syn.setdefault("la:" + normalize(v), set()).add(r["id"])
            out = {"english": {}, "persian": {}, "main": {}}
            for k, ids in english.items():
                if len(ids) > 1:
                    for i in ids:
                        out["english"][i] = "en:" + k
            for k, ids in main.items():
                if len(ids) > 1:
                    for i in ids:
                        out["main"][i] = k
                members = ids | syn.get(k, set())
                if len(members) > 1:
                    for i in members:
                        out["persian"].setdefault(i, k)
            self._dups = (stamp, out)
            return out

    def _dup_table(self, kind):
        """Временная таблица повторов для фильтра: id и ключ группы (по нему строки встают рядом)."""
        d = self.duplicates()
        rows = {}
        for k in (("english", "persian") if kind == "any" else (kind,)):
            for i, g in d[k].items():
                rows.setdefault(i, g)
        self.db.execute("create temp table if not exists dup_view (id integer primary key, gkey text)")
        self.db.execute("delete from dup_view")
        self.db.executemany("insert into dup_view values (?, ?)", rows.items())

    def _where(self, spec):
        where, args = [], []
        q = (spec.get("q") or "").strip()
        mode = spec.get("mode") or "all"
        order = None
        if q and mode == "id":
            ids, ranges = [], []
            for tok in re.split(r"[\s,;]+", q):
                m = re.fullmatch(r"(-?\d+)(?:\.\.|–|-)(\d+)", tok)
                if m:
                    ranges.append((int(m.group(1)), int(m.group(2))))
                elif re.fullmatch(r"-?\d+", tok):
                    ids.append(int(tok))
            parts = [f"id in ({','.join(str(i) for i in ids)})"] if ids else []
            parts += [f"id between {a} and {b}" for a, b in ranges]
            where.append("(" + (" or ".join(parts) or "0") + ")")
        elif q:
            n = normalize(q).replace("|", " ")
            e = n.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            hay = lambda p: f"(search_main like {p} escape '\\' or search_syn like {p} escape '\\')"
            if mode == "word":
                where.append(hay("?")); args += [f"%|{e}|%"] * 2
            elif mode == "inside":          # слово внутри фразы, но не отдельное значение
                where.append("(" + " or ".join(hay("?") for _ in range(3)) + ")")
                args += [x for p in (f"%|{e} %", f"% {e}|%", f"% {e} %") for x in (p, p)]
            elif mode == "phrase":          # фраза целиком, по границам слов
                where.append("(" + " or ".join(hay("?") for _ in range(4)) + ")")
                args += [x for p in (f"%|{e}|%", f"%|{e} %", f"% {e}|%", f"% {e} %") for x in (p, p)]
            else:                           # как поиск в приложении
                c = hay("?")
                if q.isdigit():
                    where.append(f"({c} or id = {int(q)})")
                else:
                    where.append(c)
                args += [f"%{e}%"] * 2
            # Порядок как в LocalDictionary.search: точное, начало, вхождение, синонимы
            sm = "search_main like ? escape '\\'"
            order = (f"case when {sm} then 0 when {sm} then 1 when {sm} then 2 "
                     "when search_syn like ? escape '\\' then 3 else 4 end, length(persian_la), id",
                     [f"%|{e}|%", f"%|{e}%", f"%{e}%", f"%|{e}|%"])
        for c in spec.get("conditions") or []:
            col, op = c.get("column"), c.get("op")
            if col not in COLUMNS or op not in ("contains", "equals", "starts", "ends", "regex", "empty", "notempty"):
                continue
            if col in ("id", "is_checked", "is_wrong"):
                where.append(f"cond(cast({col} as text), ?, ?, 1)")
            else:
                where.append(f"cond({col}, ?, ?, ?)")
            args += [op, c.get("value") or ""] + ([] if col in ("id", "is_checked", "is_wrong") else [1 if c.get("exact") else 0])
        f = spec.get("filter") or {}
        for col in f.get("empty") or []:
            if col in COLUMNS:
                where.append(f"{col} is null")
        for col in f.get("filled") or []:
            if col in COLUMNS:
                where.append(f"{col} is not null")
        if f.get("no_translation"):
            where.append("english is null and russian is null")
        if f.get("no_arabic"):
            where.append("persian_fa is null")
        if f.get("hidden") == "only":
            where.append("trim(coalesce(persian_fa,''))='' and trim(coalesce(english,''))='' and trim(coalesce(russian,''))=''")
        elif f.get("hidden") == "without":
            where.append("(trim(coalesce(persian_fa,''))<>'' or trim(coalesce(english,''))<>'' or trim(coalesce(russian,''))<>'')")
        if f.get("created_from"):
            where.append("substr(created_at,1,10) >= ?"); args.append(f["created_from"])
        if f.get("created_to"):
            where.append("substr(created_at,1,10) <= ?"); args.append(f["created_to"])
        if f.get("issues") == "errors":
            where.append("err > 0")
        elif f.get("issues") == "warnings":
            where.append("warn > 0")
        elif f.get("issues") == "any":
            where.append("(err > 0 or warn > 0)")
        if f.get("is_checked"):
            where.append("is_checked = 1")
        if f.get("is_wrong"):
            where.append("is_wrong = 1")
        if f.get("dups") in ("any", "english", "persian", "main"):
            self._dup_table(f["dups"])
            where.append("id in (select id from dup_view)")
            if not order:
                order = ("(select gkey from dup_view d where d.id = words.id), id", [])
        if f.get("changed") == "new":
            where.append("id < 0")
        elif f.get("changed") == "any":
            where.append("(id < 0 or id in (select id from base))")
        return " and ".join(where) or "1", args, order

    def query(self, spec):
        with self.lock:
            where, args, order = self._where(spec)
            total = self.db.execute(f"select count(*) from words where {where}", args).fetchone()[0]
            sort = spec.get("sort")
            desc = "desc" if spec.get("desc") else "asc"
            order_args = []
            if sort in COLUMNS:
                # Пустые значения всегда внизу
                order_sql = f"{sort} is null, {sort} {desc}, id"
            elif order:
                order_sql, order_args = order
            else:
                order_sql = "id"
            limit, offset = int(spec.get("limit", 100)), int(spec.get("offset", 0))
            rows = self.db.execute(
                f"select {', '.join(COLUMNS)} from words where {where} order by {order_sql} limit {limit} offset {offset}",
                args + order_args).fetchall()
            touched = {r[0] for r in self.db.execute("select id from base")}
            return {"total": total, "rows": [dict(self.to_ui(dict(r)), touched=r["id"] < 0 or r["id"] in touched) for r in rows]}

    def find_same(self, la=None, fa=None, limit=12):
        """Строки, где это слово уже есть: основное значение или синоним."""
        found, seen = [], set()
        with self.lock:
            for text, main_col, syn_cols in ((la, "persian_la", ("synonyms_per_la", "synonyms_non_persian_la")),
                                             (fa, "persian_fa", ("synonyms_per_fa", "synonyms_non_persian_fa"))):
                n = normalize(text)
                if not n:
                    continue
                e = n.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                like = f"%|{e}|%"
                rows = self.db.execute(
                    f"select {', '.join(COLUMNS)} from words where search_main like ? escape '\\' or search_syn like ? escape '\\'",
                    (like, like)).fetchall()
                for r in rows:
                    r = dict(r)
                    if r["id"] in seen:
                        continue
                    where = None
                    if normalize(r[main_col]) == n:
                        where = "main"
                    else:
                        for c in syn_cols:
                            if any(normalize(v) == n for v in spell.cell_items(r, c)):
                                where = "synonym"
                    if not where:
                        continue
                    exact = r[main_col] == text or any(text in spell.cell_items(r, c) for c in syn_cols)
                    seen.add(r["id"])
                    found.append({"id": r["id"], "where": where, "exact": exact, "persian_la": r["persian_la"],
                                  "persian_fa": r["persian_fa"], "english": r["english"], "russian": r["russian"],
                                  "synonyms_per_la": spell.cell_items(r, "synonyms_per_la")})
        found.sort(key=lambda x: (not x["exact"], x["where"] != "main", x["id"]))
        return found[:limit]

    # ── Запись. Всё проходит через _write, чтобы работали отмена и журнал ──────
    def _store_row(self, row):
        """row: id + поля в виде хранения. None в полях = NULL."""
        d = {c: row.get(c) for c in COLUMNS}
        d["search_main"], d["search_syn"] = pack(d, MAIN), pack(d, SYNONYMS)
        d["err"], d["warn"] = spell.counts(spell.check_row(d))
        names = list(d)
        self.db.execute(f"insert or replace into words ({', '.join(names)}) values ({', '.join(':' + n for n in names)})", d)

    def _touch_base(self, row_id):
        if row_id > 0 and not self.db.execute("select 1 from base where id=?", (row_id,)).fetchone():
            cur = self.row(row_id)
            if cur:
                self.db.execute("insert into base values (?, ?)", (row_id, json.dumps(cur, ensure_ascii=False)))

    def _begin_action(self, label):
        # Новое действие отменяет возможность «вернуть» отменённые
        self.db.execute("delete from history where action_id in (select id from actions where undone=1)")
        self.db.execute("delete from actions where undone=1")
        return self.db.execute("insert into actions (ts, label) values (?, ?)", (now(), label)).lastrowid

    def _log(self, action, row_id, before, after):
        dump = lambda r: None if r is None else json.dumps(r, ensure_ascii=False)
        self.db.execute("insert into history values (?, ?, ?, ?)", (action, row_id, dump(before), dump(after)))

    def _update(self, action, row_id, fields):
        cur = self.row(row_id)
        if cur is None:
            raise KeyError(row_id)
        new = dict(cur)
        for k, v in fields.items():
            if k in FIELDS and k not in TG_OF:
                new[k] = clean_value(k, v)
        derive_tg(new, cur, fields)
        if new == cur:
            return cur
        self._touch_base(row_id)
        self._store_row(new)
        self._log(action, row_id, cur, new)
        return new

    def _insert(self, action, fields):
        new_id = int(self.meta("next_new_id", "-1"))
        self.set_meta("next_new_id", new_id - 1)
        row = {c: None for c in COLUMNS}
        row["id"], row["created_at"] = new_id, now()
        for k, v in fields.items():
            if k in FIELDS and k not in TG_OF:
                row[k] = clean_value(k, v)
        derive_tg(row, {}, fields)
        self._store_row(row)
        self._log(action, new_id, None, row)
        return row

    def update_row(self, row_id, fields, label="Правка"):
        with self.lock, self.db:
            a = self._begin_action(f"{label} {row_id}")
            return self._update(a, row_id, fields)

    def insert_rows(self, items, label="Добавление"):
        with self.lock, self.db:
            a = self._begin_action(f"{label}: {len(items)}")
            return [self._insert(a, f) for f in items]

    def delete_rows(self, ids):
        with self.lock, self.db:
            a = self._begin_action(f"Удаление: {len(ids)}")
            for i in ids:
                cur = self.row(i)
                if cur:
                    self._touch_base(i)
                    self.db.execute("delete from words where id=?", (i,))
                    self._log(a, i, cur, None)

    def merge_rows(self, keep_id, fields, delete_ids, label):
        """Объединение одним действием: одна кнопка «Отмена» возвращает и правку, и удалённые строки."""
        with self.lock, self.db:
            a = self._begin_action(label)
            row = self._update(a, keep_id, fields) if fields else self.row(keep_id)
            for i in delete_ids:
                cur = self.row(i)
                if cur:
                    self._touch_base(i)
                    self.db.execute("delete from words where id=?", (i,))
                    self._log(a, i, cur, None)
            return row

    def apply_batch(self, new_rows, updates, label):
        """Подтверждение окна «Добавить»: новые строки и дополнения к существующим одним действием."""
        with self.lock, self.db:
            a = self._begin_action(label)
            out = [self._insert(a, f) for f in new_rows]
            for row_id, fields in updates:
                self._update(a, row_id, fields)
            return out

    def _replay(self, action_id, column):
        rows = self.db.execute(f"select row_id, {column} from history where action_id=? order by rowid {'desc' if column == 'before' else 'asc'}",
                               (action_id,)).fetchall()
        for row_id, data in rows:
            self._touch_base(row_id)
            if data is None:
                self.db.execute("delete from words where id=?", (row_id,))
            else:
                self._store_row(json.loads(data))

    def undo(self):
        with self.lock, self.db:
            a = self.db.execute("select id, label from actions where undone=0 order by id desc limit 1").fetchone()
            if not a:
                return None
            self._replay(a["id"], "before")
            self.db.execute("update actions set undone=1 where id=?", (a["id"],))
            return a["label"]

    def redo(self):
        with self.lock, self.db:
            a = self.db.execute("select id, label from actions where undone=1 order by id asc limit 1").fetchone()
            if not a:
                return None
            self._replay(a["id"], "after")
            self.db.execute("update actions set undone=0 where id=?", (a["id"],))
            return a["label"]

    def undo_state(self):
        u = self.db.execute("select label from actions where undone=0 order by id desc limit 1").fetchone()
        r = self.db.execute("select label from actions where undone=1 order by id asc limit 1").fetchone()
        return {"undo": u[0] if u else None, "redo": r[0] if r else None}

    # ── Что уйдёт на сервер ───────────────────────────────────────────────────
    def pending(self):
        """Список изменений: разница между текущим состоянием и тем, что на сервере."""
        with self.lock:
            out, stale = [], []
            for r in self.db.execute(f"select {', '.join(COLUMNS)} from words where id < 0 order by id desc").fetchall():
                r = dict(r)
                filled = {f: r[f] for f in FIELDS if r[f] is not None}
                out.append({"id": r["id"], "kind": "insert", "empty": not filled, "persian_la": r["persian_la"],
                            "persian_fa": r["persian_fa"], "issues": spell.check_row(r),
                            "changes": [self._change(f, None, r[f]) for f in filled]})
            for b in self.db.execute("select id, json from base order by id").fetchall():
                old, cur = json.loads(b["json"]), self.row(b["id"])
                if cur is None:
                    out.append({"id": b["id"], "kind": "delete", "persian_la": old["persian_la"], "persian_fa": old["persian_fa"],
                                "english": old["english"], "russian": old["russian"], "changes": []})
                    continue
                ch = [self._change(f, old.get(f), cur[f]) for f in FIELDS if old.get(f) != cur[f]]
                if ch:
                    out.append({"id": b["id"], "kind": "update", "persian_la": cur["persian_la"], "persian_fa": cur["persian_fa"],
                                "issues": spell.check_row(cur), "changes": ch})
                else:
                    stale.append(b["id"])
            return out

    @staticmethod
    def _change(col, old, new):
        val = lambda v: json.loads(v) if (v and col in ARRAYS) else v
        return {"column": col, "old": val(old), "new": val(new)}

    def pending_count(self):
        return len([p for p in self.pending() if not p.get("empty")])

    def revert(self, row_id):
        """Убрать строку из загрузки: вернуть как на сервере. Можно отменить."""
        with self.lock, self.db:
            a = self._begin_action(f"Возврат строки {row_id}")
            cur = self.row(row_id)
            if row_id < 0:
                self.db.execute("delete from words where id=?", (row_id,))
                self._log(a, row_id, cur, None)
                return
            b = self.db.execute("select json from base where id=?", (row_id,)).fetchone()
            if b:
                old = json.loads(b["json"])
                self._store_row(old)
                self._log(a, row_id, cur, old)

    def base_row(self, row_id):
        b = self.db.execute("select json from base where id=?", (row_id,)).fetchone()
        return json.loads(b["json"]) if b else None

    def set_base_fields(self, row_id, server_row):
        """Сервер изменился, автор решил оставить свою правку: считаем от нового состояния сервера."""
        with self.lock, self.db:
            b = self.base_row(row_id)
            if b:
                for f in FIELDS:
                    b[f] = server_row.get(f)
                self.db.execute("update base set json=? where id=?", (json.dumps(b, ensure_ascii=False), row_id))

    def take_server(self, row_id, server_row):
        """Сервер изменился, автор взял его версию."""
        with self.lock, self.db:
            cur = self.row(row_id) or {c: None for c in COLUMNS}
            cur["id"] = row_id
            for f in FIELDS:
                cur[f] = server_row.get(f)
            self._store_row(cur)
            self.db.execute("delete from base where id=?", (row_id,))

    def mark_uploaded_update(self, row_id):
        with self.lock, self.db:
            self.db.execute("delete from base where id=?", (row_id,))

    def mark_uploaded_delete(self, row_id):
        """Строки больше нет и на сервере: её удаление уже не отменить, иначе локальная база разойдётся с сервером."""
        with self.lock, self.db:
            self.db.execute("delete from base where id=?", (row_id,))
            self.db.execute("delete from history where row_id=?", (row_id,))
            self.db.execute("delete from actions where id not in (select action_id from history)")

    def mark_uploaded_insert(self, old_id, new_id, created_at):
        """Новая строка получила настоящий id: меняем его и в истории."""
        with self.lock, self.db:
            cur = self.row(old_id)
            self.db.execute("delete from words where id=?", (old_id,))
            cur["id"], cur["created_at"] = new_id, created_at or cur["created_at"]
            self._store_row(cur)
            for hist in self.db.execute("select rowid, before, after from history where row_id=?", (old_id,)).fetchall():
                remap = []
                for data in (hist["before"], hist["after"]):
                    if data:
                        d = json.loads(data); d["id"] = new_id
                        data = json.dumps(d, ensure_ascii=False)
                    remap.append(data)
                self.db.execute("update history set row_id=?, before=?, after=? where rowid=?", (new_id, remap[0], remap[1], hist["rowid"]))

    def log_upload(self, row_id, kind, ok, detail=""):
        with self.lock, self.db:
            self.db.execute("insert into upload_log values (?, ?, ?, ?, ?)", (now(), row_id, kind, int(ok), detail))

    def stats(self):
        with self.lock:
            r = self.db.execute("""select count(*) n, sum(err>0) e, sum(warn>0) w, sum(persian_la is null) nola,
                                 sum(persian_fa is null) nofa, sum(english is null and russian is null) notr from words""").fetchone()
            return dict(r)


# ── Обзор базы ─────────────────────────────────────────────────────────────────
# Секторы радара: столбцы собраны в 8 групп, как на макете
RADAR_GROUPS = [
    ("persian_la", ["persian_la"]), ("persian_fa", ["persian_fa"]), ("persian_tg", ["persian_tg"]),
    ("english", ["english", "synonyms_en"]), ("russian", ["russian", "synonyms_ru"]), ("german", ["german", "synonyms_de"]),
    ("synonyms", ["synonyms_per_la", "synonyms_per_fa", "synonyms_per_tg", "synonyms_non_persian_la", "synonyms_non_persian_fa", "synonyms_non_persian_tg"]),
    ("examples", ["examples_per_la", "examples_per_fa", "examples_per_tg", "examples_en", "examples_ru"]),
]
GROUP_OF = {c: g for g, cols in RADAR_GROUPS for c in cols}
FILL_COLUMNS = ["persian_la", "persian_fa", "persian_tg", "english", "russian", "german", "synonyms_per_la", "synonyms_non_persian_la",
                "synonyms_en", "synonyms_ru", "synonyms_de", "examples_per_la", "examples_en", "examples_ru"]
RADAR_RINGS = 8


def _overview(self):
    """Всё для окна «Обзор базы». Тяжёлая часть кэшируется, пока в базе ничего не менялось."""
    with self.lock:
        version = tuple(self.db.execute("select coalesce(max(id), 0), coalesce(sum(undone), 0) from actions").fetchone())
        cached = getattr(self, "_ov_cache", None)
        if cached and cached[0] == version:
            out = dict(cached[1])
        else:
            out = self._overview_heavy()
            self._ov_cache = (version, out)
            out = dict(out)
        out["pending"] = self.pending_count()
        out["recent"] = [dict(r) for r in self.db.execute(
            "select ts, label, undone from actions order by id desc limit 10")]
        return out


def _overview_heavy(self):
    q = lambda sql: self.db.execute(sql).fetchone()[0]
    filled = lambda c: f"({c} is not null and {c} <> '' and {c} <> '[]')"
    total = q("select count(*) from words")
    out = {
        "rows": total,
        "phrases": q("select count(*) from words where persian_la like '% %'"),
        "with_fa": q(f"select count(*) from words where {filled('persian_fa')}"),
        "no_translation": q("select count(*) from words where coalesce(english,'')='' and coalesce(russian,'')='' and coalesce(german,'')=''"),
        "new_rows": q("select count(*) from words where id < 0"),
        "err_rows": q("select count(*) from words where err > 0"), "warn_rows": q("select count(*) from words where warn > 0"),
        "err": q("select coalesce(sum(err), 0) from words"), "warn": q("select coalesce(sum(warn), 0) from words"),
        "fill": [{"column": c, "n": q(f"select count(*) from words where {filled(c)}")} for c in FILL_COLUMNS],
    }
    # Доли столбцов: у списков каждое значение считается отдельно
    def values(c):
        if c not in ARRAYS:
            return q(f"select count(*) from words where {filled(c)}")
        return q(f"select coalesce(sum(json_array_length({c})), 0) from words where json_valid({c})")
    out["columns"] = [{"column": c, "rows": q(f"select count(*) from words where {filled(c)}"), "values": values(c)} for c in FIELDS]
    # Другие разрезы. hist: {значение: сколько строк}
    def hist(expr, where="1"):
        return {str(k): n for k, n in self.db.execute(f"select {expr} k, count(*) from words where {where} group by k")}
    main = ["persian_la", "persian_fa", "persian_tg", "english", "russian", "german"]
    out["row_fill"] = hist("+".join(filled(c) for c in main))
    la = "trim(persian_la)"
    out["word_count"] = hist(f"min(5, length({la}) - length(replace({la}, ' ', '')) + 1)", filled("persian_la"))
    syn = "coalesce(json_array_length(synonyms_per_la), 0) + coalesce(json_array_length(synonyms_non_persian_la), 0)"
    out["synonym_count"] = hist(f"case when {syn} = 0 then '0' when {syn} = 1 then '1' when {syn} <= 3 then '2–3' when {syn} <= 6 then '4–6' else '7+' end")
    # Радар: сектор — группа столбцов, кольцо — место строки среди всех id (центр — первые строки)
    ids = [r[0] for r in self.db.execute("select id from words where id > 0 order by id")]
    import bisect
    def ring(i):
        if i < 0:
            return RADAR_RINGS - 1                   # новые строки, ещё не на сервере: внешнее кольцо
        return min(RADAR_RINGS - 1, bisect.bisect_left(ids, i) * RADAR_RINGS // max(1, len(ids)))
    buckets, kinds = {}, {}
    for r in self.db.execute("select * from words where err > 0 or warn > 0"):
        row = dict(r)
        for col, items in spell.check_row(row).items():
            for it in items:
                if it["level"] == "hint":
                    continue
                lvl = it["level"]
                key = (GROUP_OF.get(col, "examples"), ring(row["id"]), lvl)
                b = buckets.setdefault(key, {"group": key[0], "ring": key[1], "level": lvl, "n": 0, "ids": [], "columns": {}, "first": None})
                b["n"] += 1
                b["columns"][col] = b["columns"].get(col, 0) + 1
                if row["id"] not in b["ids"] and len(b["ids"]) < 300:
                    b["ids"].append(row["id"])
                if b["first"] is None:
                    b["first"] = {"id": row["id"], "word": row.get("persian_la") or row.get("persian_fa") or "", "msg": it["msg"]}
                head = it["msg"].split(":")[0][:60]
                k = kinds.setdefault((head, col, lvl), {"msg": head, "column": col, "level": lvl, "n": 0, "ids": []})
                k["n"] += 1
                if row["id"] not in k["ids"] and len(k["ids"]) < 300:
                    k["ids"].append(row["id"])
    out["radar"] = {"groups": [g for g, _ in RADAR_GROUPS], "rings": RADAR_RINGS, "points": list(buckets.values())}
    out["kinds"] = sorted(kinds.values(), key=lambda k: (k["level"] != "error", -k["n"]))
    return out


Store.overview = _overview
Store._overview_heavy = _overview_heavy
