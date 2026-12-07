#!/usr/bin/env python3
"""Проверка миграции 20261106000007_roles.sql на временном Postgres, настоящий Supabase не трогается.

Нужен venv с pgserver и psycopg:  python3 -m venv v && v/bin/pip install pgserver "psycopg[binary]"
Запуск:  v/bin/python supabase/tests/test_roles.py
"""
import json, os, sys, tempfile, uuid

import pgserver, psycopg

HERE = os.path.dirname(os.path.abspath(__file__))
MIGRATION = os.path.join(HERE, "..", "migrations", "20261106000007_roles.sql")
STATS = os.path.join(HERE, "..", "migrations", "20261106000008_owner_stats.sql")

# Самое нужное от Supabase: роли API, auth.users, auth.uid() из JWT, словарь и профили
STUB = """
create role anon nologin; create role authenticated nologin; create role service_role nologin bypassrls;
create schema auth;
create table auth.users (id uuid primary key, email text, created_at timestamptz default now(), raw_user_meta_data jsonb);
create function auth.uid() returns uuid language sql stable as
  $$ select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid $$;
grant usage on schema auth to anon, authenticated, service_role;
grant execute on function auth.uid() to anon, authenticated, service_role;
create table public.dictionary (id bigint primary key, persian_la text, persian_fa text, persian_tg text,
  english text, russian text, german text, synonyms_per_la text[], synonyms_per_fa text[], synonyms_per_tg text[],
  synonyms_non_persian_la text[], synonyms_non_persian_fa text[], synonyms_non_persian_tg text[],
  synonyms_en text[], synonyms_ru text[], synonyms_de text[], examples_per_la text[], examples_per_fa text[],
  examples_per_tg text[], examples_en text[], examples_ru text[], created_at timestamptz default now(),
  updated_at timestamptz, is_checked boolean, is_wrong boolean);
create table public.profiles (id uuid primary key references auth.users(id) on delete cascade, username text);
create schema storage; create table storage.objects (id serial, metadata jsonb);
create table public.favorites (user_id uuid, word_id bigint);
create table public.dictionary_backup (id bigint);
grant usage on schema public to anon, authenticated, service_role;
alter default privileges in schema public grant all on tables to anon, authenticated, service_role;
alter default privileges in schema public grant all on functions to anon, authenticated, service_role;
grant select on public.dictionary to anon, authenticated;
grant all on public.dictionary, public.profiles to service_role;
insert into public.dictionary (id, persian_la, persian_fa, english, russian, synonyms_per_la, synonyms_per_fa)
values (1, 'dúst', 'دوست', 'friend', 'друг', '{yâr}', '{یار}'), (2, 'xâná', 'خانه', 'house', 'дом', null, null);
"""

ok = fail = 0


def check(name, cond):
    global ok, fail
    if cond:
        ok += 1
    else:
        fail += 1
        print("НЕ ПРОШЛО:", name)


def main():
    tmp = tempfile.mkdtemp()
    srv = pgserver.get_server(tmp, cleanup_mode="stop")
    admin = psycopg.connect(srv.get_uri(), autocommit=True)
    admin.execute(STUB)
    admin.execute(open(MIGRATION, encoding="utf-8").read())
    admin.execute(open(MIGRATION, encoding="utf-8").read())   # повторное применение не ломается
    admin.execute(open(STATS, encoding="utf-8").read())
    admin.execute(open(STATS, encoding="utf-8").read())

    users = {}
    for name in ["owner", "u1", "u2", "sa", "a1"] + [f"x{i}" for i in range(25)]:
        uid = str(uuid.uuid4())
        users[name] = uid
        admin.execute("insert into auth.users (id, email) values (%s, %s)", (uid, f"{name}@test"))
        admin.execute("insert into public.profiles (id, username) values (%s, %s)", (uid, name))

    def call(who, sql, *args):
        """Вызов от имени пользователя приложения (authenticated) или владельца (service_role). (результат, ошибка)"""
        with psycopg.connect(srv.get_uri(), autocommit=False) as c:
            if who == "service":
                c.execute("set role service_role")
            elif who == "anon":
                c.execute("set role anon")
            else:
                c.execute("select set_config('request.jwt.claim.sub', %s, false)", (users[who],))
                c.execute("set role authenticated")
            try:
                cur = c.execute(sql, args)
                rows = cur.fetchall() if cur.description else []
                c.commit()
                return rows, None
            except psycopg.Error as e:
                c.rollback()
                return None, (e.diag.message_primary or str(e))

    # ── Права на таблицы ─────────────────────────────────────────────────
    _, e = call("u1", "insert into public.user_roles (user_id, role) values (auth.uid(), 'superadmin')")
    check("нельзя выдать себе роль", e is not None)
    _, e = call("u1", "insert into public.contributions (user_id, author_role, kind) values (auth.uid(), 'user', 'report')")
    check("нельзя писать в очередь напрямую", e is not None)
    _, e = call("u1", "select * from public.action_log")
    check("журнал закрыт", e is not None)
    _, e = call("anon", "select public.my_status()")
    check("гость не вызывает функции", e is not None)
    _, e = call("u1", "select public.owner_set_role(auth.uid(), 'superadmin')")
    check("пользователь не вызывает функции владельца", e is not None)
    _, e = call("u1", "select private.spend(auth.uid(), 'user')")
    check("служебные функции закрыты", e is not None)
    _, e = call("u1", "update public.dictionary set russian = 'x' where id = 1")
    check("словарь не правится из приложения", e is not None)

    r, e = call("u1", "select public.my_status()")
    st = r[0][0]
    check("статус пользователя", e is None and st["role"] == "user" and st["limit"] == 20 and st["left"] == 20)

    # ── Обращения ────────────────────────────────────────────────────────
    _, e = call("u1", "select public.submit_report(1, 'other', '  ')")
    check("при «другое» нужен комментарий", e == "comment_required")
    r, e = call("u1", "select public.submit_report(1, 'not_iranian', null)")
    check("обращение отправлено", e is None and r[0][0]["left"] == 19)
    _, e = call("u1", "select public.submit_report(1, 'not_iranian', null)")
    check("повтор того же обращения", e == "already_sent")
    _, e = call("u1", "select public.submit_report(999, 'spelling', null)")
    check("нет слова", e == "no_word")
    _, e = call("u1", "select public.submit_proposal('new', null, '{\"persian_la\":\"bâğ\"}', null)")
    check("user не предлагает слова", e == "forbidden")
    r, _ = call("u2", "select count(*) from public.contributions")
    check("чужие обращения не видны", r[0][0] == 0)
    r, _ = call("u1", "select count(*) from public.contributions")
    check("свои обращения видны", r[0][0] == 1)

    # Лимит 20 в сутки
    topics = ["not_iranian", "iranian", "translation", "spelling", "example", "duplicate", "other"]
    sent = [call("u2", "select public.submit_report(%s, %s, 'тест')", w, t)[1] for w in (1, 2) for t in topics]
    check("14 разных обращений", sent == [None] * 14)
    admin.execute("update public.daily_actions set n = 19 where user_id = %s", (users["u2"],))
    r, e = call("u2", "select public.submit_report(2, 'other', 'ещё')")
    check("20-е действие проходит", e == "already_sent")   # такое уже есть: действие не тратится
    call("service", "delete from public.contributions where user_id = %s and word_id = 2 and topic = 'other'", users["u2"])
    r, e = call("u2", "select public.submit_report(2, 'other', 'ещё')")
    check("20-е действие проходит", e is None and r[0][0]["left"] == 0)
    call("service", "delete from public.contributions where user_id = %s and word_id = 2 and topic = 'other'", users["u2"])
    _, e = call("u2", "select public.submit_report(2, 'other', 'новое')")
    check("лимит 20 в сутки", e == "limit")
    n = admin.execute("select n from public.daily_actions where user_id = %s", (users["u2"],)).fetchone()[0]
    check("отказ по лимиту не тратит действие", n == 20)

    # ── Роли ─────────────────────────────────────────────────────────────
    r, e = call("service", "select public.owner_set_role(%s, 'superadmin')", users["sa"])
    check("владелец назначает суперадмина", e is None)
    r, e = call("sa", "select public.my_status()")
    check("лимит суперадмина 500", r[0][0]["role"] == "superadmin" and r[0][0]["limit"] == 500)
    r, e = call("sa", "select public.grant_admin(%s)", users["a1"])
    check("суперадмин назначает админа", e is None and r[0][0]["admins"] == 1)
    _, e = call("a1", "select public.grant_admin(%s)", users["u1"])
    check("админ не назначает", e == "forbidden")
    _, e = call("sa", "select public.grant_admin(%s)", users["sa"])
    check("себя не назначить", e == "bad_role")
    r, e = call("a1", "select * from public.search_users('x1')")
    check("админ ищет пользователей", e is None and len(r) >= 1 and len(r[0]) == 3)
    _, e = call("u1", "select * from public.search_users('x1')")
    check("user не ищет пользователей", e == "forbidden")
    r, e = call("a1", "select * from public.search_users('%%%%%%')")
    check("знак % в поиске не находит всех", r == [])

    # Места: 20 админов
    for i in range(19):
        call("sa", "select public.grant_admin(%s)", users[f"x{i}"])
    _, e = call("sa", "select public.grant_admin(%s)", users["x19"])
    check("21-й админ не назначается", e == "seats_full")
    r, _ = call("sa", "select public.revoke_admin(%s)", users["x0"])
    check("суперадмин снимает админа", r[0][0]["admins"] == 19)
    _, e = call("sa", "select public.revoke_admin(%s)", users["sa"])
    check("суперадмина суперадмин не снимает", e == "bad_role")
    # Места: 3 суперадмина
    for name in ["x20", "x21"]:
        call("service", "select public.owner_set_role(%s, 'superadmin')", users[name])
    _, e = call("service", "select public.owner_set_role(%s, 'superadmin')", users["x22"])
    check("4-й суперадмин не назначается", e == "seats_full")

    # ── Предложения ──────────────────────────────────────────────────────
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "dúst", "persian_fa": "دوستی", "russian": "друг"}))
    check("дубликат нового слова", e == "duplicate")
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "Bâğ", "persian_fa": "باغ", "russian": "сад"}))
    check("заглавные буквы не по стандарту", e == "spelling:persian_la")
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "bāğ", "persian_fa": "باغ", "russian": "сад"}))
    check("буква не из алфавита", e == "spelling:persian_la")
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "bâğ", "persian_fa": "bag", "russian": "сад"}))
    check("латиница в арабице", e == "spelling:persian_fa")
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "bâğ", "persian_fa": "باغ", "russian": "сад", "id": 5}))
    check("чужой столбец", e == "bad_fields")
    _, e = call("a1", "select public.submit_proposal('new', null, %s, null)", json.dumps({"persian_la": "bâğ", "persian_fa": "باغ"}))
    check("нужен перевод", e == "missing_fields")
    r, e = call("a1", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": " bâğ ", "persian_fa": "باغ", "russian": "сад", "synonyms_ru": ["огород", ""]}))
    check(f"новое слово принято {e} {r}", e is None and r[0][0]["left"] < 100)
    _, e = call("sa", "select public.submit_proposal('new', null, %s, null)",
                json.dumps({"persian_la": "bâğ", "persian_fa": "باغ", "english": "garden"}))
    check("дубликат среди ожидающих", e == "duplicate")
    row = admin.execute("select fields from public.contributions where kind = 'new'").fetchone()[0]
    check("пробелы убраны, пустые значения выброшены", row["persian_la"] == "bâğ" and row["synonyms_ru"] == ["огород"])

    _, e = call("a1", "select public.submit_proposal('edit', 1, %s, null)", json.dumps({"russian": "друг"}))
    check("правка без изменений", e == "no_change")
    _, e = call("a1", "select public.submit_proposal('edit', 1, %s, null)", json.dumps({"persian_la": "xâná"}))
    check("правка в дубликат", e == "duplicate")
    r, e = call("a1", "select public.submit_proposal('edit', 1, %s, 'шире')", json.dumps({"russian": "друг, приятель", "english": "friend"}))
    check("правка принята", e is None)
    row = admin.execute("select fields, before from public.contributions where kind = 'edit'").fetchone()
    check("в правке только изменённое и прежнее значение", row[0] == {"russian": "друг, приятель"} and row[1] == {"russian": "друг"})
    _, e = call("a1", "select public.submit_proposal('delete', 2, null, 'дубль')")
    check("админ не удаляет", e == "forbidden")
    _, e = call("sa", "select public.submit_proposal('delete', 2, null, null)")
    check("удаление с причиной", e == "comment_required")
    _, e = call("sa", "select public.submit_proposal('delete', 2, null, 'дубль')")
    check("суперадмин предлагает удаление", e is None)

    # ── Заявки на роль ───────────────────────────────────────────────────
    _, e = call("u1", "select public.submit_role_request('admin', 'И', 'учитель', 'native', 'коротко', null)")
    check("короткая заявка", e == "bad_request")
    r, e = call("u1", "select public.submit_role_request('admin', 'Иван Иванов', 'учитель', 'native', %s, '@ivan')",
                "Хочу помогать словарю, знаю персидский с детства и преподаю.")
    check("заявка отправлена", e is None)
    _, e = call("u1", "select public.submit_role_request('admin', 'Иван Иванов', 'учитель', 'native', %s, null)", "x" * 40)
    check("вторая заявка", e == "already_sent")
    _, e = call("sa", "select public.submit_role_request('superadmin', 'Сара', 'переводчик', 'native', %s, null)", "x" * 40)
    check("суперадмин не просит роль", e == "bad_role")
    r, _ = call("u1", "select public.my_status()")
    check("статус видит заявку", r[0][0]["request"]["wanted_role"] == "admin")

    # ── Решения владельца ────────────────────────────────────────────────
    cid = admin.execute("select id from public.contributions where kind = 'report' and user_id = %s", (users["u1"],)).fetchone()[0]
    r, e = call("service", "select public.owner_decide_contribution(%s, 'approved', 'спасибо')", cid)
    check("владелец подтверждает", e is None and r[0][0]["topic"] == "not_iranian")
    _, e = call("service", "select public.owner_decide_contribution(%s, 'approved', null)", cid)
    check("решённое ушло из очереди", e == "not_found")
    r, _ = call("u1", "select body from public.notifications")
    check("уведомление о решении", len(r) == 1 and "dúst" in r[0][0] and "принято" in r[0][0])
    call("u1", "select public.mark_notifications_read()")
    r, _ = call("u1", "select public.my_status()")
    check("уведомления прочитаны", r[0][0]["unread"] == 0)
    rid = admin.execute("select id from public.role_requests").fetchone()[0]
    r, e = call("service", "select public.owner_decide_role_request(%s, true, null)", rid)
    check("заявка одобрена", e is None)
    r, _ = call("u1", "select public.my_status()")
    check("роль после одобрения", r[0][0]["role"] == "admin" and r[0][0]["request"] is None)
    check("контакт удалён вместе с заявкой", admin.execute("select count(*) from public.role_requests").fetchone()[0] == 0)
    log = admin.execute("select actor_role, action, summary from public.action_log order by id").fetchall()
    check("журнал ведётся", any(a == "decide_report" for _, a, _ in log) and any(a == "grant_admin" for _, a, _ in log))
    r, e = call("service", "select * from public.owner_users('u1')")
    check("владелец видит пользователей", e is None and r[0][3] == "admin")

    # ── 000008: статистика владельца и «/» в примерах ─────────────────────
    r, e = call("service", "select public.owner_stats()")
    st = r[0][0] if r else {}
    check("владелец видит статистику сервера", e is None and st["rows"] == 2 and st["db_bytes"] > 0 and st["admins"] >= 1)
    check("копии в статистике", any(b["name"] == "dictionary_backup" for b in st["backups"]))
    _, e = call("sa", "select public.owner_stats()")
    check("суперадмин статистику сервера не видит", e is not None)
    r, e = call("sa", "select public.submit_proposal('edit', 1, %s, null)",
                json.dumps({"examples_per_fa": ["چو دانا تو را دشمن جان بود / به از دوست مردی که نادان بود"]}))
    check("«/» в примерах принимается", e is None)

    print(f"Проверок: {ok + fail}, прошло {ok}, не прошло {fail}")
    srv.cleanup()
    sys.exit(1 if fail else 0)


if __name__ == "__main__":
    main()
