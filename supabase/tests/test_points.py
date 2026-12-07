#!/usr/bin/env python3
"""Проверка миграции 20261113000009_points_tasks.sql на временном Postgres, настоящий Supabase не трогается.

Нужен venv с pgserver и psycopg (как для test_roles.py).  Запуск:  v/bin/python supabase/tests/test_points.py
"""
import os, sys, tempfile, uuid

import pgserver, psycopg

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from test_roles import STUB  # noqa: E402

MIG = os.path.join(HERE, "..", "migrations")
FILES = ["20261106000007_roles.sql", "20261106000008_owner_stats.sql", "20261113000009_points_tasks.sql"]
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
    for f in FILES + FILES[2:]:           # новая миграция дважды: повторное применение не ломается
        admin.execute(open(os.path.join(MIG, f), encoding="utf-8").read())
    admin.execute("insert into public.dictionary (id, persian_la, persian_fa) values (3, 'idar', 'ایدر')")

    users = {}
    for name in ["u1", "u2", "u3", "a1"]:
        users[name] = str(uuid.uuid4())
        admin.execute("insert into auth.users (id, email) values (%s, %s)", (users[name], f"{name}@test"))
        admin.execute("insert into public.profiles (id, username) values (%s, %s)", (users[name], None if name == "u3" else name))
    admin.execute("insert into public.user_roles (user_id, role) values (%s, 'admin')", (users["a1"],))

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

    def points(who):
        r = admin.execute("select points, sent, accepted from public.user_points where user_id = %s", (users[who],)).fetchone()
        return tuple(r) if r else (0, 0, 0)

    # ── Права ────────────────────────────────────────────────────────────
    _, e = call("u1", "insert into public.user_points (user_id, points) values (auth.uid(), 1000)")
    check("баллы себе не записать", e is not None)
    _, e = call("u1", "update public.user_points set points = 1000")
    check("баллы себе не изменить", e is not None)
    _, e = call("u1", "select * from public.leaderboard")
    check("таблица рейтинга закрыта, только функция", e is not None)
    _, e = call("u1", "select private.add_points(auth.uid(), 100)")
    check("служебная функция закрыта", e is not None)
    _, e = call("anon", "select public.leaderboard()")
    check("гость рейтинг не видит", e is not None)
    _, e = call("anon", "select public.submit_check(1)")
    check("гость не голосует", e is not None)
    _, e = call("u1", "select public.owner_decide_contribution(1, 'approved', null)")
    check("решение владельца закрыто", e is not None)

    # ── Новое слово от роли user ─────────────────────────────────────────
    new = '{"persian_la":"bâğ","persian_fa":"باغ","english":"garden"}'
    r, e = call("u1", "select public.submit_proposal('new', null, %s::jsonb, 'vajehyab.com')", new)
    check("user предлагает новое слово", e is None and r[0][0]["left"] == 19)
    check("+1 за отправку", points("u1") == (1, 1, 0))
    _, e = call("u2", "select public.submit_proposal('new', null, %s::jsonb, null)", new)
    check("повтор нового слова", e == "duplicate")
    _, e = call("u1", "select public.submit_proposal('new', null, '{\"persian_la\":\"Bâğ2\",\"persian_fa\":\"باغچ\",\"english\":\"x\"}'::jsonb, null)")
    check("правописание проверяется", e == "spelling:persian_la")
    _, e = call("u1", "select public.submit_proposal('delete', 1, null, 'x')")
    check("user не удаляет", e == "forbidden")

    # ── Правка от роли user: только пустые поля ──────────────────────────
    _, e = call("u1", "select public.submit_proposal('edit', 1, '{\"english\":\"pal\"}'::jsonb, null)")
    check("user не меняет заполненное", e == "forbidden")
    _, e = call("u1", "select public.submit_proposal('edit', 1, '{\"english\":null}'::jsonb, null)")
    check("user не стирает", e == "forbidden")
    r, e = call("u1", "select public.submit_proposal('edit', 3, '{\"english\":\"here\"}'::jsonb, null)")
    check("user заполняет пустой перевод", e is None)
    check("+1 за перевод", points("u1") == (2, 2, 0))
    _, e = call("u1", "select public.submit_proposal('edit', 3, '{\"russian\":\"здесь\"}'::jsonb, null)")
    check("вторая правка той же строки", e == "already_sent")
    r, e = call("a1", "select public.submit_proposal('edit', 1, '{\"english\":\"pal\"}'::jsonb, null)")
    check("admin меняет заполненное, как раньше", e is None)

    # ── Обращение и «слово верное» ───────────────────────────────────────
    r, e = call("u2", "select public.submit_report(1, 'spelling', null)")
    check("обращение даёт +1", e is None and points("u2") == (1, 1, 0))
    r, e = call("u2", "select public.submit_check(2)")
    check("«слово верное» даёт +1", e is None and points("u2") == (2, 1, 0) and r[0][0]["left"] == 18)
    _, e = call("u2", "select public.submit_check(2)")
    check("второй раз то же слово", e == "already_sent")
    _, e = call("u2", "select public.submit_check(999)")
    check("нет слова", e == "no_word")
    check("отказ не даёт баллов", points("u2") == (2, 1, 0))
    admin.execute("update public.daily_actions set n = 20 where user_id = %s", (users["u2"],))
    _, e = call("u2", "select public.submit_check(1)")
    check("лимит действует и на задания", e == "limit" and points("u2") == (2, 1, 0))

    # ── Решения владельца ────────────────────────────────────────────────
    ids = {(str(r[1]), r[2], r[3]): r[0] for r in admin.execute("select id, user_id, kind, word_id from public.contributions").fetchall()}
    r, e = call("service", "select public.owner_decide_contribution(%s, 'approved', null)", ids[(users["u1"], "new", None)])
    check("принято: +10", e is None and points("u1") == (12, 2, 1))
    r, e = call("service", "select public.owner_decide_contribution(%s, 'fixed', 'поправил')", ids[(users["u1"], "edit", 3)])
    check("принято с исправлениями: +5", e is None and points("u1") == (17, 2, 2))
    r, e = call("service", "select public.owner_decide_contribution(%s, 'rejected', null)", ids[(users["u2"], "report", 1)])
    check("отклонено: баллы не меняются", e is None and points("u2") == (2, 1, 0))
    r, _ = call("u1", "select body from public.notifications order by id")
    check("в уведомлении баллы", any("+10" in x[0] for x in r) and any("+5" in x[0] for x in r))
    r, _ = call("u1", "select points from public.user_points")
    check("свои баллы видны, чужие нет", [x[0] for x in r] == [17])

    # ── Рейтинг ──────────────────────────────────────────────────────────
    admin.execute("select private.add_points(%s, 3)", (users["u3"],))
    r, e = call("u2", "select public.leaderboard()")
    b = r[0][0]
    top = [(x["place"], x["username"], x["points"], x["me"]) for x in b["top"]]
    check("рейтинг по баллам", e is None and top == [(1, "u1", 17, False), (2, "", 3, False), (3, "u2", 2, True), (4, "a1", 1, False)])
    check("своё место и баллы", b["my_place"] == 3 and b["my_points"] == 2 and b["users"] == 4)
    check("в рейтинге нет user_id и почты", all(set(x) == {"place", "username", "points", "me"} for x in b["top"]))
    # Раз в сутки: новые баллы видны в «моих», но не в списке
    admin.execute("select private.add_points(%s, 100)", (users["u2"],))
    b2 = call("u2", "select public.leaderboard()")[0][0][0]
    check("список не меняется в течение суток", b2["top"] == b["top"] and b2["updated_at"] == b["updated_at"] and b2["my_points"] == 102)
    admin.execute("update public.leaderboard_meta set refreshed_at = now() - interval '25 hours'")
    b3 = call("u1", "select public.leaderboard()")[0][0][0]
    check("через сутки пересчитан", b3["top"][0]["username"] == "u2" and b3["top"][0]["points"] == 102 and b3["my_place"] == 2)

    print(f"проверок: {ok + fail}, не прошло: {fail}")
    return 1 if fail else 0


if __name__ == "__main__":
    sys.exit(main())
