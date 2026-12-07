-- Роль admin убрана, история отправок, аватарки, флаг, страна и город в профиле.
--
-- Что меняется:
-- * Ролей теперь две: user и superadmin. Отправлять что-либо (обращения, новые слова, правки, «слово верное»)
--   может только superadmin. User читает словарь и может подать заявку на роль superadmin.
--   Суперадмин больше не ищет пользователей и не назначает админов: search_users, grant_admin, revoke_admin удалены.
--   Мест для superadmin: private.superadmin_seats() = 1000 (решение автора 2026-11-13).
-- * История отправок sent_history: остаётся и после решения владельца. Пользователь видит свои строки
--   (на проверке / принято / принято с исправлениями / отклонено). Повторно не отправить:
--   то же новое слово, то же обращение (слово + тема), ту же правку слова; новую правку слова — только после решения по прежней.
-- * Профиль: avatar (код нарисованной аватарки), flag (код страны для значка), country, city.
--   Дата рождения не может быть в будущем. Фото (avatar_url) больше не используется и очищается.
-- * Рейтинг показывает аватарку и флаг.
--
-- Безопасно применять повторно. Нужны миграции 000007–000009.

-- ── Роли ────────────────────────────────────────────────────────────────────
delete from public.user_roles where role <> 'superadmin';
alter table public.user_roles drop constraint if exists user_roles_role_check;
alter table public.user_roles add constraint user_roles_role_check check (role = 'superadmin');

delete from public.role_requests where wanted_role <> 'superadmin';
alter table public.role_requests drop constraint if exists role_requests_wanted_role_check;
alter table public.role_requests add constraint role_requests_wanted_role_check check (wanted_role = 'superadmin');

drop function if exists public.search_users(text);
drop function if exists public.grant_admin(uuid);
drop function if exists public.revoke_admin(uuid);

create or replace function private.superadmin_seats()
returns integer language sql immutable set search_path = '' as $$ select 1000 $$;

create or replace function private.set_role(p_user uuid, p_role text, p_by uuid)
returns void language plpgsql security definer set search_path = '' as $$
declare
    taken integer;
begin
    if p_role is not null and p_role <> 'superadmin' then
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
    select count(*) into taken from public.user_roles where user_id <> p_user;
    if taken >= private.superadmin_seats() then
        raise exception 'seats_full' using errcode = 'P0001';
    end if;
    insert into public.user_roles (user_id, role, granted_by, granted_at)
    values (p_user, p_role, p_by, now())
    on conflict (user_id) do update set role = excluded.role, granted_by = excluded.granted_by, granted_at = now();
end;
$$;

create or replace function private.role_name(p_role text)
returns text language sql immutable set search_path = '' as $$
    select case p_role when 'superadmin' then 'суперадминистратор' else 'пользователь' end;
$$;

create or replace function private.require_superadmin(p_user uuid)
returns text language plpgsql stable security definer set search_path = '' as $$
begin
    if private.role_of(p_user) <> 'superadmin' then
        raise exception 'forbidden' using errcode = 'P0001';
    end if;
    return 'superadmin';
end;
$$;

-- ── История отправок ────────────────────────────────────────────────────────
create table if not exists public.sent_history (
    id               bigint generated always as identity primary key,
    user_id          uuid not null references auth.users (id) on delete cascade,
    contribution_id  bigint unique,                 -- строка очереди; после решения её уже нет
    kind             text not null check (kind in ('report', 'new', 'edit', 'delete')),
    word_id          bigint,                         -- без внешнего ключа: запись остаётся, даже если строку удалили
    topic            text,
    persian_la       text,
    persian_fa       text,
    fields           jsonb,
    status           text not null default 'pending' check (status in ('pending', 'approved', 'fixed', 'rejected')),
    created_at       timestamptz not null default now(),
    decided_at       timestamptz
);
create index if not exists sent_history_user_idx on public.sent_history (user_id, created_at desc);

alter table public.sent_history enable row level security;
revoke all on public.sent_history from anon, authenticated;
grant select on public.sent_history to authenticated;
drop policy if exists "sent_history: read own" on public.sent_history;
create policy "sent_history: read own" on public.sent_history
    for select to authenticated using ((select auth.uid()) = user_id);

-- Каждая строка очереди попадает в историю. Баллы (+1) по-прежнему начисляет триггер contributions_point.
create or replace function private.contribution_history()
returns trigger language plpgsql security definer set search_path = '' as $$
begin
    insert into public.sent_history (user_id, contribution_id, kind, word_id, topic, persian_la, persian_fa, fields, created_at)
    values (new.user_id, new.id, new.kind, new.word_id, new.topic,
            coalesce(new.fields ->> 'persian_la', (select persian_la from public.dictionary where id = new.word_id)),
            coalesce(new.fields ->> 'persian_fa', (select persian_fa from public.dictionary where id = new.word_id)),
            new.fields, new.created_at)
    on conflict (contribution_id) do nothing;
    return new;
end;
$$;

drop trigger if exists contributions_history on public.contributions;
create trigger contributions_history after insert on public.contributions
    for each row execute function private.contribution_history();

-- То, что уже лежит в очереди
insert into public.sent_history (user_id, contribution_id, kind, word_id, topic, persian_la, persian_fa, fields, created_at)
select c.user_id, c.id, c.kind, c.word_id, c.topic,
       coalesce(c.fields ->> 'persian_la', d.persian_la), coalesce(c.fields ->> 'persian_fa', d.persian_fa), c.fields, c.created_at
from public.contributions c left join public.dictionary d on d.id = c.word_id
on conflict (contribution_id) do nothing;

-- Уже отправлял? report: то же слово и тема. new: то же написание. edit/delete: правка этого слова ещё на проверке
-- или точно такая же правка уже была.
create or replace function private.was_sent(p_user uuid, p_kind text, p_word bigint, p_topic text, p_la text, p_fa text, p_fields jsonb)
returns boolean language sql stable security definer set search_path = '' as $$
    select exists (
        select 1 from public.sent_history h
        where h.user_id = p_user and (
            (p_kind = 'report' and h.kind = 'report' and h.word_id = p_word and h.topic = p_topic)
         or (p_kind = 'new' and h.kind = 'new' and ((p_la is not null and lower(h.persian_la) = lower(p_la)) or (p_fa is not null and h.persian_fa = p_fa)))
         or (p_kind in ('edit', 'delete') and h.kind in ('edit', 'delete') and h.word_id = p_word
             and (h.status = 'pending' or (h.kind = p_kind and coalesce(h.fields, 'null') = coalesce(p_fields, 'null'))))
        )
    );
$$;

revoke all on all functions in schema private from public, anon, authenticated;

-- ── Функции для приложения ──────────────────────────────────────────────────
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
        'unread', (select count(*) from public.notifications where user_id = uid and read_at is null)
    );
end;
$$;

create or replace function public.submit_report(p_word_id bigint, p_topic text, p_comment text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.require_superadmin(uid);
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
    if private.was_sent(uid, 'report', p_word_id, p_topic, null, null, null) then
        raise exception 'already_sent' using errcode = 'P0001';
    end if;
    left_n := private.spend(uid, r);
    insert into public.contributions (user_id, author_role, kind, word_id, topic, comment)
    values (uid, r, 'report', p_word_id, p_topic, c);
    return jsonb_build_object('left', left_n);
end;
$$;

create or replace function public.submit_proposal(p_kind text, p_word_id bigint, p_fields jsonb, p_comment text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.require_superadmin(uid);
    c text := nullif(btrim(p_comment), '');
    f jsonb;
    cur jsonb;
    prev jsonb := '{}';
    k text;
    left_n integer;
begin
    if p_kind is null or p_kind not in ('new', 'edit', 'delete') then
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
        if private.was_sent(uid, 'new', null, null, f ->> 'persian_la', f ->> 'persian_fa', null) then
            raise exception 'already_sent' using errcode = 'P0001';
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

    if p_kind = 'delete' then
        if c is null then
            raise exception 'comment_required' using errcode = 'P0001';
        end if;
        if private.was_sent(uid, 'delete', p_word_id, null, null, null, null) then
            raise exception 'already_sent' using errcode = 'P0001';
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
    if private.was_sent(uid, 'edit', p_word_id, null, null, null, f) then
        raise exception 'already_sent' using errcode = 'P0001';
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

create or replace function public.submit_check(p_word_id bigint)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.require_superadmin(uid);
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

-- Заявка: только на superadmin
create or replace function public.submit_role_request(
    p_role text, p_full_name text, p_profession text, p_level text, p_motivation text, p_contact text default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    r text := private.role_of(uid);
    left_n integer;
begin
    if p_role is distinct from 'superadmin' or r = 'superadmin' then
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

-- ── Решение владельца: обновляет историю ────────────────────────────────────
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
    update public.sent_history set status = p_decision, decided_at = now() where contribution_id = c.id;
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

create or replace function public.owner_set_role(p_user uuid, p_role text)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    prev text := private.role_of(p_user);
begin
    if p_role not in ('user', 'superadmin') then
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

-- ── Профиль ─────────────────────────────────────────────────────────────────
alter table public.profiles add column if not exists avatar text;
alter table public.profiles add column if not exists flag text;
alter table public.profiles add column if not exists country text;
alter table public.profiles add column if not exists city text;

alter table public.profiles drop constraint if exists profiles_avatar_check;
alter table public.profiles add constraint profiles_avatar_check check (avatar is null or avatar ~ '^[a-z0-9:]{1,40}$');
alter table public.profiles drop constraint if exists profiles_flag_check;
alter table public.profiles add constraint profiles_flag_check check (flag is null or flag ~ '^[A-Z]{2}$');
alter table public.profiles drop constraint if exists profiles_country_check;
alter table public.profiles add constraint profiles_country_check check (country is null or country ~ '^[A-Z]{2}$');
alter table public.profiles drop constraint if exists profiles_city_check;
alter table public.profiles add constraint profiles_city_check check (city is null or char_length(city) between 1 and 80);

-- Фото больше не показывается
update public.profiles set avatar_url = null where avatar_url is not null;

-- Дата рождения: не в будущем и не раньше 1900 года
create or replace function private.profile_birth_check()
returns trigger language plpgsql set search_path = '' as $$
begin
    if new.birth_date is not null and (new.birth_date > current_date or new.birth_date < date '1900-01-01') then
        raise exception 'bad_birth_date' using errcode = 'P0001';
    end if;
    return new;
end;
$$;
revoke all on function private.profile_birth_check() from public, anon, authenticated;

drop trigger if exists profiles_birth_check on public.profiles;
create trigger profiles_birth_check before insert or update of birth_date on public.profiles
    for each row execute function private.profile_birth_check();

-- ── Рейтинг с аватаркой и флагом (имя и значок берутся из профиля на момент просмотра) ──
create or replace function public.leaderboard()
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
    at timestamptz;
begin
    select refreshed_at into at from public.leaderboard_meta;
    if at is null or at < now() - interval '24 hours' then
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
        'top', coalesce((select jsonb_agg(jsonb_build_object(
                    'place', l.place, 'username', coalesce(nullif(btrim(pr.username), ''), l.username), 'points', l.points,
                    'me', l.user_id = uid, 'avatar', pr.avatar, 'flag', pr.flag) order by l.place)
                 from public.leaderboard l left join public.profiles pr on pr.id = l.user_id where l.place <= 100), '[]'::jsonb),
        'my_place', (select place from public.leaderboard where user_id = uid),
        'my_points', coalesce((select points from public.user_points where user_id = uid), 0),
        'my_sent', coalesce((select sent from public.user_points where user_id = uid), 0),
        'my_accepted', coalesce((select accepted from public.user_points where user_id = uid), 0)
    );
end;
$$;

-- ── Кто что может вызывать ──────────────────────────────────────────────────
revoke all on function public.my_status() from public, anon;
revoke all on function public.submit_report(bigint, text, text) from public, anon;
revoke all on function public.submit_proposal(text, bigint, jsonb, text) from public, anon;
revoke all on function public.submit_check(bigint) from public, anon;
revoke all on function public.submit_role_request(text, text, text, text, text, text) from public, anon;
revoke all on function public.leaderboard() from public, anon;
grant execute on function public.my_status() to authenticated;
grant execute on function public.submit_report(bigint, text, text) to authenticated;
grant execute on function public.submit_proposal(text, bigint, jsonb, text) to authenticated;
grant execute on function public.submit_check(bigint) to authenticated;
grant execute on function public.submit_role_request(text, text, text, text, text, text) to authenticated;
grant execute on function public.leaderboard() to authenticated;

revoke all on function public.owner_decide_contribution(bigint, text, text) from public, anon, authenticated;
revoke all on function public.owner_set_role(uuid, text) from public, anon, authenticated;
grant execute on function public.owner_decide_contribution(bigint, text, text) to service_role;
grant execute on function public.owner_set_role(uuid, text) to service_role;
