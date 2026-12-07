-- Профили, избранное и аватары для приложения Frahang.
-- Безопасно применять повторно: всё создаётся через IF NOT EXISTS / OR REPLACE.

-- ── Профиль ─────────────────────────────────────────────────────────────────
create table if not exists public.profiles (
    id          uuid primary key references auth.users (id) on delete cascade,
    username    text,
    birth_date  date,
    gender      text check (gender in ('male', 'female')),
    phone       text,
    avatar_url  text,
    updated_at  timestamptz not null default now()
);

alter table public.profiles enable row level security;

drop policy if exists "profiles: read own" on public.profiles;
create policy "profiles: read own" on public.profiles
    for select to authenticated using ((select auth.uid()) = id);

drop policy if exists "profiles: insert own" on public.profiles;
create policy "profiles: insert own" on public.profiles
    for insert to authenticated with check ((select auth.uid()) = id);

drop policy if exists "profiles: update own" on public.profiles;
create policy "profiles: update own" on public.profiles
    for update to authenticated using ((select auth.uid()) = id) with check ((select auth.uid()) = id);

-- Строка профиля создаётся автоматически при регистрации (username из формы или имя из Google)
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    insert into public.profiles (id, username)
    values (
        new.id,
        coalesce(new.raw_user_meta_data ->> 'username', new.raw_user_meta_data ->> 'full_name')
    )
    on conflict (id) do nothing;
    return new;
end;
$$;

revoke execute on function public.handle_new_user() from public, anon, authenticated;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();

-- Профили для уже зарегистрированных пользователей
insert into public.profiles (id, username)
select id, coalesce(raw_user_meta_data ->> 'username', raw_user_meta_data ->> 'full_name')
from auth.users
on conflict (id) do nothing;

-- ── Избранное ───────────────────────────────────────────────────────────────
create table if not exists public.favorites (
    user_id     uuid not null default auth.uid() references auth.users (id) on delete cascade,
    word_id     bigint not null references public.dictionary (id) on delete cascade,
    created_at  timestamptz not null default now(),
    primary key (user_id, word_id)
);

create index if not exists favorites_word_id_idx on public.favorites (word_id);

alter table public.favorites enable row level security;

drop policy if exists "favorites: read own" on public.favorites;
create policy "favorites: read own" on public.favorites
    for select to authenticated using ((select auth.uid()) = user_id);

drop policy if exists "favorites: insert own" on public.favorites;
create policy "favorites: insert own" on public.favorites
    for insert to authenticated with check ((select auth.uid()) = user_id);

drop policy if exists "favorites: delete own" on public.favorites;
create policy "favorites: delete own" on public.favorites
    for delete to authenticated using ((select auth.uid()) = user_id);

-- ── Аватары (Storage) ───────────────────────────────────────────────────────
-- Публичное чтение по ссылке, запись только в свою папку avatars/<user_id>/
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', true, 2097152, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

drop policy if exists "avatars: upload own" on storage.objects;
create policy "avatars: upload own" on storage.objects
    for insert to authenticated
    with check (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);

drop policy if exists "avatars: update own" on storage.objects;
create policy "avatars: update own" on storage.objects
    for update to authenticated
    using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);

drop policy if exists "avatars: delete own" on storage.objects;
create policy "avatars: delete own" on storage.objects
    for delete to authenticated
    using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);
