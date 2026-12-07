-- Роли user / admin / superadmin, обращения, заявки на роль, уведомления и журнал.
--
-- Как устроена защита:
-- * Роль лежит в отдельной таблице user_roles. Приложение может только прочитать свою строку,
--   менять роли могут лишь функции ниже. profiles для этого не годится: свою строку пользователь правит сам.
-- * В dictionary приложение по-прежнему ничего не пишет. Обращения и правки попадают в очередь
--   contributions, решает по ним только владелец из dict_manager (секретный ключ, роль service_role).
-- * Лимиты (user 20, admin 100, superadmin 500 действий в сутки) и места (20 админов, 3 суперадмина)
--   считает сервер. Места проверяются под блокировкой, так что два одновременных назначения не обойдут предел.
-- * Суперадмин назначает и снимает только админов. Суперадминов назначает только владелец.
-- * Поиск пользователей отдаёт только id и имя и доступен лишь admin/superadmin.
--   Контакты из заявок видит только владелец; после решения заявка удаляется вместе с ними.
-- * После решения обращение уходит из очереди, в журнале остаётся короткая запись: кто, что, решение.
--
-- Безопасно применять повторно.

create schema if not exists private;
revoke all on schema private from public, anon, authenticated;

-- ── Таблицы ─────────────────────────────────────────────────────────────────
create table if not exists public.user_roles (
    user_id     uuid primary key references auth.users (id) on delete cascade,
    role        text not null check (role in ('admin', 'superadmin')),
    granted_by  uuid references auth.users (id) on delete set null,   -- null: владелец
    granted_at  timestamptz not null default now()
);

-- Очередь: сообщения об ошибке (report) и предложения admin/superadmin (edit, new, delete)
create table if not exists public.contributions (
    id           bigint generated always as identity primary key,
    user_id      uuid not null references auth.users (id) on delete cascade,
    author_role  text not null check (author_role in ('user', 'admin', 'superadmin')),
    kind         text not null check (kind in ('report', 'edit', 'new', 'delete')),
    word_id      bigint references public.dictionary (id) on delete set null,
    topic        text check (topic in ('not_iranian', 'iranian', 'translation', 'spelling', 'example', 'duplicate', 'other')),
    comment      text check (char_length(comment) <= 1000),
    fields       jsonb,      -- что предлагается: {столбец: новое значение}
    before       jsonb,      -- как было на сервере в момент отправки
    created_at   timestamptz not null default now()
);
create index if not exists contributions_user_idx on public.contributions (user_id);
create index if not exists contributions_word_idx on public.contributions (word_id);
-- Одно и то же обращение о том же слове дважды не отправить
create unique index if not exists contributions_one_report_idx
    on public.contributions (user_id, word_id, topic) where kind = 'report';

create table if not exists public.role_requests (
    id             bigint generated always as identity primary key,
    user_id        uuid not null unique references auth.users (id) on delete cascade,
    wanted_role    text not null check (wanted_role in ('admin', 'superadmin')),
    full_name      text not null check (char_length(full_name) between 3 and 120),
    profession     text not null check (char_length(profession) between 2 and 120),
    persian_level  text not null check (persian_level in ('native', 'fluent', 'intermediate', 'basic')),
    motivation     text not null check (char_length(motivation) between 30 and 1500),
    contact        text check (char_length(contact) <= 200),
    created_at     timestamptz not null default now()
);

create table if not exists public.notifications (
    id          bigint generated always as identity primary key,
    user_id     uuid not null references auth.users (id) on delete cascade,
    body        text not null,
    created_at  timestamptz not null default now(),
    read_at     timestamptz
);
create index if not exists notifications_user_idx on public.notifications (user_id, created_at desc);

-- Журнал: кто, что, решение. Приложению недоступен.
create table if not exists public.action_log (
    id            bigint generated always as identity primary key,
    at            timestamptz not null default now(),
    actor         uuid references auth.users (id) on delete set null,   -- null: владелец
    actor_role    text not null,
    action        text not null,
    subject_user  uuid references auth.users (id) on delete set null,
    word_id       bigint,
    summary       text
);
create index if not exists action_log_at_idx on public.action_log (at desc);

-- Счётчик действий за сутки (по UTC)
create table if not exists public.daily_actions (
    user_id  uuid not null references auth.users (id) on delete cascade,
    day      date not null,
    n        integer not null default 0,
    primary key (user_id, day)
);

-- ── Доступ из приложения ────────────────────────────────────────────────────
alter table public.user_roles    enable row level security;
alter table public.contributions enable row level security;
alter table public.role_requests enable row level security;
alter table public.notifications enable row level security;
alter table public.action_log    enable row level security;
alter table public.daily_actions enable row level security;

-- Писать напрямую нельзя никуда: только через функции. Читать можно лишь свои строки.
revoke all on public.user_roles, public.contributions, public.role_requests, public.notifications,
              public.action_log, public.daily_actions from anon, authenticated;
grant select on public.user_roles, public.contributions, public.role_requests, public.notifications to authenticated;

drop policy if exists "user_roles: read own" on public.user_roles;
create policy "user_roles: read own" on public.user_roles
    for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "contributions: read own" on public.contributions;
create policy "contributions: read own" on public.contributions
    for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "role_requests: read own" on public.role_requests;
create policy "role_requests: read own" on public.role_requests
    for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "notifications: read own" on public.notifications;
create policy "notifications: read own" on public.notifications
    for select to authenticated using ((select auth.uid()) = user_id);

-- ── Внутренние функции (из API не вызываются) ───────────────────────────────
create or replace function private.role_of(p_user uuid)
returns text language sql stable security definer set search_path = '' as $$
    select coalesce((select role from public.user_roles where user_id = p_user), 'user');
$$;

create or replace function private.day_limit(p_role text)
returns integer language sql immutable set search_path = '' as $$
    select case p_role when 'superadmin' then 500 when 'admin' then 100 else 20 end;
$$;

-- Тратит одно действие. Если лимит исчерпан, ошибка limit, и всё действие откатывается.
create or replace function private.spend(p_user uuid, p_role text)
returns integer language plpgsql security definer set search_path = '' as $$
declare
    used integer;
begin
    insert into public.daily_actions (user_id, day, n)
    values (p_user, (now() at time zone 'utc')::date, 1)
    on conflict (user_id, day) do update set n = public.daily_actions.n + 1
    returning n into used;
    if used > private.day_limit(p_role) then
        raise exception 'limit' using errcode = 'P0001';
    end if;
    return private.day_limit(p_role) - used;
end;
$$;

create or replace function private.require_user()
returns uuid language plpgsql stable set search_path = '' as $$
begin
    if auth.uid() is null then
        raise exception 'not_signed_in' using errcode = 'P0001';
    end if;
    return auth.uid();
end;
$$;

-- Правописание одного значения по стандарту словаря (tools/transcription/RULES.md, tools/dict_manager/spell.py).
-- Здесь только то, что точно ошибка: чужие буквы и знаки. Остальное подсказывает приложение.
create or replace function private.value_ok(p_col text, p_value text)
returns boolean language plpgsql immutable set search_path = '' as $$
declare
    v text := normalize(p_value, nfc);
    punct text := '.,!?:;«»()"…–—';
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
    else    -- english, russian, german и их синонимы, примеры
        return v !~ '[\u0600-\u06FF]';
    end if;
end;
$$;

-- Проверяет предложенные поля: только столбцы словаря, строки или списки строк, разумная длина, правописание.
-- Возвращает те же поля в нормальной форме (NFC, без лишних пробелов).
create or replace function private.clean_fields(p_fields jsonb)
returns jsonb language plpgsql immutable set search_path = '' as $$
declare
    text_cols constant text[] := array['persian_la', 'persian_fa', 'persian_tg', 'english', 'russian', 'german'];
    array_cols constant text[] := array['synonyms_per_la', 'synonyms_per_fa', 'synonyms_per_tg',
        'synonyms_non_persian_la', 'synonyms_non_persian_fa', 'synonyms_non_persian_tg',
        'synonyms_en', 'synonyms_ru', 'synonyms_de',
        'examples_per_la', 'examples_per_fa', 'examples_per_tg', 'examples_en', 'examples_ru'];
    out jsonb := '{}';
    k text;
    val jsonb;
    item jsonb;
    s text;
    items jsonb;
    max_len integer;
begin
    if p_fields is null or jsonb_typeof(p_fields) <> 'object' or p_fields = '{}' then
        raise exception 'bad_fields' using errcode = 'P0001';
    end if;
    for k, val in select * from jsonb_each(p_fields) loop
        max_len := case when k like 'examples%' then 600 else 200 end;
        if k = any(text_cols) then
            if jsonb_typeof(val) = 'null' then
                out := out || jsonb_build_object(k, null);
                continue;
            end if;
            if jsonb_typeof(val) <> 'string' then
                raise exception 'bad_fields' using errcode = 'P0001';
            end if;
            s := btrim(regexp_replace(normalize(val #>> '{}', nfc), '\s+', ' ', 'g'));
            if s = '' then
                out := out || jsonb_build_object(k, null);
                continue;
            end if;
            if char_length(s) > max_len then
                raise exception 'too_long:%', k using errcode = 'P0001';
            end if;
            if not private.value_ok(k, s) then
                raise exception 'spelling:%', k using errcode = 'P0001';
            end if;
            out := out || jsonb_build_object(k, s);
        elsif k = any(array_cols) then
            if jsonb_typeof(val) = 'null' then
                out := out || jsonb_build_object(k, null);
                continue;
            end if;
            if jsonb_typeof(val) <> 'array' or jsonb_array_length(val) > 40 then
                raise exception 'bad_fields' using errcode = 'P0001';
            end if;
            items := '[]';
            for item in select * from jsonb_array_elements(val) loop
                if jsonb_typeof(item) <> 'string' then
                    raise exception 'bad_fields' using errcode = 'P0001';
                end if;
                s := btrim(regexp_replace(normalize(item #>> '{}', nfc), '\s+', ' ', 'g'));
                continue when s = '';
                if char_length(s) > max_len then
                    raise exception 'too_long:%', k using errcode = 'P0001';
                end if;
                if not private.value_ok(k, s) then
                    raise exception 'spelling:%', k using errcode = 'P0001';
                end if;
                items := items || to_jsonb(s);
            end loop;
            out := out || jsonb_build_object(k, case when jsonb_array_length(items) = 0 then null else items end);
        else
            raise exception 'bad_fields' using errcode = 'P0001';
        end if;
    end loop;
    return out;
end;
$$;

-- Слово с таким написанием уже есть (кроме строки p_except)
create or replace function private.is_duplicate(p_la text, p_fa text, p_except bigint)
returns boolean language sql stable security definer set search_path = '' as $$
    select exists (
        select 1 from public.dictionary d
        where d.id is distinct from p_except
          and ((p_la is not null and d.persian_la = lower(p_la)) or (p_fa is not null and d.persian_fa = p_fa))
    ) or exists (
        select 1 from public.contributions c
        where c.kind = 'new'
          and ((p_la is not null and c.fields ->> 'persian_la' = lower(p_la)) or (p_fa is not null and c.fields ->> 'persian_fa' = p_fa))
    );
$$;

create or replace function private.log(p_actor uuid, p_actor_role text, p_action text, p_subject uuid, p_word bigint, p_summary text)
returns void language sql security definer set search_path = '' as $$
    insert into public.action_log (actor, actor_role, action, subject_user, word_id, summary)
    values (p_actor, p_actor_role, p_action, p_subject, p_word, left(p_summary, 500));
$$;

create or replace function private.notify(p_user uuid, p_body text)
returns void language sql security definer set search_path = '' as $$
    insert into public.notifications (user_id, body) values (p_user, left(p_body, 1000));
$$;

-- Назначение роли: места считаются под блокировкой. p_role null снимает роль.
create or replace function private.set_role(p_user uuid, p_role text, p_by uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    taken integer;
begin
    if p_role is not null and p_role not in ('admin', 'superadmin') then
        raise exception 'bad_role' using errcode = 'P0001';
    end if;
    if not exists (select 1 from auth.users where id = p_user) then
        raise exception 'no_user' using errcode = 'P0001';
    end if;
    perform pg_advisory_xact_lock(hashtext('frahang:user_roles'));
    if p_role is null then
        delete from public.user_roles where user_id = p_user;
        return;
    end if;
    select count(*) into taken from public.user_roles where role = p_role and user_id <> p_user;
    if taken >= (case p_role when 'admin' then 20 else 3 end) then
        raise exception 'seats_full' using errcode = 'P0001';
    end if;
    insert into public.user_roles (user_id, role, granted_by, granted_at)
    values (p_user, p_role, p_by, now())
    on conflict (user_id) do update set role = excluded.role, granted_by = excluded.granted_by, granted_at = now();
end;
$$;

create or replace function private.role_name(p_role text)
returns text language sql immutable set search_path = '' as $$
    select case p_role when 'admin' then 'администратор' when 'superadmin' then 'суперадминистратор' else 'пользователь' end;
$$;

revoke all on all functions in schema private from public, anon, authenticated;

-- ── Функции для приложения ──────────────────────────────────────────────────
-- Всё, что нужно экрану: роль, сколько действий осталось, заявка, непрочитанные уведомления, занятые места
create or replace function public.my_status()
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    used integer;
begin
    select coalesce((select n from public.daily_actions where user_id = uid and day = (now() at time zone 'utc')::date), 0) into used;
    return jsonb_build_object(
        'role', r,
        'limit', private.day_limit(r),
        'left', greatest(private.day_limit(r) - used, 0),
        'request', (select jsonb_build_object('wanted_role', wanted_role, 'created_at', created_at)
                    from public.role_requests where user_id = uid),
        'unread', (select count(*) from public.notifications where user_id = uid and read_at is null),
        'admins', case when r = 'superadmin' then (select count(*) from public.user_roles where role = 'admin') end,
        'superadmins', case when r = 'superadmin' then (select count(*) from public.user_roles where role = 'superadmin') end
    );
end;
$$;

-- Сообщение об ошибке. Комментарий обязателен при теме other.
create or replace function public.submit_report(p_word_id bigint, p_topic text, p_comment text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    c text := nullif(btrim(p_comment), '');
    left_n integer;
begin
    if p_topic is null or p_topic not in ('not_iranian', 'iranian', 'translation', 'spelling', 'example', 'duplicate', 'other') then
        raise exception 'bad_topic' using errcode = 'P0001';
    end if;
    if p_topic = 'other' and c is null then
        raise exception 'comment_required' using errcode = 'P0001';
    end if;
    if char_length(c) > 1000 then
        raise exception 'too_long:comment' using errcode = 'P0001';
    end if;
    if not exists (select 1 from public.dictionary where id = p_word_id) then
        raise exception 'no_word' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.contributions where user_id = uid and word_id = p_word_id and topic = p_topic and kind = 'report') then
        raise exception 'already_sent' using errcode = 'P0001';
    end if;
    left_n := private.spend(uid, r);
    insert into public.contributions (user_id, author_role, kind, word_id, topic, comment)
    values (uid, r, 'report', p_word_id, p_topic, c);
    return jsonb_build_object('left', left_n);
end;
$$;

-- Предложение admin/superadmin: новое слово, правка строки, удаление строки (только superadmin)
create or replace function public.submit_proposal(p_kind text, p_word_id bigint, p_fields jsonb, p_comment text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    c text := nullif(btrim(p_comment), '');
    f jsonb;
    cur jsonb;
    prev jsonb := '{}';
    k text;
    left_n integer;
begin
    if r not in ('admin', 'superadmin') then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    if p_kind not in ('new', 'edit', 'delete') or (p_kind = 'delete' and r <> 'superadmin') then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    if char_length(c) > 1000 then
        raise exception 'too_long:comment' using errcode = 'P0001';
    end if;

    if p_kind = 'new' then
        f := private.clean_fields(p_fields);
        if f ->> 'persian_la' is null or f ->> 'persian_fa' is null
           or coalesce(f ->> 'english', f ->> 'russian', f ->> 'german') is null then
            raise exception 'missing_fields' using errcode = 'P0001';
        end if;
        if private.is_duplicate(f ->> 'persian_la', f ->> 'persian_fa', null) then
            raise exception 'duplicate' using errcode = 'P0001';
        end if;
        left_n := private.spend(uid, r);
        insert into public.contributions (user_id, author_role, kind, fields, comment)
        values (uid, r, 'new', f, c);
        return jsonb_build_object('left', left_n);
    end if;

    select to_jsonb(d) into cur from public.dictionary d where d.id = p_word_id;
    if cur is null then
        raise exception 'no_word' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.contributions where user_id = uid and word_id = p_word_id and kind in ('edit', 'delete')) then
        raise exception 'already_sent' using errcode = 'P0001';
    end if;

    if p_kind = 'delete' then
        if c is null then
            raise exception 'comment_required' using errcode = 'P0001';
        end if;
        left_n := private.spend(uid, r);
        insert into public.contributions (user_id, author_role, kind, word_id, before, comment)
        values (uid, r, 'delete', p_word_id, cur - 'created_at' - 'updated_at' - 'is_checked' - 'is_wrong', c);
        return jsonb_build_object('left', left_n);
    end if;

    f := private.clean_fields(p_fields);
    -- Оставляем только то, что действительно меняется
    for k in select jsonb_object_keys(f) loop
        if coalesce(cur -> k, 'null') = coalesce(f -> k, 'null') then
            f := f - k;
        else
            prev := prev || jsonb_build_object(k, cur -> k);
        end if;
    end loop;
    if f = '{}' then
        raise exception 'no_change' using errcode = 'P0001';
    end if;
    if (f ? 'persian_la' or f ? 'persian_fa')
       and private.is_duplicate(f ->> 'persian_la', f ->> 'persian_fa', p_word_id) then
        raise exception 'duplicate' using errcode = 'P0001';
    end if;
    left_n := private.spend(uid, r);
    insert into public.contributions (user_id, author_role, kind, word_id, fields, before, comment)
    values (uid, r, 'edit', p_word_id, f, prev, c);
    return jsonb_build_object('left', left_n);
end;
$$;

-- Заявка на роль. Одна на пользователя; после решения владельца удаляется.
create or replace function public.submit_role_request(
    p_role text, p_full_name text, p_profession text, p_level text, p_motivation text, p_contact text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    left_n integer;
begin
    if p_role not in ('admin', 'superadmin') or r = p_role or r = 'superadmin' then
        raise exception 'bad_role' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.role_requests where user_id = uid) then
        raise exception 'already_sent' using errcode = 'P0001';
    end if;
    left_n := private.spend(uid, r);
    insert into public.role_requests (user_id, wanted_role, full_name, profession, persian_level, motivation, contact)
    values (uid, p_role, btrim(p_full_name), btrim(p_profession), p_level, btrim(p_motivation), nullif(btrim(p_contact), ''));
    return jsonb_build_object('left', left_n);
exception
    when check_violation or not_null_violation then
        raise exception 'bad_request' using errcode = 'P0001';
end;
$$;

-- Поиск пользователей для назначения: только admin/superadmin, только id и имя
create or replace function public.search_users(p_query text)
returns table (user_id uuid, username text, role text)
language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    q text := btrim(p_query);
begin
    if r not in ('admin', 'superadmin') then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    if char_length(q) < 2 then
        raise exception 'too_short' using errcode = 'P0001';
    end if;
    perform private.spend(uid, r);
    return query
        select p.id, p.username, private.role_of(p.id)
        from public.profiles p
        where (q ~* '^[0-9a-f-]{36}$' and p.id::text = lower(q))
           or p.username ilike '%' || replace(replace(replace(q, '\', '\\'), '%', '\%'), '_', '\_') || '%'
        order by p.username
        limit 20;
end;
$$;

-- Суперадмин назначает администратора (не больше 20)
create or replace function public.grant_admin(p_user uuid)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
begin
    if r <> 'superadmin' then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    if p_user = uid or private.role_of(p_user) <> 'user' then
        raise exception 'bad_role' using errcode = 'P0001';
    end if;
    perform private.spend(uid, r);
    perform private.set_role(p_user, 'admin', uid);
    perform private.log(uid, r, 'grant_admin', p_user, null, 'назначен администратор');
    perform private.notify(p_user, 'Вам назначена роль: администратор.');
    return jsonb_build_object('admins', (select count(*) from public.user_roles where role = 'admin'));
end;
$$;

-- Суперадмин снимает администратора (суперадминов не трогает)
create or replace function public.revoke_admin(p_user uuid)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
begin
    if r <> 'superadmin' then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    if private.role_of(p_user) <> 'admin' then
        raise exception 'bad_role' using errcode = 'P0001';
    end if;
    perform private.spend(uid, r);
    perform private.set_role(p_user, null, uid);
    perform private.log(uid, r, 'revoke_admin', p_user, null, 'снят администратор');
    perform private.notify(p_user, 'Роль администратора снята.');
    return jsonb_build_object('admins', (select count(*) from public.user_roles where role = 'admin'));
end;
$$;

create or replace function public.mark_notifications_read()
returns void language sql security definer set search_path = '' as $$
    update public.notifications set read_at = now()
    where user_id = (select auth.uid()) and read_at is null;
$$;

-- ── Функции владельца (только секретный ключ, dict_manager) ────────────────
-- Решение по обращению: approved (подтвердить), fixed (исправить и подтвердить), rejected (отказать).
-- Само изменение словаря dict_manager загружает обычным путём; здесь очередь, журнал и уведомление.
create or replace function public.owner_decide_contribution(p_id bigint, p_decision text, p_note text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    c public.contributions;
    word text;
    what text;
    verdict text;
    note text := nullif(btrim(p_note), '');
begin
    if p_decision not in ('approved', 'fixed', 'rejected') then
        raise exception 'bad_decision' using errcode = 'P0001';
    end if;
    delete from public.contributions where id = p_id returning * into c;
    if c.id is null then
        raise exception 'not_found' using errcode = 'P0001';
    end if;
    word := coalesce(c.fields ->> 'persian_la', c.before ->> 'persian_la',
                     (select persian_la from public.dictionary where id = c.word_id), '');
    what := case c.kind when 'report' then 'обращение' when 'new' then 'предложение нового слова'
                        when 'edit' then 'правку' else 'предложение удалить строку' end;
    verdict := case p_decision when 'approved' then 'принято' when 'fixed' then 'принято с исправлениями' else 'отклонено' end;
    perform private.log(null, 'owner', 'decide_' || c.kind, c.user_id, c.word_id,
        c.author_role || ': ' || coalesce(c.topic, (select string_agg(k, ', ') from jsonb_object_keys(coalesce(c.fields, '{}')) k), '')
        || ' → ' || p_decision || coalesce(' (' || note || ')', ''));
    perform private.notify(c.user_id,
        'Ваше ' || what || case when word <> '' then ' о слове «' || word || '»' else '' end || ': ' || verdict || '.'
        || coalesce(' ' || note, ''));
    return to_jsonb(c);
end;
$$;

-- Решение по заявке на роль. Заявка удаляется вместе с контактами.
create or replace function public.owner_decide_role_request(p_id bigint, p_approve boolean, p_note text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    q public.role_requests;
    note text := nullif(btrim(p_note), '');
begin
    select * into q from public.role_requests where id = p_id;
    if q.id is null then
        raise exception 'not_found' using errcode = 'P0001';
    end if;
    if p_approve then
        perform private.set_role(q.user_id, q.wanted_role, null);   -- seats_full откатит всё
    end if;
    delete from public.role_requests where id = p_id;
    perform private.log(null, 'owner', case when p_approve then 'approve_role' else 'reject_role' end, q.user_id, null,
        q.wanted_role || coalesce(' (' || note || ')', ''));
    perform private.notify(q.user_id,
        case when p_approve then 'Заявка одобрена: ваша роль теперь ' || private.role_name(q.wanted_role) || '.'
             else 'Заявка на роль «' || private.role_name(q.wanted_role) || '» отклонена.' end
        || coalesce(' ' || note, ''));
    return jsonb_build_object('ok', true);
end;
$$;

-- Владелец назначает любую роль или снимает её (p_role = 'user')
create or replace function public.owner_set_role(p_user uuid, p_role text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    prev text := private.role_of(p_user);
begin
    if p_role not in ('user', 'admin', 'superadmin') then
        raise exception 'bad_role' using errcode = 'P0001';
    end if;
    if prev = p_role then
        return jsonb_build_object('ok', true);
    end if;
    perform private.set_role(p_user, nullif(p_role, 'user'), null);
    perform private.log(null, 'owner', 'set_role', p_user, null, prev || ' → ' || p_role);
    perform private.notify(p_user, 'Ваша роль теперь: ' || private.role_name(p_role) || '.');
    return jsonb_build_object('ok', true);
end;
$$;

-- Поиск пользователей для владельца: имя, почта, роль
create or replace function public.owner_users(p_query text default '')
returns table (user_id uuid, username text, email text, role text, created_at timestamptz)
language sql stable security definer set search_path = '' as $$
    select u.id, p.username, u.email::text, private.role_of(u.id), u.created_at
    from auth.users u left join public.profiles p on p.id = u.id
    where coalesce(btrim(p_query), '') = ''
       or u.id::text = lower(btrim(p_query))
       or p.username ilike '%' || btrim(p_query) || '%'
       or u.email ilike '%' || btrim(p_query) || '%'
    order by (select 1 from public.user_roles r where r.user_id = u.id) nulls last, u.created_at desc
    limit 100;
$$;

-- ── Кто что может вызывать ──────────────────────────────────────────────────
revoke all on function public.my_status() from public, anon;
revoke all on function public.submit_report(bigint, text, text) from public, anon;
revoke all on function public.submit_proposal(text, bigint, jsonb, text) from public, anon;
revoke all on function public.submit_role_request(text, text, text, text, text, text) from public, anon;
revoke all on function public.search_users(text) from public, anon;
revoke all on function public.grant_admin(uuid) from public, anon;
revoke all on function public.revoke_admin(uuid) from public, anon;
revoke all on function public.mark_notifications_read() from public, anon;
grant execute on function public.my_status() to authenticated;
grant execute on function public.submit_report(bigint, text, text) to authenticated;
grant execute on function public.submit_proposal(text, bigint, jsonb, text) to authenticated;
grant execute on function public.submit_role_request(text, text, text, text, text, text) to authenticated;
grant execute on function public.search_users(text) to authenticated;
grant execute on function public.grant_admin(uuid) to authenticated;
grant execute on function public.revoke_admin(uuid) to authenticated;
grant execute on function public.mark_notifications_read() to authenticated;

revoke all on function public.owner_decide_contribution(bigint, text, text) from public, anon, authenticated;
revoke all on function public.owner_decide_role_request(bigint, boolean, text) from public, anon, authenticated;
revoke all on function public.owner_set_role(uuid, text) from public, anon, authenticated;
revoke all on function public.owner_users(text) from public, anon, authenticated;
grant execute on function public.owner_decide_contribution(bigint, text, text) to service_role;
grant execute on function public.owner_decide_role_request(bigint, boolean, text) to service_role;
grant execute on function public.owner_set_role(uuid, text) to service_role;
grant execute on function public.owner_users(text) to service_role;
