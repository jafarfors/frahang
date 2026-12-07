#!/usr/bin/env python3
"""Готовит SQL для загрузки транскрипции в Supabase: upload/*.sql. Запускает автор в SQL Editor по порядку."""
import hashlib, json, os, shutil, sqlite3
HERE = os.path.dirname(os.path.abspath(__file__))
OUT, MAX = f"{HERE}/upload", 450_000
STAGE, BACKUP = "public.dictionary_transcription_new", "public.dictionary_backup_transcription"
q = lambda s: "'" + s.replace("'", "''") + "'"
def arr(a):
    return "NULL" if a is None else "ARRAY[" + ",".join(q(x) for x in a) + "]::text[]"
db = sqlite3.connect(f"{HERE}/work.db")
src = sqlite3.connect(f"{HERE}/../../app/src/main/assets/dictionary.db")
old = {r[0]: r[1:] for r in src.execute("select id,persian_la,synonyms_per_la,synonyms_per_fa from words")}
values, final = [], []
for i, la, sn, sf in db.execute("select id,la_new,syn_new,synonyms_per_fa from words order by id"):
    ola, osl, osf = old[i]
    osl, osf = json.loads(osl) if osl else None, json.loads(osf) if osf else None
    nsl, nsf = json.loads(sn) if sn else None, json.loads(sf) if sf else None
    nla = la if la else None
    dla = nla if nla is not None and nla != ola else None
    dsl = nsl if nsl is not None and nsl != osl else None
    dsf = nsf if nsf is not None and nsf != osf else None
    if dla is not None or dsl is not None or dsf is not None:
        values.append(f"({i},{q(dla) if dla is not None else 'NULL'},{arr(dsl)},{arr(dsf)})")
    fl, fs, ff = dla if dla is not None else ola, dsl if dsl is not None else osl, dsf if dsf is not None else osf
    final.append((i, fl or "", "~".join(fs or []), "~".join(ff or [])))
la_md5 = hashlib.md5("\n".join(f"{i}|{l}" for i, l, _, _ in final).encode()).hexdigest()
syn_md5 = hashlib.md5("\n".join(f"{i}|{a}|{b}" for i, _, a, b in final).encode()).hexdigest()
shutil.rmtree(OUT, ignore_errors=True); os.makedirs(OUT)
open(f"{OUT}/00_prepare.sql", "w", encoding="utf-8").write(f"""-- Шаг 1. Резервная копия и временная таблица. Словарь не меняется.
create table if not exists {BACKUP} as
  select id, persian_la, synonyms_per_la, synonyms_per_fa, updated_at from public.dictionary;
alter table {BACKUP} enable row level security;
create table if not exists {STAGE} (
  id bigint primary key, persian_la text, synonyms_per_la text[], synonyms_per_fa text[]);
alter table {STAGE} enable row level security;
select (select count(*) from {BACKUP}) as backup_rows;
""")
parts, cur, size = [], [], 0
for v in values:
    n = len(v.encode()) + 2
    if cur and size + n > MAX:
        parts.append(cur); cur, size = [], 0
    cur.append(v); size += n
if cur: parts.append(cur)
head = f"insert into {STAGE} (id, persian_la, synonyms_per_la, synonyms_per_fa) values\n"
for n, p in enumerate(parts, 1):
    open(f"{OUT}/{n:02d}_data.sql", "w", encoding="utf-8").write(head + ",\n".join(p) + "\non conflict (id) do nothing;\n")
last = len(parts) + 1
open(f"{OUT}/{last:02d}_apply.sql", "w", encoding="utf-8").write(f"""-- Последний шаг. Применяет всё одной транзакцией: при ошибке словарь не изменится.
-- Триггер updated_at отключён, чтобы телефоны не докачивали весь словарь.
do $$ begin
  if (select count(*) from {STAGE}) <> {len(values)} then
    raise exception 'Загружены не все части: % из {len(values)}', (select count(*) from {STAGE});
  end if;
end $$;
begin;
alter table public.dictionary disable trigger dictionary_touch_updated_at;
update public.dictionary d set
  persian_la = coalesce(n.persian_la, d.persian_la),
  synonyms_per_la = coalesce(n.synonyms_per_la, d.synonyms_per_la),
  synonyms_per_fa = coalesce(n.synonyms_per_fa, d.synonyms_per_fa)
from {STAGE} n where d.id = n.id;
alter table public.dictionary enable trigger dictionary_touch_updated_at;
commit;
select count(*) as rows,
  md5(string_agg(id::text||'|'||coalesce(persian_la,''), E'\\n' order by id)) = '{la_md5}' as la_ok,
  md5(string_agg(id::text||'|'||coalesce(array_to_string(synonyms_per_la,'~'),'')||'|'||coalesce(array_to_string(synonyms_per_fa,'~'),''), E'\\n' order by id)) = '{syn_md5}' as syn_ok,
  count(*) filter (where updated_at is not null) as with_updated
from public.dictionary;
""")
print("строк к изменению", len(values), "частей данных", len(parts), "la_md5", la_md5, "syn_md5", syn_md5)
