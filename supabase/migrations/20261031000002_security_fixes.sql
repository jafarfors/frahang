-- Закрывает доступ из приложения (роли anon/authenticated) к служебным таблицам и функциям.
-- SQL Editor в Supabase Studio и service_role продолжат работать как раньше.

-- 1. Резервные копии и очередь перевода сейчас можно читать и менять с публичным ключом.
--    Включаем RLS без политик: через API к ним больше не достучаться.
alter table public.dictionary_backup                 enable row level security;
alter table public.dictionary_backup2                enable row level security;
alter table public.dictionary_backup_before_cleanup  enable row level security;
alter table public.dictionary_backup_transliteration enable row level security;
alter table public.translation_queue                 enable row level security;

-- 2. Служебные функции вызываются через /rest/v1/rpc/... любым, у кого есть публичный ключ.
--    http_* позволяют слать запросы с сервера базы куда угодно, translate_* тратят ключ
--    Яндекс.Переводчика, fill_/fix_transliteration меняют данные.
do $$
declare
    f record;
begin
    for f in
        select p.oid::regprocedure as sig
        from pg_proc p
        join pg_namespace n on n.oid = p.pronamespace
        where n.nspname = 'public'
          and p.proname in (
              'http', 'http_get', 'http_post', 'http_put', 'http_patch', 'http_delete', 'http_head',
              'http_header', 'http_set_curlopt', 'http_reset_curlopt', 'http_list_curlopt',
              'urlencode', 'text_to_bytea', 'bytea_to_text',
              'translate_batch', 'translate_batch_text', 'safe_translate_batch',
              'fill_transliterations', 'fix_transliteration', 'transliterate_word'
          )
    loop
        execute format('revoke execute on function %s from public, anon, authenticated', f.sig);
    end loop;
end $$;

-- 3. Поиск, которым пользуется приложение, оставляем доступным и фиксируем search_path.
alter function public.search_dictionary_complete(text) set search_path = public, pg_temp;
alter function public.search_dictionary_full(text) set search_path = public, pg_temp;
