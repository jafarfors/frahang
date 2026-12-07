-- Метка изменения для словаря: приложение раз в день докачивает только изменённые слова.
-- Колонка добавляется без значения по умолчанию для старых строк (у них NULL),
-- поэтому таблица не переписывается и не раздувается.
alter table public.dictionary add column if not exists updated_at timestamptz;
alter table public.dictionary alter column updated_at set default now();

create or replace function public.dictionary_touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
    new.updated_at = now();
    return new;
end;
$$;

revoke execute on function public.dictionary_touch_updated_at() from public, anon, authenticated;

drop trigger if exists dictionary_touch_updated_at on public.dictionary;
create trigger dictionary_touch_updated_at
    before update on public.dictionary
    for each row execute function public.dictionary_touch_updated_at();

create index if not exists dictionary_updated_at_idx on public.dictionary (updated_at)
    where updated_at is not null;
