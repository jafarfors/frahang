-- Окно «Обзор базы» в dict_manager: размер базы, копий, файлов, пользователи, очередь, роли.
-- Вызывает только владелец (секретный ключ, service_role). Безопасно применять повторно.
--
-- Заодно «/» в примерах больше не считается ошибкой: в стихах Шахнаме он разделяет полустишия.
-- Меняется только private.value_ok, остальное как в 000007.

create or replace function public.owner_stats()
returns jsonb language sql stable security definer set search_path = '' as $$
    select jsonb_build_object(
        'db_bytes', pg_database_size(current_database()),
        'dictionary_bytes', pg_total_relation_size('public.dictionary'),
        'backups', coalesce((
            select jsonb_agg(jsonb_build_object('name', c.relname, 'bytes', pg_total_relation_size(c.oid))
                             order by pg_total_relation_size(c.oid) desc)
            from pg_class c join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relkind = 'r'
              and (c.relname like 'dictionary\_backup%' or c.relname in ('dictionary_duplicate', 'dictionary_transcription_new'))
        ), '[]'::jsonb),
        'storage_bytes', (select coalesce(sum((metadata ->> 'size')::bigint), 0) from storage.objects),
        'users', (select count(*) from auth.users),
        'users_7d', (select count(*) from auth.users where created_at > now() - interval '7 days'),
        'rows', (select count(*) from public.dictionary),
        'changed_24h', (select count(*) from public.dictionary where updated_at > now() - interval '24 hours'),
        'contributions', (select count(*) from public.contributions),
        'role_requests', (select count(*) from public.role_requests),
        'admins', (select count(*) from public.user_roles where role = 'admin'),
        'superadmins', (select count(*) from public.user_roles where role = 'superadmin'),
        'actions_today', (select coalesce(sum(n), 0) from public.daily_actions where day = (now() at time zone 'utc')::date),
        'favorites', (select count(*) from public.favorites),
        'server_time', now()
    );
$$;

revoke all on function public.owner_stats() from public, anon, authenticated;
grant execute on function public.owner_stats() to service_role;

create or replace function private.value_ok(p_col text, p_value text)
returns boolean language plpgsql immutable set search_path = '' as $$
declare
    v text := normalize(p_value, nfc);
    punct text := '.,!?:;«»()"…–—/';
begin
    if v is null or btrim(v) = '' then
        return false;
    end if;
    if p_col in ('persian_la', 'synonyms_per_la', 'synonyms_non_persian_la') then
        return v ~ '^[abdefghjklmnpqrstuvxyzâáéiíuúğšžč‘ -]+$';
    elsif p_col = 'examples_per_la' then
        return v ~ ('^[abdefghjklmnpqrstuvxyzâáéiíuúğšžč‘ \-' || punct || ']+$');
    elsif p_col in ('persian_fa', 'synonyms_per_fa', 'synonyms_non_persian_fa') then
        return v ~ '^[\u0621-\u063A\u0640-\u0670\u0679-\u06D3\u06F0-\u06F9 \u200C\u200D\u060C\u061F\u061B-]+$';
    elsif p_col = 'examples_per_fa' then
        return v ~ ('^[\u0621-\u063A\u0640-\u0670\u0679-\u06D3\u06F0-\u06F9 \u200C\u200D\u060C\u061F\u061B\-' || punct || ']+$');
    elsif p_col in ('persian_tg', 'synonyms_per_tg', 'synonyms_non_persian_tg', 'examples_per_tg') then
        return v !~ '[A-Za-z\u0600-\u06FF]';
    else
        return v !~ '[\u0600-\u06FF]';
    end if;
end;
$$;

revoke all on function private.value_ok(text, text) from public, anon, authenticated;
