-- Баллы, рейтинг и задания. Новое слово теперь может предложить любой вошедший пользователь.
--
-- Что меняется:
-- * Баллы: отправил на проверку +1, принято с исправлениями +5, принято полностью +10. Отклонено: только +1 за отправку.
--   Считает сервер: при добавлении в очередь contributions (триггер) и при решении владельца.
-- * Рейтинг: таблица leaderboard пересчитывается не чаще раза в сутки, при первом просмотре после 24 часов.
--   Видят все вошедшие пользователи: место, имя из профиля и баллы. Почта и user_id не отдаются.
-- * Задание «Проверить слово»: отметка «слово верное» (word_checks), одна на пользователя и слово, +1 балл.
-- * submit_proposal: роль user может предложить новое слово и заполнить пустое поле строки
--   (например, добавить английский перевод). Менять уже заполненное могут только admin и superadmin, как раньше.
--   Лимиты прежние (user 20 в сутки). По всему по-прежнему решает владелец в dict_manager.
--
-- Безопасно применять повторно. Нужны миграции 000007 и 000008.

-- ── Таблицы ─────────────────────────────────────────────────────────────────
create table if not exists public.user_points (
    user_id     uuid primary key references auth.users (id) on delete cascade,
    points      integer not null default 0,
    sent        integer not null default 0,      -- сколько отправлено на проверку
    accepted    integer not null default 0,      -- сколько принято (полностью или с исправлениями)
    updated_at  timestamptz not null default now()
);

-- «Слово верное»: голос из задания
create table if not exists public.word_checks (
    user_id     uuid not null references auth.users (id) on delete cascade,
    word_id     bigint not null references public.dictionary (id) on delete cascade,
    created_at  timestamptz not null default now(),
    primary key (user_id, word_id)
);
create index if not exists word_checks_word_idx on public.word_checks (word_id);

-- Снимок рейтинга: обновляется раз в сутки
create table if not exists public.leaderboard (
    place     integer primary key,
    user_id   uuid not null references auth.users (id) on delete cascade,
    username  text not null,
    points    integer not null
);
create table if not exists public.leaderboard_meta (
    id            boolean primary key default true check (id),
    refreshed_at  timestamptz not null
);

alter table public.user_points      enable row level security;
alter table public.word_checks      enable row level security;
alter table public.leaderboard      enable row level security;
alter table public.leaderboard_meta enable row level security;

-- Напрямую приложение видит только свои баллы и свои отметки. Рейтинг отдаёт функция leaderboard().
revoke all on public.user_points, public.word_checks, public.leaderboard, public.leaderboard_meta from anon, authenticated;
grant select on public.user_points, public.word_checks to authenticated;

drop policy if exists "user_points: read own" on public.user_points;
create policy "user_points: read own" on public.user_points
    for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "word_checks: read own" on public.word_checks;
create policy "word_checks: read own" on public.word_checks
    for select to authenticated using ((select auth.uid()) = user_id);

-- ── Баллы ───────────────────────────────────────────────────────────────────
create or replace function private.add_points(p_user uuid, p_points integer, p_sent integer default 0, p_accepted integer default 0)
returns void language sql security definer set search_path = '' as $$
    insert into public.user_points (user_id, points, sent, accepted)
    values (p_user, p_points, p_sent, p_accepted)
    on conflict (user_id) do update
        set points = public.user_points.points + excluded.points,
            sent = public.user_points.sent + excluded.sent,
            accepted = public.user_points.accepted + excluded.accepted,
            updated_at = now();
$$;

-- +1 за всё, что попало в очередь: сообщение об ошибке, новое слово, правка
create or replace function private.contribution_point()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
    perform private.add_points(new.user_id, 1, 1, 0);
    return new;
end;
$$;

drop trigger if exists contributions_point on public.contributions;
create trigger contributions_point after insert on public.contributions
    for each row execute function private.contribution_point();

revoke all on all functions in schema private from public, anon, authenticated;

-- ── Задание «Проверить слово» ───────────────────────────────────────────────
create or replace function public.submit_check(p_word_id bigint)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    left_n integer;
begin
    if not exists (select 1 from public.dictionary where id = p_word_id) then
        raise exception 'no_word' using errcode = 'P0001';
    end if;
    if exists (select 1 from public.word_checks where user_id = uid and word_id = p_word_id) then
        raise exception 'already_sent' using errcode = 'P0001';
    end if;
    left_n := private.spend(uid, r);
    insert into public.word_checks (user_id, word_id) values (uid, p_word_id);
    perform private.add_points(uid, 1, 0, 0);
    return jsonb_build_object('left', left_n);
end;
$$;

-- ── Рейтинг ─────────────────────────────────────────────────────────────────
create or replace function public.leaderboard()
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    at timestamptz;
begin
    select refreshed_at into at from public.leaderboard_meta;
    if at is null or at < now() - interval '24 hours' then
        -- Под блокировкой: два одновременных просмотра не пересчитают дважды
        perform pg_advisory_xact_lock(hashtext('frahang:leaderboard'));
        select refreshed_at into at from public.leaderboard_meta;
        if at is null or at < now() - interval '24 hours' then
            delete from public.leaderboard where true;
            insert into public.leaderboard (place, user_id, username, points)
            select row_number() over (order by p.points desc, p.updated_at, p.user_id), p.user_id,
                   coalesce(nullif(btrim(pr.username), ''), ''), p.points
            from public.user_points p left join public.profiles pr on pr.id = p.user_id
            where p.points > 0;
            at := now();
            insert into public.leaderboard_meta (id, refreshed_at) values (true, at)
            on conflict (id) do update set refreshed_at = excluded.refreshed_at;
        end if;
    end if;
    return jsonb_build_object(
        'updated_at', at,
        'users', (select count(*) from public.leaderboard),
        'top', coalesce((select jsonb_agg(jsonb_build_object('place', place, 'username', username, 'points', points, 'me', user_id = uid) order by place)
                         from public.leaderboard where place <= 100), '[]'::jsonb),
        'my_place', (select place from public.leaderboard where user_id = uid),
        'my_points', coalesce((select points from public.user_points where user_id = uid), 0),
        'my_sent', coalesce((select sent from public.user_points where user_id = uid), 0),
        'my_accepted', coalesce((select accepted from public.user_points where user_id = uid), 0)
    );
end;
$$;

-- ── Предложения: новое слово и пустые поля теперь доступны и роли user ───────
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
    if p_kind is null or p_kind not in ('new', 'edit', 'delete') or (p_kind = 'delete' and r <> 'superadmin') then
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
            -- Роль user только заполняет пустое: изменить или стереть уже написанное нельзя
            if r = 'user' and (coalesce(cur -> k, 'null') not in ('null'::jsonb, '""'::jsonb, '[]'::jsonb) or coalesce(f -> k, 'null') = 'null'::jsonb) then
                raise exception 'forbidden' using errcode = 'P0001';
            end if;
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

-- ── Решение владельца: теперь с баллами ─────────────────────────────────────
create or replace function public.owner_decide_contribution(p_id bigint, p_decision text, p_note text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    c public.contributions;
    word text;
    what text;
    verdict text;
    note text := nullif(btrim(p_note), '');
    bonus integer;
begin
    if p_decision not in ('approved', 'fixed', 'rejected') then
        raise exception 'bad_decision' using errcode = 'P0001';
    end if;
    delete from public.contributions where id = p_id returning * into c;
    if c.id is null then
        raise exception 'not_found' using errcode = 'P0001';
    end if;
    bonus := case p_decision when 'approved' then 10 when 'fixed' then 5 else 0 end;
    if bonus > 0 then
        perform private.add_points(c.user_id, bonus, 0, 1);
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
        || case when bonus > 0 then ' Баллы: +' || bonus || '.' else '' end
        || coalesce(' ' || note, ''));
    return to_jsonb(c);
end;
$$;

-- ── Кто что может вызывать ──────────────────────────────────────────────────
revoke all on function public.submit_check(bigint) from public, anon;
revoke all on function public.leaderboard() from public, anon;
revoke all on function public.submit_proposal(text, bigint, jsonb, text) from public, anon;
grant execute on function public.submit_check(bigint) to authenticated;
grant execute on function public.leaderboard() to authenticated;
grant execute on function public.submit_proposal(text, bigint, jsonb, text) to authenticated;

revoke all on function public.owner_decide_contribution(bigint, text, text) from public, anon, authenticated;
grant execute on function public.owner_decide_contribution(bigint, text, text) to service_role;
