#!/usr/bin/env python3
"""Проверка миграции 20261113000010_superadmin_history_profile.sql на временном Postgres, настоящий Supabase не трогается.

Нужен venv с pgserver и psycopg (как для test_roles.py).  Запуск:  v/bin/python supabase/tests/test_superadmin.py
"""
import os, sys, tempfile, uuid

import pgserver, psycopg

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from test_roles import STUB  # noqa: E402

MIG = os.path.join(HERE, "..", "migrations")
FILES = ["20261106000007_roles.sql", "20261106000008_owner_stats.sql", "20261113000009_points_tasks.sql",
         "20261113000010_superadmin_history_profile.sql"]
ok = fail = 0


def check(name, cond):
    global ok, fail
    if cond:
        ok += 1
    else:
        fail += 1
        print("НЕ ПРОШЛО:", name)


def main():
    srv = pgserver.get_server(tempfile.mkdtemp(), cleanup_mode="stop")
    admin = psycopg.connect(srv.get_uri(), autocommit=True)
    admin.execute(STUB)
    # Профиль как в Supabase (миграция 000001) и его права
    admin.execute("""alter table public.profiles add column birth_date date, add column gender text, add column phone text,
        add column avatar_url text, add column updated_at timestamptz;
        alter table public.profiles enable row level security;
        grant select, insert, update on public.profiles to authenticated;
        create policy p_sel on public.profiles for select to authenticated using (auth.uid() = id);
        create policy p_upd on public.profiles for update to authenticated using (auth.uid() = id) with check (auth.uid() = id);""")
    users = {}
    for name in ["u1", "s1", "s2", "s3", "s4", "old_admin"]:
        users[name] = str(uuid.uuid4())
        admin.execute("insert into auth.users (id, email) values (%s, %s)", (users[name], f"{name}@test"))
        admin.execute("insert into public.profiles (id, username, avatar_url) values (%s, %s, 'https://x/p.jpg')", (users[name], name))
    for f in FILES[:3]:
        admin.execute(open(os.path.join(MIG, f), encoding="utf-8").read())
    # До новой миграции: один админ, его заявка и обращение в очереди
    admin.execute("insert into public.user_roles (user_id, role) values (%s, 'admin'), (%s, 'superadmin')", (users["old_admin"], users["s1"]))
    admin.execute("insert into public.contributions (user_id, author_role, kind, word_id, topic) values (%s, 'admin', 'report', 1, 'spelling')", (users["old_admin"],))
    for _ in range(2):      # повторное применение не ломается
        admin.execute(open(os.path.join(MIG, FILES[3]), encoding="utf-8").read())

    def call(who, sql, *args):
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

    # ── Роли ─────────────────────────────────────────────────────────────
    r = admin.execute("select role from public.user_roles where user_id = %s", (users["old_admin"],)).fetchone()
    check("роль admin снята", r is None)
    r, _ = call("old_admin", "select public.my_status()")
    check("бывший admin теперь user", r[0][0]["role"] == "user" and "admins" not in r[0][0])
    r = admin.execute("select count(*) from public.sent_history where contribution_id is not null").fetchone()[0]
    check("очередь попала в историю", r == 1)
    for fn in ("search_users('ab')", "grant_admin(gen_random_uuid())", "revoke_admin(gen_random_uuid())"):
        _, e = call("s1", f"select public.{fn}")
        check(f"{fn.split('(')[0]} удалена", e is not None and "does not exist" in e)
    _, e = call("service", "select public.owner_set_role(%s, 'admin')", users["u1"])
    check("роль admin больше не назначить", e == "bad_role")

    # ── User ничего не отправляет ────────────────────────────────────────
    new = '{"persian_la":"bâğ","persian_fa":"باغ","english":"garden"}'
    for sql in ("select public.submit_report(1, 'spelling', null)",
                f"select public.submit_proposal('new', null, '{new}'::jsonb, null)",
                "select public.submit_proposal('edit', 2, '{\"german\":\"Haus\"}'::jsonb, null)",
                "select public.submit_check(1)"):
        _, e = call("u1", sql)
        check("user не отправляет: " + sql[14:40], e == "forbidden")
    r = admin.execute("select count(*) from public.daily_actions where user_id = %s", (users["u1"],)).fetchone()[0]
    check("отказ не тратит действий", r == 0)
    _, e = call("u1", "select public.submit_role_request('admin', 'Али Валиев', 'учитель', 'native', %s, null)", "x" * 40)
    check("заявка на admin невозможна", e == "bad_role")
    r, e = call("u1", "select public.submit_role_request('superadmin', 'Али Валиев', 'учитель', 'native', %s, null)", "x" * 40)
    check("заявка на superadmin", e is None)

    # ── Superadmin и история ─────────────────────────────────────────────
    r, e = call("s1", f"select public.submit_proposal('new', null, '{new}'::jsonb, 'vajehyab.com')")
    check("superadmin предлагает слово", e is None)
    _, e = call("s1", f"select public.submit_proposal('new', null, '{new}'::jsonb, null)")
    check("то же слово второй раз", e == "already_sent")
    r, e = call("s1", "select public.submit_report(1, 'spelling', null)")
    check("обращение", e is None)
    r, e = call("s1", "select public.submit_proposal('edit', 2, '{\"german\":\"Haus\"}'::jsonb, null)")
    check("правка", e is None)
    _, e = call("s1", "select public.submit_proposal('edit', 2, '{\"german\":\"Heim\"}'::jsonb, null)")
    check("другая правка того же слова, пока первая на проверке", e == "already_sent")
    r, _ = call("s1", "select kind, status, persian_la from public.sent_history order by id")
    check("история видна", [(k, s) for k, s, _ in r] == [("new", "pending"), ("report", "pending"), ("edit", "pending")] and r[2][2] == "xâná")
    r, _ = call("u1", "select count(*) from public.sent_history")
    check("чужая история не видна", r[0][0] == 0)
    _, e = call("s1", "update public.sent_history set status = 'approved'")
    check("историю не изменить", e is not None)

    ids = {k: i for i, k in admin.execute("select id, kind from public.contributions where user_id = %s", (users["s1"],)).fetchall()}
    for kind, decision in (("new", "approved"), ("report", "rejected"), ("edit", "fixed")):
        _, e = call("service", "select public.owner_decide_contribution(%s, %s, null)", ids[kind], decision)
        check(f"решение {kind}", e is None)
    r, _ = call("s1", "select kind, status, decided_at is not null from public.sent_history order by id")
    check("история после решения", [tuple(x) for x in r] == [("new", "approved", True), ("report", "rejected", True), ("edit", "fixed", True)])
    _, e = call("s1", "select public.submit_report(1, 'spelling', 'снова')")
    check("то же обращение после решения", e == "already_sent")
    _, e = call("s1", f"select public.submit_proposal('new', null, '{new}'::jsonb, null)")
    check("то же новое слово после решения", e == "already_sent")
    _, e = call("s1", "select public.submit_proposal('edit', 2, '{\"german\":\"Haus\"}'::jsonb, null)")
    check("та же правка после решения", e == "already_sent")
    _, e = call("s1", "select public.submit_proposal('edit', 2, '{\"german\":\"Heim\"}'::jsonb, null)")
    check("новая правка после решения", e is None)
    r, e = call("s1", "select public.submit_check(1)")
    check("superadmin проверяет слово", e is None)
    r = admin.execute("select points from public.user_points where user_id = %s", (users["s1"],)).fetchone()[0]
    check("баллы: 4 отправки + 10 + 5 + проверка", r == 4 + 10 + 5 + 1)

    # ── Места: 1000; предел проверяем, временно уменьшив его до 3 ─────────
    check("мест для суперадминов 1000", admin.execute("select private.superadmin_seats()").fetchone()[0] == 1000)
    admin.execute("create or replace function private.superadmin_seats() returns integer language sql immutable set search_path = '' as $$ select 3 $$")
    for n in ("s2", "s3"):
        _, e = call("service", "select public.owner_set_role(%s, 'superadmin')", users[n])
        check(f"место {n}", e is None)
    _, e = call("service", "select public.owner_set_role(%s, 'superadmin')", users["s4"])
    check("больше 3 суперадминов нельзя", e == "seats_full")

    # ── Профиль ──────────────────────────────────────────────────────────
    r = admin.execute("select count(*) from public.profiles where avatar_url is not null").fetchone()[0]
    check("фото очищены", r == 0)
    _, e = call("u1", "update public.profiles set avatar = 'a1:3:2:4:1:0:5', flag = 'TJ', country = 'TJ', city = 'Душанбе' where id = auth.uid()")
    check("аватарка, флаг, страна, город", e is None)
    _, e = call("u1", "update public.profiles set birth_date = current_date + 1 where id = auth.uid()")
    check("дата рождения в будущем", e == "bad_birth_date")
    _, e = call("u1", "update public.profiles set birth_date = '1850-01-01' where id = auth.uid()")
    check("дата рождения до 1900", e == "bad_birth_date")
    _, e = call("u1", "update public.profiles set birth_date = '1990-05-04' where id = auth.uid()")
    check("обычная дата рождения", e is None)
    _, e = call("u1", "update public.profiles set flag = 'tajik' where id = auth.uid()")
    check("флаг только кодом страны", e is not None)
    _, e = call("u1", "update public.profiles set avatar = '<script>' where id = auth.uid()")
    check("аватарка только кодом", e is not None)

    # ── Рейтинг ──────────────────────────────────────────────────────────
    admin.execute("update public.profiles set avatar = 'a1:1:1:1:1:1:1', flag = 'IR' where id = %s", (users["s1"],))
    r, e = call("u1", "select public.leaderboard()")
    top = r[0][0]["top"]
    check("рейтинг с аватаркой и флагом", e is None and top[0]["username"] == "s1" and top[0]["avatar"] == "a1:1:1:1:1:1:1" and top[0]["flag"] == "IR")

    # ── Удаление аккаунта (миграция 000011) ──────────────────────────────
    for _ in range(2):
        admin.execute(open(os.path.join(MIG, "20261114000011_delete_account.sql"), encoding="utf-8").read())
    sid = users["s1"]
    tables = ["profiles:id", "user_roles:user_id", "sent_history:user_id", "user_points:user_id", "leaderboard:user_id",
              "word_checks:user_id", "notifications:user_id", "daily_actions:user_id", "contributions:user_id"]
    before = {t: admin.execute(f"select count(*) from public.{t.split(':')[0]} where {t.split(':')[1]} = %s", (sid,)).fetchone()[0] for t in tables}
    check("у суперадмина есть данные для удаления", all(before[t] > 0 for t in tables if not t.startswith("role_requests")))
    _, e = call("anon", "select public.delete_my_account()")
    check("гость не удаляет", e is not None)
    others = admin.execute("select count(*) from auth.users where id <> %s", (sid,)).fetchone()[0]
    words_before = admin.execute("select count(*) from public.dictionary").fetchone()[0]
    r, e = call("s1", "select public.delete_my_account()")
    check("аккаунт удалён", e is None and admin.execute("select count(*) from auth.users where id = %s", (sid,)).fetchone()[0] == 0)
    left = {t: admin.execute(f"select count(*) from public.{t.split(':')[0]} where {t.split(':')[1]} = %s", (sid,)).fetchone()[0] for t in tables}
    check("все данные пользователя удалены", all(v == 0 for v in left.values()))
    check("другие пользователи на месте", admin.execute("select count(*) from auth.users").fetchone()[0] == others)
    check("в журнале запись об удалении", admin.execute("select count(*) from public.action_log where action = 'delete_account'").fetchone()[0] == 1)
    n_words = admin.execute("select count(*) from public.dictionary").fetchone()[0]
    check(f"слова словаря на месте ({n_words})", n_words == words_before)

    print(f"проверок: {ok + fail}, не прошло: {fail}")
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
