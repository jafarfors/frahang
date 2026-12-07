#!/usr/bin/env python3
"""Проверка миграции 20261114000012_cleanup.sql на временном Postgres, настоящий Supabase не трогается.

Запуск:  v/bin/python supabase/tests/test_cleanup.py  (venv с pgserver и psycopg, как для test_roles.py)
"""
import os, sys, tempfile

import pgserver, psycopg

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from test_roles import STUB  # noqa: E402

MIG = os.path.join(HERE, "..", "migrations")
ok = fail = 0
def check(name, cond):
    global ok, fail
    ok, fail = (ok + 1, fail) if cond else (ok, fail + 1)
    if not cond:
        print("НЕ ПРОШЛО:", name)

srv = pgserver.get_server(tempfile.mkdtemp(), cleanup_mode="stop")
db = psycopg.connect(srv.get_uri(), autocommit=True)
db.execute(STUB)
db.execute("drop table if exists public.dictionary_backup")
db.execute("alter table public.profiles add column birth_date date, add column avatar_url text")
for f in ["20261106000007_roles.sql", "20261106000008_owner_stats.sql", "20261113000009_points_tasks.sql",
          "20261113000010_superadmin_history_profile.sql", "20261114000011_delete_account.sql"]:
    db.execute(open(os.path.join(MIG, f), encoding="utf-8").read())
# Как на сервере: старые таблицы, функции и индексы
OLD = ["dictionary_backup", "dictionary_backup2", "dictionary_duplicate", "dictionary_transcription_new", "translation_queue",
       "dictionary_backup_transliteration", "dictionary_backup_transcription", "dictionary_backup_enrich", "dictionary_backup_examples"]
for t in OLD + ["dictionary_backup_before_cleanup"]:
    db.execute(f"create table public.{t} as select * from public.dictionary")
for sig, body in [("translate_batch_text(texts text[])", "returns text language sql as $$ select 'k' $$"),
                  ("translate_batch(batch_size integer)", "returns int language sql as $$ select 1 $$"),
                  ("safe_translate_batch(batch_size integer)", "returns int language sql as $$ select 1 $$"),
                  ("fill_transliterations()", "returns int language sql as $$ select 1 $$"),
                  ("fix_transliteration(text text)", "returns text language sql as $$ select 'x' $$"),
                  ("transliterate_word(word text)", "returns text language sql as $$ select 'x' $$"),
                  ("search_dictionary_complete(search_text text)", "returns int language sql as $$ select 1 $$"),
                  ("search_dictionary_full(search_term text)", "returns int language sql as $$ select 1 $$")]:
    db.execute(f"create function public.{sig} {body}")
for name, col in [("idx_english", "english"), ("idx_russian", "russian"), ("idx_persian_fa", "persian_fa"), ("idx_persian_la", "persian_la")]:
    db.execute(f"create index {name} on public.dictionary ({col})")

for _ in range(2):      # повторное применение не ломается
    db.execute(open(os.path.join(MIG, "20261114000012_cleanup.sql"), encoding="utf-8").read())

tables = {r[0] for r in db.execute("select tablename from pg_tables where schemaname = 'public'")}
check("старые таблицы удалены", not (set(OLD) & tables))
check("копия до чистки осталась", "dictionary_backup_before_cleanup" in tables)
check("рабочие таблицы на месте", {"dictionary", "profiles", "sent_history", "user_points", "leaderboard"} <= tables)
funcs = {r[0] for r in db.execute("select proname from pg_proc p join pg_namespace n on n.oid = p.pronamespace where n.nspname = 'public'")}
check("старые функции удалены", not ({"translate_batch_text", "translate_batch", "transliterate_word", "search_dictionary_full"} & funcs))
check("функции приложения на месте", {"my_status", "submit_proposal", "leaderboard", "delete_my_account", "owner_stats"} <= funcs)
idx = {r[0] for r in db.execute("select indexname from pg_indexes where schemaname = 'public'")}
check("индексы внешних ключей", {"action_log_actor_idx", "action_log_subject_user_idx", "leaderboard_user_idx", "user_roles_granted_by_idx"} <= idx)
check("неиспользуемые индексы убраны", not ({"idx_english", "idx_russian"} & idx))
check("индексы для поиска дубликатов остались", {"idx_persian_fa", "idx_persian_la"} <= idx)
r = db.execute("select public.owner_stats() -> 'backups'").fetchone()[0]
check("«Обзор» видит оставшуюся копию", [b["name"] for b in r] == ["dictionary_backup_before_cleanup"])
print(f"проверок: {ok + fail}, не прошло: {fail}")
sys.exit(1 if fail else 0)
