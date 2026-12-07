#!/usr/bin/env python3
"""SQL для автора: out/before_upload.sql и out/after_upload.sql."""
import hashlib, json, os, sqlite3
from common import *

new = sqlite3.connect(os.path.join(OUT, "enriched.db"))
n, max_id = new.execute("select count(*), max(id) from words").fetchone()
rows_ = new.execute("select id, persian_fa, persian_la, persian_tg, english, russian, german from words where id > 0 order by id").fetchall()
md5 = hashlib.md5("\n".join("|".join(str(c or "") for c in r) for r in rows_).encode()).hexdigest()
merged = [l.rstrip("\n").split("\t") for l in open(os.path.join(OUT, "merged.tsv"), encoding="utf-8")]
vals = ",".join(f"({a},{b})" for a, b, _ in merged)
open(os.path.join(OUT, "before_upload.sql"), "w", encoding="utf-8").write(f"""-- 1. Новые столбцы, резервная копия, избранное переводится на оставшиеся строки, триггер отключён.
alter table public.dictionary
    add column if not exists persian_tg text,
    add column if not exists synonyms_per_tg text[],
    add column if not exists synonyms_non_persian_tg text[],
    add column if not exists examples_per_tg text[],
    add column if not exists german text,
    add column if not exists synonyms_de text[];
create table if not exists public.dictionary_backup_enrich as select * from public.dictionary;
alter table public.dictionary_backup_enrich enable row level security;
with m(old_id, new_id) as (values {vals})
insert into public.favorites (user_id, word_id)
  select f.user_id, m.new_id from public.favorites f join m on f.word_id = m.old_id
  on conflict do nothing;
alter table public.dictionary disable trigger dictionary_touch_updated_at;
select (select count(*) from public.dictionary_backup_enrich) as backup_rows;
""")
open(os.path.join(OUT, "after_upload.sql"), "w", encoding="utf-8").write(f"""-- 2. Триггер снова включён, счётчик id догнал новые строки, проверка.
alter table public.dictionary enable trigger dictionary_touch_updated_at;
select setval('public.dictionary_id_seq', greatest((select max(id) from public.dictionary), nextval('public.dictionary_id_seq')));
select count(*) as rows, count(*) = {n} as rows_ok,
  md5(string_agg(concat_ws('|', id, coalesce(persian_fa,''), coalesce(persian_la,''), coalesce(persian_tg,''), coalesce(english,''), coalesce(russian,''), coalesce(german,'')), E'\\n' order by id)) = '{md5}' as sum_ok
from public.dictionary;
""")
print("строк", n, "сумма", md5, "объединений", len(merged))
